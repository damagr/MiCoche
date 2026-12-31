package com.micoche

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/** Consumo entre dos depósitos llenos o dos cargas completas. */
data class Consumption(val refuelId: Long, val date: LocalDate, val km: Int, val ml: Int, val energy: Energy = Energy.FUEL) {
    val per100 get() = ml / 10.0 / km
}

/**
 * De lleno a lleno: los litros de los repostajes parciales se suman al siguiente lleno.
 * Si falta un repostaje no se sabe lo gastado, así que se vuelve a empezar.
 * Un híbrido enchufable lleva dos cuentas aparte, cada una sobre todos los km. [refuels] en orden cronológico.
 */
fun consumptions(refuels: List<Refuel>): List<Consumption> =
    Energy.entries.flatMap { energy -> consumptions(refuels.filter { it.fuel.energy == energy }, energy) }

private fun consumptions(refuels: List<Refuel>, energy: Energy): List<Consumption> {
    val result = mutableListOf<Consumption>()
    var startKm: Int? = null
    var ml = 0
    for (refuel in refuels) {
        if (refuel.missed) startKm = null
        ml += refuel.ml
        if (refuel.full) {
            val km = startKm?.let { refuel.km - it }
            if (km != null && km > 0) result += Consumption(refuel.id, refuel.date, km, ml, energy)
            startKm = refuel.km
            ml = 0
        }
    }
    return result
}

fun List<Consumption>.average(): Double? =
    if (isEmpty()) null else sumOf { it.ml.toLong() } / 10.0 / sumOf { it.km }

/** Precio medio pagado por litro o kWh, en milésimas de euro. */
fun averagePrice(refuels: List<Refuel>): Int? {
    val ml = refuels.sumOf { it.ml.toLong() }
    return if (ml == 0L) null else (refuels.sumOf { it.cents.toLong() } * 10_000 / ml).toInt()
}

enum class SpendKind(val label: String) { FUEL("Combustible"), ELECTRICITY("Electricidad"), SERVICE("Mantenimiento"), FEES("Seguro, ITV e impuestos") }

data class Expense(val date: LocalDate, val cents: Int, val kind: SpendKind = SpendKind.SERVICE)

private val FEES = Regex("\\b(?:seguro|itv|impuesto|ivtm)\\b", RegexOption.IGNORE_CASE)

/** Los vencimientos renovados están en el historial, con el nombre del vencimiento. */
private fun kindOf(service: Service, garage: Garage) =
    if (FEES.containsMatchIn(service.type) || garage.deadlines.any { it.title == service.type }) SpendKind.FEES else SpendKind.SERVICE

/** Pagos de vencimientos que ya han llegado. Al renovar pasan al historial. */
private fun paid(garage: Garage, today: LocalDate) =
    garage.deadlines.flatMap { it.payments }.filter { it.date <= today }.map { Expense(it.date, it.cents, SpendKind.FEES) }

fun expenses(garage: Garage, today: LocalDate) =
    garage.refuels.map { Expense(it.date, it.cents, if (it.fuel.energy == Energy.FUEL) SpendKind.FUEL else SpendKind.ELECTRICITY) } +
        garage.services.map { Expense(it.date, it.cents, kindOf(it, garage)) } + paid(garage, today)

/** Gasto de los últimos [count] meses, incluidos los meses sin gastos. */
fun spendByMonth(expenses: List<Expense>, today: LocalDate, count: Int = 12): List<Pair<YearMonth, Int>> {
    val sums = expenses.groupBy { YearMonth.from(it.date) }.mapValues { (_, list) -> list.sumOf { it.cents } }
    val last = YearMonth.from(today)
    return (count - 1 downTo 0).map { last.minusMonths(it.toLong()) }.map { it to (sums[it] ?: 0) }
}

/** [amounts]: mililitros y Wh. */
data class YearSummary(val year: Int, val km: Int, val amounts: Map<Energy, Int>, val fuelCents: Int, val serviceCents: Int) {
    val cents get() = fuelCents + serviceCents
}

private fun readings(garage: Garage) = (garage.refuels.map { it.date to it.km } + garage.services.map { it.date to it.km })
    .sortedWith(compareBy({ it.first }, { it.second }))

/** Cuentakilómetros estimado en una fecha, o null si no hay ningún apunte. */
fun estimatedKm(garage: Garage, date: LocalDate) = readings(garage).takeIf { it.isNotEmpty() }?.let { odometerAt(it, date) }

/** Un resumen por año. Los km del 1 de enero se estiman entre los dos apuntes más cercanos. */
fun yearSummaries(garage: Garage, today: LocalDate): List<YearSummary> {
    val readings = readings(garage)
    val paid = paid(garage, today)
    if (readings.isEmpty()) return emptyList()
    return (readings.first().first.year..readings.last().first.year).map { year ->
        val refuels = garage.refuels.filter { it.date.year == year }
        YearSummary(
            year,
            odometerAt(readings, LocalDate.of(year + 1, 1, 1)) - odometerAt(readings, LocalDate.of(year, 1, 1)),
            refuels.groupBy { it.fuel.energy }.mapValues { (_, list) -> list.sumOf { it.ml } },
            refuels.sumOf { it.cents },
            garage.services.filter { it.date.year == year }.sumOf { it.cents } + paid.filter { it.date.year == year }.sumOf { it.cents },
        )
    }
}

private fun odometerAt(readings: List<Pair<LocalDate, Int>>, date: LocalDate): Int {
    val before = readings.lastOrNull { it.first <= date } ?: return readings.first().second
    val after = readings.firstOrNull { it.first > date } ?: return before.second
    val days = ChronoUnit.DAYS.between(before.first, after.first)
    return before.second + ((after.second - before.second) * ChronoUnit.DAYS.between(before.first, date) / days).toInt()
}

/** Céntimos de combustible y electricidad por km. El primer repostaje no cuenta: se gastó en km que no se conocen. */
fun fuelCostPerKm(refuels: List<Refuel>): Double? {
    if (refuels.size < 2) return null
    val km = refuels.last().km - refuels.first().km
    return if (km > 0) refuels.drop(1).sumOf { it.cents } / km.toDouble() else null
}

fun kmPerMonth(refuels: List<Refuel>): Int? {
    if (refuels.size < 2) return null
    val days = ChronoUnit.DAYS.between(refuels.first().date, refuels.last().date)
    return if (days >= 30) ((refuels.last().km - refuels.first().km) * 30.44 / days).toInt() else null
}
