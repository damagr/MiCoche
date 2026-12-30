package com.micoche

import java.time.DateTimeException
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.tan

/** Trozo de texto leído de la foto, con su posición en píxeles y su inclinación en grados. */
data class OcrLine(val text: String, val left: Int, val top: Int, val bottom: Int, val right: Int = left, val angle: Float = 0f)

/** Lo que se ha podido leer del tique; null lo que no. */
data class Receipt(val ml: Int?, val milliPrice: Int?, val cents: Int?, val date: LocalDate?) {
    val isEmpty get() = ml == null && milliPrice == null && cents == null

    /** Los tres números se confirman entre sí. */
    val isSure get() = ml != null && milliPrice != null && cents != null && abs(totalCents(ml, milliPrice) - cents) <= 2
}

/**
 * Junta en una fila lo que está a la misma altura: el lector separa la etiqueta de su importe.
 * De izquierda a derecha y cada trozo con el anterior más cercano, porque el papel sale torcido y abombado en las fotos.
 */
fun toRows(lines: List<OcrLine>): List<String> {
    val slope = tan(Math.toRadians(tilt(lines).toDouble()))
    class Piece(val line: OcrLine) {
        val y = (line.top + line.bottom) / 2 - slope * (line.left + line.right) / 2
        /** La caja de un texto torcido es más alta que el texto. */
        val height = line.bottom - line.top - abs(slope) * (line.right - line.left)
    }
    val rows = mutableListOf<MutableList<Piece>>()
    for (piece in lines.sortedBy { it.left }.map(::Piece)) {
        val row = rows.filter {
            val last = it.last()
            piece.line.left >= last.line.right - piece.height && abs(piece.y - last.y) <= maxOf(piece.height, last.height) / 2
        }.minByOrNull { abs(piece.y - it.last().y) }
        if (row != null) row += piece else rows += mutableListOf(piece)
    }
    return rows.sortedBy { row -> row.sumOf { it.y } / row.size }.map { row -> row.joinToString(" ") { it.line.text } }
}

/** Inclinación de la foto en grados: la mediana, contando más los textos largos, que son los que mejor la miden. */
private fun tilt(lines: List<OcrLine>): Float {
    val sorted = lines.filter { abs(it.angle) < 20 }.sortedBy { it.angle }
    var left = sorted.sumOf { it.right - it.left } / 2
    return sorted.firstOrNull { left -= it.right - it.left; left <= 0 }?.angle ?: 0f
}

private val NUMBER = Regex("""(?<![\d.,/:-])(\d{1,4})\s?[.,]\s?(\d{1,3})(?![\d/:-]|[.,]\d)""")
private val DATE = Regex("""\b(\d{1,2})[/.-](\d{1,2})[/.-](20\d{2}|\d{2})\b""")
private val LITERS = Regex("""litros|volumen|cantidad|\blts?\b|\d\s?l\b""", RegexOption.IGNORE_CASE)
private val PRICE = Regex("""precio|p\.?v\.?p|/\s?l""", RegexOption.IGNORE_CASE)
private val TOTAL = Regex("""total|importe|pagar""", RegexOption.IGNORE_CASE)

private class Value(val milli: Int, val decimals: Int, val row: String)

/**
 * Busca tres números que cumplan litros × precio = importe, que es lo que los distingue
 * del IVA, la base y demás. Si no los hay, se fía de las etiquetas.
 */
fun parseReceipt(rows: List<String>): Receipt {
    val values = rows.flatMap { row ->
        NUMBER.findAll(row.replace(DATE, " ")).map {
            val decimals = it.groupValues[2]
            Value(it.groupValues[1].toInt() * 1000 + decimals.padEnd(3, '0').toInt(), decimals.length, row)
        }
    }
    val liters = values.filter { it.milli in 1_000..200_000 }
    val prices = values.filter { it.milli in 500..3_000 && it.decimals >= 2 }
    val totals = values.filter { it.milli in 1_000..500_000 && it.decimals == 2 }
    fun score(liter: Value, price: Value, total: Value) =
        (if (LITERS in liter.row) 2 else 0) + (if (PRICE in price.row) 2 else 0) + (if (TOTAL in total.row) 2 else 0) +
            (if (price.decimals == 3) 1 else 0)

    val best = liters.flatMap { l -> prices.flatMap { p -> totals.map { Triple(l, p, it) } } }
        .filter { (l, p, t) -> l !== p && l !== t && p !== t && abs(totalCents(l.milli, p.milli) - t.milli / 10) <= 2 }
        .maxByOrNull { (l, p, t) -> score(l, p, t) }
    val date = rows.firstNotNullOfOrNull(::findDate)
    if (best != null) return Receipt(best.first.milli, best.second.milli, best.third.milli / 10, date)
    return Receipt(
        liters.firstOrNull { LITERS in it.row && PRICE !in it.row }?.milli,
        prices.firstOrNull { PRICE in it.row && it.decimals == 3 }?.milli,
        totals.lastOrNull { TOTAL in it.row }?.let { it.milli / 10 },
        date,
    )
}

private operator fun Regex.contains(text: String) = containsMatchIn(text)

fun findDate(row: String): LocalDate? {
    val (day, month, year) = DATE.find(row)?.destructured ?: return null
    return try {
        LocalDate.of(if (year.length == 2) 2000 + year.toInt() else year.toInt(), month.toInt(), day.toInt())
    } catch (_: DateTimeException) {
        null
    }
}
