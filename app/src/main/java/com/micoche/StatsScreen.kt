package com.micoche

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val MONTH = DateTimeFormatter.ofPattern("MMMM yyyy", SPAIN)
private val MONTH_LETTER = DateTimeFormatter.ofPattern("MMMMM", SPAIN)
private val MONTH_SHORT = DateTimeFormatter.ofPattern("MMM", SPAIN)

/** Periodo elegido: un año concreto o uno de estos. */
private const val LAST_YEAR = -1
private const val ALL = 0

fun consumptionText(per100: Double, energy: Energy) = number(per100, 2) + " " + energy.per100

@Composable
fun StatsScreen(garage: Garage, padding: PaddingValues) {
    val today = remember { LocalDate.now() }
    val years = remember(garage) { yearSummaries(garage, today) }
    var chosen by rememberSaveable { mutableIntStateOf(LAST_YEAR) }
    // El año elegido puede no existir en otro vehículo.
    val year = years.find { it.year == chosen }
    val period = if (chosen > 0 && year == null) LAST_YEAR else chosen
    fun inPeriod(date: LocalDate) = when (period) {
        LAST_YEAR -> date > today.minusYears(1)
        ALL -> true
        else -> date.year == period
    }
    val refuels = remember(garage, period) { garage.refuels.filter { inPeriod(it.date) } }
    // Se calcula con todo y luego se filtra: el primero del periodo necesita el depósito lleno anterior.
    val consumption = remember(garage, period) { consumptions(garage.refuels).filter { inPeriod(it.date) } }
    // Además de lo que gasta el coche, lo que haya apuntado de antes de cambiarle el combustible.
    val energies = remember(garage) { (garage.vehicles.first().energies + garage.refuels.map { it.fuel.energy }).distinct().sorted() }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(period == LAST_YEAR, { chosen = LAST_YEAR }, { Text("Último año") })
            FilterChip(period == ALL, { chosen = ALL }, { Text("Todo") })
            years.asReversed().forEach { FilterChip(period == it.year, { chosen = it.year }, { Text(it.year.toString()) }) }
        }
        if (years.isEmpty()) {
            Empty("Cuando apuntes ${if (Energy.FUEL in energies) "repostajes" else "recargas"} o mantenimientos verás aquí tus gastos y consumos.")
            return@Column
        }
        if (year != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Tile("Gasto total", number(year.cents / 100.0, 0), "€", Modifier.weight(1f))
                Tile("Distancia", number(year.km.toDouble(), 0), "km", Modifier.weight(1f))
            }
        }
        energies.forEach { energy ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Tile("Consumo medio", consumption.filter { it.energy == energy }.average()?.let { number(it, 2) }, energy.per100, Modifier.weight(1f))
                Tile(
                    "Precio medio", averagePrice(refuels.filter { it.fuel.energy == energy })?.let { number(it / 1000.0, 3) },
                    "€/${energy.unit}", Modifier.weight(1f),
                )
            }
        }
        if (energies.size > 1) {
            Text(
                "Cada consumo se reparte entre todos los km, los hechos con combustible y los hechos con electricidad.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Tile("${energies.singleOrNull()?.label ?: "Energía"} por km", fuelCostPerKm(refuels)?.let { number(it, 1) }, "céntimos", Modifier.weight(1f))
            Tile("Distancia al mes", kmPerMonth(refuels)?.let { number(it.toDouble(), 0) }, "km", Modifier.weight(1f))
        }

        val all = remember(garage) { expenses(garage, today) }
        val spent = remember(garage, period) {
            val chosenOnes = all.filter { inPeriod(it.date) }
            val unused = listOfNotNull(SpendKind.FUEL.takeIf { Energy.FUEL !in energies }, SpendKind.ELECTRICITY.takeIf { Energy.ELECTRICITY !in energies })
            (SpendKind.entries - unused.toSet()).map { kind -> kind to chosenOnes.filter { it.kind == kind }.sumOf { it.cents } }
        }
        SpendPanel(spent)

        fun axis(date: LocalDate) = if (period != ALL) date.format(MONTH_SHORT) else date.year.toString()
        energies.forEach { energy ->
            val list = consumption.filter { it.energy == energy }
            if (list.size < 2) return@forEach
            ChartCard(
                if (energies.size > 1) "Consumo de ${energy.label.lowercase()}" else "Consumo",
                list.map { ChartPoint(it.date.toEpochDay().toDouble(), it.per100, it.date.pretty(), axis(it.date)) },
                bars = false, format = { consumptionText(it, energy) }, axis = { number(it, 1) },
            )
        }
        energies.forEach { energy ->
            val list = refuels.filter { it.fuel.energy == energy }
            if (list.size < 2) return@forEach
            ChartCard(
                if (energy == Energy.FUEL) "Precio del litro" else "Precio del kWh",
                list.map { ChartPoint(it.date.toEpochDay().toDouble(), it.milliPrice / 1000.0, it.date.pretty(), axis(it.date)) },
                bars = false, format = { number(it, 3) + " €/${energy.unit}" }, axis = { number(it, 2) },
            )
        }
        fun spend(expenses: List<Expense>) = if (period != ALL) {
            spendByMonth(expenses, if (year != null) LocalDate.of(year.year, 12, 1) else today).mapIndexed { i, (month, cents) ->
                ChartPoint(i.toDouble(), cents / 100.0, month.format(MONTH), month.format(MONTH_LETTER).uppercase())
            }
        } else {
            years.mapIndexed { i, it ->
                val cents = expenses.filter { expense -> expense.date.year == it.year }.sumOf { expense -> expense.cents }
                ChartPoint(i.toDouble(), cents / 100.0, it.year.toString(), it.year.toString())
            }
        }
        val each = if (period != ALL) "por mes" else "por año"
        listOf("Gasto total" to all, "Mantenimiento" to all.filter { it.kind == SpendKind.SERVICE }).forEach { (title, expenses) ->
            val points = spend(expenses)
            if (points.any { it.value > 0 }) {
                ChartCard("$title $each", points, bars = true, format = { number(it, 2) + " €" }, axis = { number(it, 0) })
            }
        }

        SectionTitle("Resumen por años")
        Panel(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                YearRow("Año", "km", energies.map { if (it == Energy.FUEL) "Litros" else "kWh" }, "Gasto")
                HorizontalDivider()
                years.asReversed().forEach {
                    YearRow(it.year.toString(), number(it.km.toDouble(), 0), energies.map { energy -> number((it.amounts[energy] ?: 0) / 1000.0, 0) }, euros(it.cents))
                }
            }
        }
        Text(
            "Los km de cada año se estiman a partir de los apuntes más cercanos al 1 de enero.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** En qué se ha ido el dinero del periodo. */
@Composable
private fun SpendPanel(spent: List<Pair<SpendKind, Int>>) {
    val total = spent.sumOf { it.second }
    if (total == 0) return
    Panel(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("En qué se va", style = MaterialTheme.typography.titleMedium)
            spent.forEach { (kind, cents) ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row {
                        Text(kind.label, Modifier.weight(1f))
                        Text(euros(cents))
                    }
                    LinearProgressIndicator(
                        { cents / total.toFloat() }, Modifier.fillMaxWidth().clearAndSetSemantics {}, gapSize = 0.dp, drawStopIndicator = {},
                    )
                }
            }
            HorizontalDivider()
            Row {
                Text("Total", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Text(euros(total), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
private fun YearRow(year: String, km: String, amounts: List<String>, spend: String) {
    Row {
        Text(year, Modifier.weight(1f))
        Text(km, Modifier.weight(1.2f), textAlign = TextAlign.End)
        amounts.forEach { Text(it, Modifier.weight(1.2f), textAlign = TextAlign.End) }
        Text(spend, Modifier.weight(1.8f), textAlign = TextAlign.End)
    }
}

@Composable
fun Tile(label: String, value: String?, unit: String, modifier: Modifier) {
    Panel(modifier) {
        Column(Modifier.padding(16.dp)) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value ?: "–", style = MaterialTheme.typography.headlineMedium)
            Text(unit, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
