package com.micoche

import kotlin.math.abs
import kotlin.math.roundToInt

/** Imagen en gris, de 0 (negro) a 255. */
class Gray(val width: Int, val height: Int, val pixels: IntArray)

/** Número leído en una pantalla de segmentos, sin la coma. */
data class SegmentNumber(val digits: String, val left: Int, val top: Int, val right: Int, val bottom: Int)

/**
 * Lee números de siete segmentos, como los de un surtidor, que el lector de texto no entiende.
 *
 * Busca trazos oscuros más finos que una ventana, los une en dígitos, y mira en cada uno qué segmentos
 * están encendidos. Lo repite con varios tamaños y contrastes, y en cada sitio gana el número más repetido.
 */
fun readSegments(image: Gray): List<SegmentNumber> =
    searchSegments(image).ifEmpty {
        searchSegments(Gray(image.width, image.height, IntArray(image.pixels.size) { 255 - image.pixels[it] }))
    }

private const val MIN_DIGITS = 3
private const val MIN_HEIGHT = 24

private fun searchSegments(image: Gray): List<SegmentNumber> {
    val (w, h) = image.width to image.height
    val found = mutableListOf<Pair<SegmentNumber, Float>>()
    for (radius in intArrayOf(8, 12, 24)) {
        // Al cerrar la imagen desaparecen los trazos oscuros más finos que la ventana: la diferencia son los trazos.
        val closed = extreme(extreme(image.pixels, w, h, radius, 1), w, h, radius, -1)
        for (contrast in intArrayOf(7, 12, 20)) {
            val dark = BooleanArray(w * h) { (closed[it] - image.pixels[it]) * 100 > closed[it] * contrast }
            // El marco de la pantalla, que a veces toca los dígitos, y los hilos que deja al quitarlo.
            erase(dark, w, 1) { it > radius * 5 }
            erase(dark, w, w) { it <= 2 }
            for (join in intArrayOf(1, 3)) found += readRows(dark, w, h, join)
        }
    }
    val result = mutableListOf<SegmentNumber>()
    var rest: List<Pair<SegmentNumber, Float>> = found
    while (rest.isNotEmpty()) {
        // Los trozos de un número cuentan a favor del entero.
        val best = rest.maxBy { (number, quality) ->
            number.digits.length * rest.sumOf { (other, vote) ->
                if (other.digits in number.digits && other.overlaps(number)) vote.toDouble() else 0.0
            } + quality
        }.first
        result += best
        rest = rest.filterNot { it.first.overlaps(best) }
    }
    return result
}

private fun SegmentNumber.overlaps(other: SegmentNumber) =
    left < other.right && other.left < right && top < other.bottom && other.top < bottom

/** Máximo ([sign] 1) o mínimo (-1) en un cuadrado de lado 2·[radius]+1. */
private fun extreme(source: IntArray, w: Int, h: Int, radius: Int, sign: Int): IntArray {
    val half = IntArray(source.size)
    val result = IntArray(source.size)
    val queue = IntArray(maxOf(w, h))
    fun pass(from: IntArray, to: IntArray, start: Int, step: Int, count: Int) {
        var head = 0
        var tail = 0
        for (i in 0 until count + radius) {
            if (i < count) {
                val value = from[start + i * step] * sign
                while (tail > head && from[start + queue[tail - 1] * step] * sign <= value) tail--
                queue[tail++] = i
            }
            val center = i - radius
            if (center >= 0) {
                if (queue[head] < center - radius) head++
                to[start + center * step] = from[start + queue[head] * step]
            }
        }
    }
    for (y in 0 until h) pass(source, half, y * w, 1, w)
    for (x in 0 until w) pass(half, result, x, w, h)
    return result
}

/** Borra los tramos seguidos, de fila ([step] 1) o de columna ([step] = ancho), cuya longitud cumpla [drop]. */
private fun erase(dark: BooleanArray, w: Int, step: Int, drop: (Int) -> Boolean) {
    val (lines, length) = if (step == 1) dark.size / w to w else w to dark.size / w
    for (line in 0 until lines) {
        val first = if (step == 1) line * w else line
        var start = 0
        for (i in 0..length) {
            if (i < length && dark[first + i * step]) continue
            if (i > start && drop(i - start)) for (j in start until i) dark[first + j * step] = false
            start = i + 1
        }
    }
}

/** Mancha de trazos unidos. [edge] es su borde derecho en la mitad de arriba, donde no estorba la coma. */
private class Blob(val left: Int, val top: Int, val right: Int, val bottom: Int, val edge: Int) {
    val height get() = bottom - top + 1
}

private fun findBlobs(dark: BooleanArray, w: Int, h: Int, join: Int): List<Blob> {
    val seen = BooleanArray(dark.size)
    val stack = IntArray(dark.size)
    val blobs = mutableListOf<Blob>()
    for (first in dark.indices) {
        if (!dark[first] || seen[first]) continue
        var count = 0
        var next = 0
        stack[count++] = first
        seen[first] = true
        var left = w
        var right = 0
        var top = h
        var bottom = 0
        while (next < count) {
            val at = stack[next++]
            val x = at % w
            val y = at / w
            if (x < left) left = x
            if (x > right) right = x
            if (y < top) top = y
            if (y > bottom) bottom = y
            for (ny in maxOf(0, y - join - 1)..minOf(h - 1, y + join + 1)) {
                for (nx in maxOf(0, x - join - 1)..minOf(w - 1, x + join + 1)) {
                    val near = ny * w + nx
                    if (dark[near] && !seen[near]) {
                        seen[near] = true
                        stack[count++] = near
                    }
                }
            }
        }
        val height = bottom - top + 1
        if (height !in MIN_HEIGHT..h / 3 || right - left + 1 > height) continue
        var edge = left
        for (i in 0 until count) if (stack[i] / w < top + height * 0.45f) edge = maxOf(edge, stack[i] % w)
        blobs += Blob(left, top, right, bottom, edge)
    }
    return blobs.sortedBy { it.left }
}

