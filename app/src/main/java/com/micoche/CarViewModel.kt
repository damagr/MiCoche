package com.micoche

import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.LocalDate

enum class Tab { HOME, REFUELS, SERVICES, STATS }

sealed interface Screen {
    data object Tabs : Screen
    /** null para uno nuevo. */
    data class EditVehicle(val vehicle: Vehicle?) : Screen
    data class EditRefuel(val refuel: Refuel?) : Screen
    data class EditService(val service: Service?) : Screen
    data class EditPlan(val plan: ServicePlan?) : Screen
    data class EditDeadline(val deadline: Deadline?) : Screen
    data object Data : Screen
    data class ImportFuelio(val export: FuelioExport) : Screen
}

class CarViewModel(app: Application) : AndroidViewModel(app) {
    private val dao = CarDatabase.get(app).dao()
    private val prefs = app.getSharedPreferences("ajustes", Context.MODE_PRIVATE)

    /** null mientras se carga. */
    val garage = dao.garage().stateIn(viewModelScope, SharingStarted.Eagerly, null)

    var tab by mutableStateOf(Tab.HOME)
    var screen by mutableStateOf<Screen>(Screen.Tabs)

    /** Aviso que se enseña en un diálogo. */
    var message by mutableStateOf<String?>(null)

    /** Copia leída, a falta de que el usuario confirme que reemplaza lo que hay. */
    var pendingRestore by mutableStateOf<Garage?>(null)

    private var vehicleId by mutableLongStateOf(prefs.getLong("vehicle", 0))

    fun current(garage: Garage) = garage.vehicles.find { it.id == vehicleId } ?: garage.vehicles.firstOrNull()

    fun select(id: Long) {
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

    fun save(service: Service) = change { dao.save(service) }
    fun delete(service: Service) = change { dao.delete(service) }

    fun save(plan: ServicePlan) = change {
        // Solo hay un intervalo por tipo: el nuevo sustituye al anterior.
        garage.value?.plans?.find { it.vehicleId == plan.vehicleId && it.type == plan.type && it.id != plan.id }
            ?.let { dao.delete(it) }
        dao.save(plan)
    }

    fun delete(plan: ServicePlan) = change { dao.delete(plan) }
    fun save(deadline: Deadline) = change { dao.save(deadline) }
    fun delete(deadline: Deadline) = change { dao.delete(deadline) }

    /** Apunta el vencimiento como hecho y deja abierto el siguiente para revisar la fecha. */
    fun renew(deadline: Deadline, garage: Garage) {
        val today = LocalDate.now()
        val next = deadline.copy(date = renewedDate(deadline, garage.vehicles.first().year, today))
        viewModelScope.launch {
            dao.renew(
                Service(
                    vehicleId = deadline.vehicleId, type = deadline.title, date = today, km = garage.km ?: 0,
                    cents = deadline.cents ?: 0,
                ),
                next,
            )
            screen = Screen.EditDeadline(next)
            message = "Hecho. El siguiente queda para el ${next.date.pretty()}: cámbialo si no es correcto."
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

    fun openBackup(uri: Uri) = file({ readBackup(read(uri)) }) { pendingRestore = it }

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
            output.use { it.write(writeBackup(garage).toByteArray()) }
        }) { message = "Copia guardada." }
    }

    private fun read(uri: Uri): String {
        val input = getApplication<Application>().contentResolver.openInputStream(uri) ?: throw IOException()
        return input.bufferedReader().use { it.readText() }
    }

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
