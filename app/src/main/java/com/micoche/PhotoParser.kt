package com.micoche

import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt

/** Km leídos del cuadro. [note] dice qué revisar; vacía si la cuenta con el parcial los confirma. */
data class KmReading(val km: Int, val note: String)

/** Lo leído en todas las fotos de un repostaje. */
data class PhotoData(val receipt: Receipt? = null, val km: KmReading? = null, val date: LocalDate? = null)

private val LITERS_LABEL = Regex("""litros|volumen""", RegexOption.IGNORE_CASE)
private val PRICE_LABEL = Regex("""precio|€\s?/""", RegexOption.IGNORE_CASE)
private val TOTAL_LABEL = Regex("""importe|total|a pagar""", RegexOption.IGNORE_CASE)
private val PLAIN_NUMBER = Regex("""\d{1,3}[.,]?\s?\d{2,3}""")
private val PRICES = 800..2_500

/** Un surtidor o un tique, y no el cuadro del coche. */
fun isPump(lines: List<OcrLine>) =
    listOf(LITERS_LABEL, PRICE_LABEL, TOTAL_LABEL).count { label -> lines.any { label.containsMatchIn(it.text) } } >= 2

/**
 * Los surtidores enseñan siempre dos decimales en litros e importe y tres en el precio, así que la coma no hace falta.
 * Si a un número le falta un dígito, litros × precio dice cuál es.
 */
fun parsePump(numbers: List<SegmentNumber>, lines: List<OcrLine>): Receipt {
    fun row(label: Regex): List<String> = lines.filter { label.containsMatchIn(it.text) }.flatMap { line ->
        fun beside(top: Int, bottom: Int) =
            abs(top + bottom - line.top - line.bottom) < maxOf(bottom - top, line.bottom - line.top)
        numbers.filter { beside(it.top, it.bottom) }.map { it.digits }.ifEmpty {
            lines.filter { beside(it.top, it.bottom) }.mapNotNull { PLAIN_NUMBER.find(it.text)?.value?.filter(Char::isDigit) }
        }
    }.distinct()

    val prices = row(PRICE_LABEL).mapNotNull {
        // Lo que se pierde es el 1 del principio, que es muy estrecho.
        (if (it.length == 3) 1000 + it.toInt() else it.toInt()).takeIf(PRICES::contains)
    }
    val liters = row(LITERS_LABEL).map { it.toInt() * 10 }.filter { it in 1_000..200_000 }
    val totals = row(TOTAL_LABEL)
    for (ml in liters) for (price in prices) {
        val cents = totalCents(ml, price)
        for (near in listOf(cents, cents - 1, cents + 1)) {
            val text = near.toString()
            if (totals.any { it.length >= 3 && it.trimStart('0').length >= text.length - 1 && (text.startsWith(it) || text == it.trimStart('0')) }) {
                return Receipt(ml, price, near, null)
            }
        }
    }
    val total = totals.map { it.toInt() }.firstOrNull { it in 100..50_000 }
    val ml = liters.firstOrNull()
    val price = prices.firstOrNull()
    // Sin cuadrar, un importe al que le puede faltar un dígito estorba más que ayuda.
    return Receipt(ml, price, total.takeIf { ml == null || price == null }?.takeIf { it >= 1_000 }, null)
}

private val ODOMETER = Regex("""(?<![\d.,])(\d{1,3}[. ]\d{3}|\d{4,6})(?![\d]|[.,]\d)""")
private val TRIP = Regex("""(?<![\d.,])(\d{1,3})[.,](\d)(?!\d)""")
private const val MAX_JUMP = 10_000

/**
 * El cuadro enseña muchos números: los km totales son los que siguen al último repostaje ([last]).
 * Si además se ve el parcial, puesto a cero en cada repostaje, la suma confirma o corrige lo leído.
 */
fun parseDashboard(rows: List<String>, last: Int?): KmReading? {
    val read = rows.flatMap { row -> ODOMETER.findAll(row).map { it.value.filter(Char::isDigit).toInt() to row } }
    if (last == null) return read.maxByOrNull { it.first }?.let { KmReading(it.first, "Revísalo: es el primer dato y no puedo compararlo.") }

    for ((km, row) in read) {
        val rest = row.replaceFirst(km.toString(), " ")
        val trips = (TRIP.findAll(rest).map { it.groupValues[1].toInt() * 10 + it.groupValues[2].toInt() } +
            // La coma del parcial se pierde a menudo.
            Regex("""\b\d{3,4}\b""").findAll(rest).map { it.value.toInt() }).filter { it >= 300 }
        for (trip in trips) {
            val expected = last + (trip / 10f).roundToInt()
            if (abs(km - expected) <= 2) return KmReading(km, "")
            val a = km.toString()
            val b = expected.toString()
            if (a.length == b.length && a.indices.count { a[it] != b[it] } == 1) {
                return KmReading(expected, "Revísalo: en la foto parece ${km(km)}, pero con el parcial salen ${km(expected)}.")
            }
        }
    }
    return read.map { it.first }.filter { it in last + 1..last + MAX_JUMP }.minOrNull()
        ?.let { KmReading(it, "Revísalo: no he podido compararlo con el parcial.") }
}
