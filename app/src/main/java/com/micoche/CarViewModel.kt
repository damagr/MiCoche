package com.micoche

import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import android.net.Uri
import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.json.JSONException
import java.io.IOException
import java.time.LocalDate
import java.time.LocalDateTime

private const val NO_LOCATION = "No se ha podido obtener la ubicación. Comprueba que está activada en el móvil."

/** Lo que estaba abierto al cerrar Android la app. */
private const val OPEN = "open"

enum class Tab { HOME, REFUELS, SERVICES, STATS, STATIONS }

/** Se guarda en texto para volver al mismo formulario si Android cierra la app, por ejemplo mientras se hace una foto. */
@Serializable
sealed interface Screen {
    @Serializable data object Tabs : Screen
    /** null para uno nuevo. */
    @Serializable data class EditVehicle(val vehicle: Vehicle?) : Screen
    @Serializable data class EditRefuel(val refuel: Refuel?, val draft: RefuelDraft? = null, val camera: Boolean = false) : Screen
    @Serializable data class EditService(val service: Service?) : Screen
    @Serializable data class EditPlan(val plan: ServicePlan?) : Screen
    @Serializable data class EditDeadline(val deadline: Deadline?) : Screen
    @Serializable data object Data : Screen
    @Serializable data class ImportFuelio(val export: FuelioExport) : Screen
}

/** Datos con los que empieza un repostaje nuevo o una recarga. */
@Serializable
data class RefuelDraft(val station: String = "", val price: Int? = null, val fuel: Fuel)

/** Lo último que se buscó en gasolineras, para repetirlo al volver a abrir la app. */
enum class StationSearch { NEARBY, PROVINCE, FAVORITES }

/** [here] es latitud y longitud, si se ha buscado por cercanía. */
data class StationsState(
    val search: StationSearch? = null,
    val province: Int? = null,
    val here: Pair<Double, Double>? = null,
    val list: StationList? = null,
    val loading: Boolean = false,
)

data class UpdateState(val update: Update, val downloading: Boolean = false, val failed: Boolean = false)

class CarViewModel(app: Application, saved: SavedStateHandle) : AndroidViewModel(app) {
    private val dao = CarDatabase.get(app).dao()
    private val prefs = app.getSharedPreferences("ajustes", Context.MODE_PRIVATE)

    /** null mientras se carga. */
    val garage = dao.garage().stateIn(viewModelScope, SharingStarted.Eagerly, null)

    var tab by mutableStateOf(saved.get<Bundle>(OPEN)?.getString("tab")?.let(Tab::valueOf) ?: Tab.HOME)
    var screen by mutableStateOf(saved.get<Bundle>(OPEN)?.getString("screen")?.let { Json.decodeFromString<Screen>(it) } ?: Screen.Tabs)

    /** Aviso que se enseña en un diálogo. */
    var message by mutableStateOf<String?>(null)

    var stations by mutableStateOf(
        StationsState(
            StationSearch.entries.find { it.name == prefs.getString("stationSearch", null) },
            prefs.getInt("province", 0).takeIf { it > 0 },
        ),
    )
        private set

    /** Filtro por municipio de la búsqueda por provincia. */
    var town by mutableStateOf(prefs.getString("town", null).orEmpty())
        private set

    /** Gasolineras favoritas: su identificador y su provincia, que es como se descargan los precios. */
    var favorites by mutableStateOf(
        prefs.getStringSet("favorites", null).orEmpty().associate { it.substringAfter(':') to it.substringBefore(':').toInt() },
    )
        private set
    private var stationsJob: Job? = null

    /** Se está buscando la posición para el aparcamiento. */
    var locating by mutableStateOf(false)
        private set

    /** Error en metros de la mejor posición hasta ahora, mientras se busca. */
    var accuracy by mutableStateOf<Int?>(null)
        private set

    /** Copia leída, a falta de que el usuario confirme que reemplaza lo que hay. */
    var pendingRestore by mutableStateOf<Garage?>(null)

    private var vehicleId by mutableLongStateOf(prefs.getLong("vehicle", 0))

    /** null si la app está al día. */
    var updateState by mutableStateOf<UpdateState?>(null)
        private set

