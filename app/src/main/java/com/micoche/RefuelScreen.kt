package com.micoche

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.TakePicture
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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

@Composable
fun RefuelList(garage: Garage, padding: PaddingValues, onOpen: (Refuel) -> Unit) {
    val refuels = remember(garage) { garage.refuels.asReversed() }
    val consumption = remember(garage) { consumptions(garage.refuels).associateBy { it.refuelId } }
    LazyColumn(contentPadding = padding, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (refuels.isEmpty()) item { Empty("Aún no hay repostajes. Añade el primero con el botón +.") }
        items(refuels, key = { it.id }) { refuel ->
            ItemCard(
                refuel.date.pretty(), euros(refuel.cents),
                listOfNotNull(refuel.summary(), consumption[refuel.id]?.let { consumptionText(it.per100) }).joinToString("\n"),
            ) { onOpen(refuel) }
        }
    }
}

fun Refuel.summary() = listOfNotNull(
    km(km),
    liters(ml),
    pricePerLiter(milliPrice),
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

@Composable
fun RefuelForm(
    refuel: Refuel?,
    draft: RefuelDraft?,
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
                ?: draft?.let { Amounts().type(Amount.PRICE, scaledText(it.price, 3)) }
                ?: Amounts(),
        )
    }
    var full by rememberSaveable { mutableStateOf(refuel?.full ?: true) }
    var missed by rememberSaveable { mutableStateOf(refuel?.missed ?: false) }
    var fuel by rememberSaveable { mutableStateOf(refuel?.fuel ?: vehicle.fuel) }
    var station by rememberSaveable { mutableStateOf((refuel?.station ?: draft?.station).orEmpty()) }
    var notes by rememberSaveable { mutableStateOf(refuel?.notes.orEmpty()) }

    val kmValue = km.toIntOrNull()
    val ml = amounts.value(Amount.LITERS)
    val price = amounts.value(Amount.PRICE)
    val total = amounts.value(Amount.TOTAL)

    SubScreen(
        if (refuel == null) "Nuevo repostaje" else "Editar repostaje",
        onBack,
        onSave = {
            if (kmValue != null && ml != null && price != null && total != null) {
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
        canSave = kmValue != null && ml != null && price != null && total != null,
        onDelete = refuel?.let { { onDelete(it) } },
    ) {
        if (refuel == null) {
            ReceiptButtons { receipt ->
                fun fill(amount: Amount, value: Int?) {
                    if (value != null) amounts = amounts.type(amount, scaledText(value, amount.decimals))
                }
                amounts = Amounts()
                fill(Amount.LITERS, receipt.ml)
                fill(Amount.PRICE, receipt.milliPrice)
                fill(Amount.TOTAL, receipt.cents)
                receipt.date?.takeIf { it <= LocalDate.now() }?.let { date = it }
            }
        }
        val last = refuels.lastOrNull()
        DateField("Fecha", date) { date = it }
        Field(
            "Cuentakilómetros", km, { km = it }, keyboard = KeyboardType.Number, suffix = "km",
            support = kmValue?.let { kmWarning(refuels, refuel?.id ?: 0, date, it) }
                ?: last?.takeIf { refuel == null }?.let { "Último: ${km(it.km)}" },
            isError = kmValue?.let { kmWarning(refuels, refuel?.id ?: 0, date, it) } != null,
        )
        Field(
            "Litros", amounts[Amount.LITERS], { amounts = amounts.type(Amount.LITERS, it) },
            keyboard = KeyboardType.Decimal, suffix = "L",
        )
        Field(
            "Precio", amounts[Amount.PRICE], { amounts = amounts.type(Amount.PRICE, it) },
            keyboard = KeyboardType.Decimal, suffix = "€/L",
        )
        Field(
            "Importe", amounts[Amount.TOTAL], { amounts = amounts.type(Amount.TOTAL, it) },
            keyboard = KeyboardType.Decimal, suffix = "€",
            support = amounts.mismatch?.let { "Litros × precio son ${euros(it)}. Se guardará el importe que has escrito." },
        )
        SwitchRow("Depósito lleno", full) { full = it }
        SwitchRow("Me faltó apuntar algún repostaje anterior", missed) { missed = it }
        Choice("Combustible", fuel, Fuel.entries, Fuel::label) { fuel = it }
        Field("Gasolinera", station, { station = it })
        Field("Notas", notes, { notes = it })
    }
}

/** Foto o imagen del tique: rellena lo que consiga leer. */
@Composable
private fun ReceiptButtons(onRead: (Receipt) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var reading by remember { mutableStateOf(false) }
    var status by rememberSaveable { mutableStateOf("") }

    fun read(image: Uri) {
        reading = true
        status = "Leyendo el tique…"
        scope.launch {
            val receipt = try {
                withContext(Dispatchers.IO) { readReceipt(context, image) }
            } catch (_: IOException) {
                null
            }
            reading = false
            status = if (receipt == null || receipt.isEmpty) {
                "No he encontrado los datos en la imagen. Prueba con más luz y el tique estirado."
            } else {
                onRead(receipt)
                "Revisa los datos leídos y añade los km."
            }
        }
    }

    val gallery = rememberLauncherForActivityResult(PickVisualMedia()) { it?.let(::read) }
    val camera = rememberLauncherForActivityResult(TakePicture()) { if (it) read(receiptPhoto(context)) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton({
            try {
                camera.launch(receiptPhoto(context))
            } catch (_: ActivityNotFoundException) {
                status = "No hay ninguna aplicación de cámara."
            }
        }, Modifier.weight(1f), enabled = !reading) {
            AppIcon(R.drawable.ic_camera, null)
            Text("Foto del tique", Modifier.padding(start = 8.dp))
        }
        OutlinedButton({ gallery.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }, enabled = !reading) {
            Text("Elegir imagen")
        }
    }
    if (status.isNotEmpty()) Text(status, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
