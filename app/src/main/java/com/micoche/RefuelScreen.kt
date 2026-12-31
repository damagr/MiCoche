package com.micoche

import android.content.ActivityNotFoundException
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.TakePicture
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit

private const val MAX_PHOTOS = 4

fun Refuel.summary() = listOfNotNull(
    km(km),
    quantity(),
    unitPrice(),
    if (full) null else "parcial",
    station.ifEmpty { null },
).joinToString(" · ")

private val AmountsSaver = listSaver<Amounts, Any>(
    save = { amounts -> Amount.entries.map { amounts[it] } + amounts.typed.map { it.ordinal } },
    restore = { saved ->
        Amounts(
            Amount.entries.associateWith { saved[it.ordinal] as String },
            saved.filterIsInstance<Int>().map { Amount.entries[it] }.toSet(),
        )
    },
)

/** Un híbrido enchufable suele repetir: lo último que se le echó. */
private fun Vehicle.usualFuel(refuels: List<Refuel>) = refuels.lastOrNull()?.fuel?.takeIf { plugIn && it in motor.fuels }

@Composable
fun RefuelForm(
    refuel: Refuel?,
    draft: RefuelDraft?,
    startCamera: Boolean,
    vehicle: Vehicle,
    refuels: List<Refuel>,
    onBack: () -> Unit,
    onSave: (Refuel) -> Unit,
    onDelete: (Refuel) -> Unit,
) {
    var date by rememberSaveable { mutableStateOf(refuel?.date ?: LocalDate.now()) }
    var km by rememberSaveable { mutableStateOf(refuel?.km?.toString().orEmpty()) }
    var amounts by rememberSaveable(stateSaver = AmountsSaver) {
        mutableStateOf(
            refuel?.let(Amounts::of)
                ?: draft?.price?.let { Amounts().type(Amount.PRICE, scaledText(it, 3)) }
                ?: Amounts(),
        )
    }
    var full by rememberSaveable { mutableStateOf(refuel?.full ?: true) }
    var missed by rememberSaveable { mutableStateOf(refuel?.missed ?: false) }
    var fuel by rememberSaveable { mutableStateOf(refuel?.fuel ?: draft?.fuel ?: vehicle.usualFuel(refuels).takeUnless { startCamera } ?: vehicle.fuel) }
    var cameraOpened by rememberSaveable { mutableStateOf(false) }
    var station by rememberSaveable { mutableStateOf((refuel?.station ?: draft?.station).orEmpty()) }
    var notes by rememberSaveable { mutableStateOf(refuel?.notes.orEmpty()) }

    // Lo leído en las fotos que conviene mirar; se quita al corregirlo.
    var kmNote by rememberSaveable { mutableStateOf("") }
    var amountsNote by rememberSaveable { mutableStateOf("") }

    val kmValue = km.toIntOrNull()
    val ml = amounts.value(Amount.LITERS)
    val price = amounts.value(Amount.PRICE)
    val total = amounts.value(Amount.TOTAL)
    val electric = fuel.energy == Energy.ELECTRICITY
    // Solo las recargas pueden ser gratis.
    val complete = kmValue != null && ml != null && price != null && total != null && (electric || price > 0 && total > 0)
    // El que ya tiene puede no ser de los del coche, si se le ha cambiado el motor.
    val fuels = (vehicle.motor.fuels + listOfNotNull(refuel?.fuel, draft?.fuel)).distinct()
    val mixed = fuels.distinctBy { it.energy }.size > 1

    SubScreen(
        when {
            refuel != null -> if (electric) "Editar recarga" else "Editar repostaje"
            else -> if (electric) "Nueva recarga" else "Nuevo repostaje"
        },
        onBack,
        onSave = {
            if (complete) {
                val base = refuel ?: Refuel(
                    vehicleId = vehicle.id, date = date, km = kmValue, ml = ml, milliPrice = price, cents = total, fuel = fuel,
                )
                onSave(
                    base.copy(
                        date = date,
                        // La hora solo se conoce si se apunta en el momento.
                        time = when {
                            refuel != null -> refuel.time
                            date == LocalDate.now() -> LocalTime.now().truncatedTo(ChronoUnit.MINUTES)
                            else -> null
                        },
                        km = kmValue, ml = ml, milliPrice = price, cents = total,
                        full = full, missed = missed, fuel = fuel, station = station.trim(), notes = notes.trim(),
                    ),
                )
            }
        },
        canSave = complete,
        onDelete = refuel?.let { { onDelete(it) } },
    ) {
        // Lo primero: de ello dependen las unidades.
        if (mixed) Choice("Qué has cargado", fuel, fuels, Fuel::label) { fuel = it }
        // El lector solo entiende surtidores y tiques de gasolinera.
        if (refuel == null && !electric) {
            PhotoButtons(startCamera && !cameraOpened, { cameraOpened = true }, { day -> refuels.lastOrNull { it.date <= day }?.km ?: vehicle.initialKm }) { data ->
                data.receipt?.takeUnless { it.isEmpty }?.let { receipt ->
                    val read = mapOf(Amount.LITERS to receipt.ml, Amount.PRICE to receipt.milliPrice, Amount.TOTAL to receipt.cents)
                    // El precio de la gasolinera elegida sirve si en la foto no se lee.
                    val price = amounts[Amount.PRICE].takeIf { receipt.milliPrice == null && draft != null }
                    amounts = read.entries.fold(Amounts()) { all, (amount, value) ->
                        if (value == null) all else all.type(amount, scaledText(value, amount.decimals))
                    }
                    if (!price.isNullOrEmpty()) amounts = amounts.type(Amount.PRICE, price)
                    amountsNote = if (receipt.isSure) "" else "Revísalo: no he podido comprobar que litros × precio dé el importe."
                }
                data.km?.let {
                    km = it.km.toString()
                    kmNote = it.note
                }
                data.date?.takeIf { it <= LocalDate.now() }?.let { date = it }
            }
        }
        val last = refuels.lastOrNull()
        DateField("Fecha", date) { date = it }
        Field(
            "Cuentakilómetros", km, { km = it; kmNote = "" }, keyboard = KeyboardType.Number, suffix = "km",
            support = kmValue?.let { kmWarning(refuels, refuel?.id ?: 0, date, it) }
                ?: kmNote.ifEmpty { null }
                ?: (last?.km ?: vehicle.initialKm)?.takeIf { refuel == null }?.let { "Último: ${km(it)}" },
            isError = kmValue?.let { kmWarning(refuels, refuel?.id ?: 0, date, it) } != null,
        )
        Field(
            if (electric) "Energía" else "Litros", amounts[Amount.LITERS], { amounts = amounts.type(Amount.LITERS, it); amountsNote = "" },
            keyboard = KeyboardType.Decimal, suffix = fuel.energy.unit,
        )
        Field(
            "Precio", amounts[Amount.PRICE], { amounts = amounts.type(Amount.PRICE, it); amountsNote = "" },
            keyboard = KeyboardType.Decimal, suffix = "€/${fuel.energy.unit}",
            support = if (electric) "Pon 0 si ha sido gratis." else null,
        )
        Field(
            "Importe", amounts[Amount.TOTAL], { amounts = amounts.type(Amount.TOTAL, it); amountsNote = "" },
            keyboard = KeyboardType.Decimal, suffix = "€",
            support = amounts.mismatch?.let { "${if (electric) "kWh" else "Litros"} × precio son ${euros(it)}. Se guardará el importe que has escrito." }
                ?: amountsNote.ifEmpty { null },
        )
        SwitchRow(if (electric) "Carga completa" else "Depósito lleno", full) { full = it }
        if (electric) {
            Text(
                "Al 100 % o hasta tu límite de siempre, por ejemplo el 80 %. El consumo se calcula entre cargas completas.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        SwitchRow(if (electric) "Me faltó apuntar alguna recarga anterior" else "Me faltó apuntar algún repostaje anterior", missed) { missed = it }
        if (!mixed && fuels.size > 1) Choice("Combustible", fuel, fuels, Fuel::label) { fuel = it }
        Field(if (electric) "Punto de carga" else "Gasolinera", station, { station = it })
        Field("Notas", notes, { notes = it })
    }
}

/**
 * Hace o elige las fotos y lee lo que pueda. Con la cámara van seguidas, primero la del surtidor y luego la del
 * cuadro; si solo se hace una, se lee esa. Con [startCamera] la cámara se abre nada más entrar.
 */
@Composable
private fun PhotoButtons(startCamera: Boolean, onStarted: () -> Unit, lastKm: (LocalDate) -> Int?, onRead: (PhotoData) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var reading by remember { mutableStateOf(false) }
    var status by rememberSaveable { mutableStateOf("") }
    var shot by rememberSaveable { mutableIntStateOf(0) }

    fun read(images: List<Uri>) {
        reading = true
        status = "Leyendo…"
        scope.launch {
            val data = try {
                withContext(Dispatchers.IO) { readPhotos(context, images, lastKm) }
            } catch (_: IOException) {
                PhotoData()
            } finally {
                deleteCameraPhotos(context)
                reading = false
            }
            val amounts = data.receipt?.takeUnless { it.isEmpty }
            status = when {
                amounts == null && data.km == null ->
                    "No he encontrado los datos. Prueba de frente, más cerca y sin reflejos en los números."
                amounts == null -> "He leído los km, pero no el surtidor ni el tique."
                data.km == null -> "He leído el repostaje, pero no los km."
                data.date == null -> "Revisa los datos y la fecha: la foto no la trae."
                else -> "Revisa los datos antes de guardar."
            }
            onRead(data)
        }
    }

    val gallery = rememberLauncherForActivityResult(PickMultipleVisualMedia(MAX_PHOTOS)) { if (it.isNotEmpty()) read(it) }
    lateinit var takePhoto: (Int) -> Unit
    val camera = rememberLauncherForActivityResult(TakePicture()) { taken ->
        when {
            taken && shot == 0 -> takePhoto(1)
            taken -> read(listOf(cameraPhoto(context, 0), cameraPhoto(context, 1)))
            shot == 1 -> read(listOf(cameraPhoto(context, 0)))
        }
    }
    takePhoto = { index ->
        shot = index
        try {
            camera.launch(cameraPhoto(context, index))
            val what = if (index == 0) "Foto 1 de 2: el surtidor o el tique" else "Foto 2 de 2: el cuadro, con los km y el parcial"
            Toast.makeText(context, what, Toast.LENGTH_LONG).show()
        } catch (_: ActivityNotFoundException) {
            status = "No hay ninguna aplicación de cámara."
        }
    }
    LaunchedEffect(Unit) {
        if (startCamera) {
            onStarted()
            takePhoto(0)
        }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton({ takePhoto(0) }, Modifier.weight(1f), enabled = !reading) {
            AppIcon(R.drawable.ic_camera, null)
            Text("Hacer fotos", Modifier.padding(start = 8.dp))
        }
        OutlinedButton(
            { gallery.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }, Modifier.weight(1f), enabled = !reading,
        ) { Text("Elegir fotos") }
    }
    Text(
        status.ifEmpty { "Surtidor o tique, y cuadro con los km. Antes de poner el parcial a cero." },
        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
    )
}
