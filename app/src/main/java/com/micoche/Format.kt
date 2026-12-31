package com.micoche

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

val SPAIN: Locale = Locale.forLanguageTag("es-ES")
private val DATE = DateTimeFormatter.ofPattern("d MMM yyyy", SPAIN)

fun LocalDate.pretty(): String = format(DATE)

fun number(value: Double, decimals: Int): String = NumberFormat.getNumberInstance(SPAIN).apply {
    minimumFractionDigits = decimals
    maximumFractionDigits = decimals
    roundingMode = RoundingMode.HALF_UP
}.format(value)

fun euros(cents: Int) = number(cents / 100.0, 2) + " €"
fun liters(ml: Int) = number(ml / 1000.0, 2) + " L"
fun pricePerLiter(milli: Int) = number(milli / 1000.0, 3) + " €/L"
fun Refuel.quantity() = number(ml / 1000.0, 2) + " " + fuel.energy.unit
fun Refuel.unitPrice() = number(milliPrice / 1000.0, 3) + " €/" + fuel.energy.unit
fun km(value: Int) = number(value.toDouble(), 0) + " km"

/** "43,02" con 3 decimales -> 43020. Admite coma o punto; null si no es un número positivo. */
fun parseScaled(text: String, decimals: Int): Int? {
    val value = text.trim().replace(',', '.').toBigDecimalOrNull() ?: return null
    if (value.signum() < 0) return null
    val scaled = value.movePointRight(decimals).setScale(0, RoundingMode.HALF_UP)
    return if (scaled <= BigDecimal(Int.MAX_VALUE)) scaled.toInt() else null
}

/** Lo contrario de [parseScaled], para rellenar un campo: 43020 -> "43,02". */
fun scaledText(value: Int, decimals: Int): String =
    BigDecimal(value).movePointLeft(decimals).stripTrailingZeros().toPlainString().replace('.', ',')