private fun readRows(dark: BooleanArray, w: Int, h: Int, join: Int): List<Pair<SegmentNumber, Float>> {
    val blobs = findBlobs(dark, w, h, join)
    val used = mutableSetOf<Blob>()
    val numbers = mutableListOf<Pair<SegmentNumber, Float>>()
    for (first in blobs) {
        if (first in used) continue
        val row = mutableListOf(first)
        for (blob in blobs) {
            val last = row.last()
            val size = last.height
            if (blob.left > last.left && blob.edge - last.edge in size * 3 / 10..size * 3 / 2 &&
                abs(blob.top - last.top) < size * 0.2f && abs(blob.bottom - last.bottom) < size * 0.25f
            ) row += blob
        }
        if (row.size < MIN_DIGITS) continue
        used += row
        // Ni la inclinación ni el ancho se conocen: gana la combinación que deja los dígitos más claros.
        val tries = (0..4).flatMap { slant -> (0..4).mapNotNull { readRow(dark, w, h, row, slant * 0.05f, 0.35f + it * 0.07f) } }
        tries.maxByOrNull { it.first.digits.length * it.second }?.let { numbers += it }
    }
    return numbers
}

/** [slant] y [thin]: lo que se inclinan los dígitos y su ancho, en proporción a su altura. */
private fun readRow(dark: BooleanArray, w: Int, h: Int, row: List<Blob>, slant: Float, thin: Float): Pair<SegmentNumber, Float>? {
    val height = row.map { it.height }.sorted()[row.size / 2]
    val digits = row.map { blob ->
        // Los restos del marco pueden mover el borde.
        (-3..1).mapNotNull { readDigit(dark, w, h, blob.edge + it * 0.03f * height, blob.top, height, thin * height, slant) }
            .maxByOrNull { it.second }
    }
    var best: Pair<SegmentNumber, Float>? = null
    var start = 0
    while (start < row.size) {
        var end = start
        // En una pantalla los dígitos están siempre a la misma distancia.
        while (end < row.size && digits[end] != null) {
            if (end - start >= 2) {
                val pitch = (row[end - 1].edge - row[start].edge) / (end - 1f - start)
                if (abs(row[end].edge - row[end - 1].edge - pitch) > pitch * 0.2f) break
            }
            end++
        }
        if (end - start >= maxOf(MIN_DIGITS, (best?.first?.digits?.length ?: 0) + 1)) {
            val part = row.subList(start, end)
            val read = digits.subList(start, end).filterNotNull()
            best = SegmentNumber(
                read.joinToString("") { it.first.toString() }, part.first().left, part.minOf { it.top },
                part.last().right, part.maxOf { it.bottom },
            ) to read.map { it.second }.average().toFloat()
        }
        start = maxOf(end, start + 1)
    }
    return best
}

// Segmentos encendidos, en orden: arriba, arriba-dcha., abajo-dcha., abajo, abajo-izda., arriba-izda., centro.
private val DIGITS = mapOf(
    "1111110" to 0, "0110000" to 1, "1101101" to 2, "1111001" to 3, "0110011" to 4, "1011011" to 5,
    "1011111" to 6, "0011111" to 6, "1110000" to 7, "1110010" to 7, "1111111" to 8, "1111011" to 9, "1110011" to 9,
)

/** El dígito y la claridad con que se ha leído, de 0 a 1; null si no es ninguno. */
private fun readDigit(dark: BooleanArray, w: Int, h: Int, edge: Float, top: Int, height: Int, width: Float, slant: Float): Pair<Int, Float>? {
    fun isDark(u: Float, v: Float): Boolean {
        val x = (edge - slant * height * v - (1 - u) * width).roundToInt()
        val y = (top + v * (height - 1)).roundToInt()
        return x in 0 until w && y in 0 until h && dark[y * w + x]
    }
    fun share(points: Int, test: (Float) -> Boolean) = (0 until points).count { test(it / (points - 1f)) } / points.toFloat()
    // Cuánto del largo del segmento está encendido, con algo de holgura a lo ancho.
    fun across(v: Float) = share(7) { t -> (-2..2).any { isDark(0.42f + t * 0.33f, v + it * 0.03f) } }
    fun down(u: Float, v: Float) = share(7) { t -> (-2..2).any { isDark(u + it * 0.05f, v + (t - 0.5f) * 0.22f) } }

    val holes = listOf(0.28f, 0.72f).map { v -> share(5) { isDark(0.5f, v + (it - 0.5f) * 0.12f) } }
    if (holes.any { it > 0.5f }) return null
    val segments = listOf(
        across(0.07f), down(0.88f, 0.28f), down(0.88f, 0.72f), across(0.93f), down(0.12f, 0.72f), down(0.12f, 0.28f), across(0.5f),
    )
    val digit = DIGITS[segments.joinToString("") { if (it > 0.5f) "1" else "0" }] ?: return null
    return digit to segments.map { abs(it - 0.5f) * 2 }.average().toFloat()
}
