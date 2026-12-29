package com.micoche

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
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
    vehicle: Vehicle,
    refuels: List<Refuel>,
    onBack: () -> Unit,
    onSave: (Refuel) -> Unit,
    onDelete: (Refuel) -> Unit,
) {
    var date by rememberSaveable { mutableStateOf(refuel?.date ?: LocalDate.now()) }
    var km by rememberSaveable { mutableStateOf(refuel?.km?.toString().orEmpty()) }
    var amounts by rememberSaveable(stateSaver = AmountsSaver) {
        mutableStateOf(refuel?.let(Amounts::of) ?: Amounts())
    }
    var full by rememberSaveable { mutableStateOf(refuel?.full ?: true) }
    var missed by rememberSaveable { mutableStateOf(refuel?.missed ?: false) }
    var fuel by rememberSaveable { mutableStateOf(refuel?.fuel ?: vehicle.fuel) }
    var station by rememberSaveable { mutableStateOf(refuel?.station.orEmpty()) }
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