    init {
        saved.setSavedStateProvider(OPEN) {
            // Una importación puede ser demasiado grande para guardarla así, y basta con volver a elegir el archivo.
            val open = screen.takeUnless { it is Screen.ImportFuelio } ?: Screen.Tabs
            Bundle().apply {
                putString("tab", tab.name)
                putString("screen", Json.encodeToString<Screen>(open))
            }
        }
        viewModelScope.launch {
            val services = dao.garage().first().services
            val linked = linkInvoices(services) - services.toSet()
            if (linked.isNotEmpty()) dao.save(linked)
        }
        viewModelScope.launch(Dispatchers.IO) { deleteUnusedPhotos(photoFolder(app), dao.garage().first()) }
        viewModelScope.launch {
            val update = withContext(Dispatchers.IO) {
                try {
                    findUpdate()
                } catch (_: IOException) { // sin conexión: se comprobará la próxima vez
                    null
                } catch (_: JSONException) {
                    null
                }
            }
            updateState = update?.let { UpdateState(it) }
        }
    }

    fun installUpdate() {
        val update = updateState?.update ?: return
        updateState = UpdateState(update, downloading = true)
        viewModelScope.launch {
            try {
                val apk = withContext(Dispatchers.IO) { downloadApk(getApplication(), update) }
                updateState = UpdateState(update)
                installApk(getApplication(), apk)
            } catch (_: IOException) {
                updateState = UpdateState(update, failed = true)
            }
        }
    }

    fun current(garage: Garage) = garage.vehicles.find { it.id == vehicleId } ?: garage.vehicles.firstOrNull()

    fun select(id: Long) {
        selection = null
        vehicleId = id
        prefs.edit { putLong("vehicle", id) }
    }

    /** Guarda o borra y vuelve a las pestañas. */
    private fun change(action: suspend () -> Unit) {
        screen = Screen.Tabs
        viewModelScope.launch { action() }
    }

    fun save(vehicle: Vehicle) = change {
        val id = dao.save(vehicle)
        if (vehicle.id == 0L) select(id)
    }

    fun delete(vehicle: Vehicle) = change { dao.delete(vehicle) }
    fun save(refuel: Refuel) = change { dao.save(refuel) }
    fun delete(refuel: Refuel) = change { dao.delete(refuel) }

    /** Tarjeta elegida en el taller: "d", "p" o "s" (vencimiento, intervalo o historial) y su id. */
    var selection by mutableStateOf<String?>(null)

    /** Al guardar, el taller enseña la parte del coche que se ha tocado. */
    fun save(main: Service, nested: List<Service>) = change {
        selection = "s${dao.save(main, nested)}"
        tab = Tab.SERVICES
    }

    fun delete(services: List<Service>) = change { dao.delete(services) }

    fun save(plan: ServicePlan) = change { dao.save(plan) }
    fun delete(plan: ServicePlan) = change { dao.delete(plan) }
    fun save(deadline: Deadline) = change { dao.save(deadline) }
    fun delete(deadline: Deadline) = change { dao.delete(deadline) }

    /** Apunta el vencimiento como hecho y deja abierto el siguiente para revisar la fecha. */
    fun renew(deadline: Deadline, garage: Garage) {
        val today = LocalDate.now()
        val date = renewedDate(deadline, garage.vehicles.first().year, today)
        val next = deadline.copy(date = date, payments = renewedPayments(deadline, date, today)).let { next ->
            if (next.payments.isEmpty()) next else next.copy(cents = next.payments.sumOf { it.cents })
        }
        viewModelScope.launch {
            dao.renew(renewalServices(deadline, garage, today), next)
            screen = Screen.EditDeadline(next)
            message = "Hecho. El siguiente queda para el ${next.date.pretty()}: cámbialo si no es correcto."
        }
    }

    fun save(parking: Parking) = change { dao.save(parking) }
    fun delete(parking: Parking) = change { dao.delete(parking) }

    fun park(vehicleId: Long) {
        if (locating) return
        locating = true
        viewModelScope.launch {
            val location = preciseLocation(getApplication()) { accuracy = it.accuracy.toInt() }
            locating = false
            accuracy = null
            if (location == null) {
                message = NO_LOCATION
                return@launch
            }
            dao.save(Parking(vehicleId, location.latitude, location.longitude, LocalDateTime.now()))
            if (!canLocatePrecisely(getApplication())) {
                message = "Guardado, pero MiCoche solo puede ver tu ubicación aproximada. Activa «Ubicación precisa» en los permisos de la app."
            } else if (location.accuracy > 25) {
                message = "Guardado, pero la ubicación puede fallar por unos ${location.accuracy.toInt()} m. " +
                    "Añade una nota o actualízala en un sitio despejado."
            }
        }
    }

    fun filterTown(text: String) {
        town = text
        prefs.edit { putString("town", text) }
    }

    fun toggleFavorite(station: Station) {
        favorites = if (station.id in favorites) favorites - station.id else favorites + (station.id to station.province)
        prefs.edit { putStringSet("favorites", favorites.map { (id, province) -> "$province:$id" }.toSet()) }
    }

    /** Repite la última búsqueda. */
    fun reloadStations(canLocate: Boolean) {
        val province = stations.province
        when {
            stations.search == StationSearch.FAVORITES && favorites.isNotEmpty() -> loadFavorites()
            stations.search == StationSearch.PROVINCE && province != null -> loadProvince(province)
            canLocate -> loadNearby()
            province != null -> loadProvince(province)
        }
    }

    fun loadFavorites() = loadStations { StationsState(StationSearch.FAVORITES, stations.province) }

    fun loadNearby() = loadStations {
        val location = roughLocation(getApplication())
        if (location == null) {
            message = NO_LOCATION
            return@loadStations null
        }
        val found = withContext(Dispatchers.IO) {
            provinceAt(getApplication(), location) ?: try {
                provinceByStations(getApplication(), location.latitude, location.longitude)
            } catch (_: IOException) {
                null
            }
        }
        val province = found ?: stations.province
        if (found == null) {
            message = if (province == null) "No sé en qué provincia estás. Elígela en la lista."
            else "No sé en qué provincia estás. Busco en ${PROVINCES[province - 1]}, la última que usaste."
        }
        province?.let { StationsState(StationSearch.NEARBY, it, location.latitude to location.longitude) }
    }

    fun loadProvince(province: Int) {
        if (province != stations.province) filterTown("") // el municipio era de otra provincia
        loadStations { StationsState(StationSearch.PROVINCE, province) }
    }

    /** [where] dice qué buscar, o null si no se ha podido saber. */
    private fun loadStations(where: suspend () -> StationsState?) {
        stationsJob?.cancel()
        val before = stations.copy(loading = false)
        stations = before.copy(loading = true)
        stationsJob = viewModelScope.launch {
            val target = where()
            if (target == null) {
                stations = before
                return@launch
            }
            prefs.edit {
                putString("stationSearch", target.search?.name)
                target.province?.let { putInt("province", it) }
            }
            val provinces = if (target.search == StationSearch.FAVORITES) favorites.values.distinct() else listOfNotNull(target.province)
            stations = try {
                val lists = withContext(Dispatchers.IO) { provinces.map { loadStations(getApplication(), it) } }
                target.copy(list = StationList(lists.map { it.date }.distinct().joinToString(" y "), lists.flatMap { it.stations }))
            } catch (_: IOException) {
                message = "No se han podido descargar los precios. Comprueba la conexión."
                target
            }
        }
    }

    fun openFuelio(uri: Uri) = file({ parseFuelio(read(uri)) }) { screen = Screen.ImportFuelio(it) }

    fun importFuelio(export: FuelioExport, fuel: Fuel) = change {
        val (id, added) = dao.addExport(export.vehicle.copy(fuel = fuel), export.refuels.map { it.copy(fuel = fuel) })
        select(id)
        message = when (added) {
            0 -> "No había repostajes nuevos."
            1 -> "Se ha importado 1 repostaje."
            else -> "Se han importado $added repostajes."
        }
    }

    fun openBackup(uri: Uri) = file({ open(uri).use { readArchive(it, photoFolder(getApplication())) } }) { pendingRestore = it }

    fun restore(garage: Garage) {
        pendingRestore = null
        change {
            message = try {
                dao.restore(garage)
                "Copia restaurada."
            } catch (_: SQLiteConstraintException) {
                "La copia está dañada. No se ha cambiado nada."
            }
        }
    }

    fun exportBackup(uri: Uri) {
        val garage = garage.value ?: return
        file({
            // "wt" vacía el archivo antes: si se sobrescribe uno más largo no quedan restos.
            val output = getApplication<Application>().contentResolver.openOutputStream(uri, "wt") ?: throw IOException()
            output.use { writeArchive(it, garage, photoFolder(getApplication())) }
        }) { message = "Copia guardada." }
    }

    private fun open(uri: Uri) = getApplication<Application>().contentResolver.openInputStream(uri) ?: throw IOException()

    private fun read(uri: Uri) = open(uri).bufferedReader().use { it.readText() }

    private fun <T> file(work: () -> T, done: (T) -> Unit) {
        viewModelScope.launch {
            try {
                done(withContext(Dispatchers.IO) { work() })
            } catch (e: ImportException) {
                message = e.message
            } catch (_: IOException) {
                message = "No se ha podido abrir el archivo."
            } catch (_: SecurityException) {
                message = "No hay permiso para abrir el archivo."
            }
        }
    }
}
