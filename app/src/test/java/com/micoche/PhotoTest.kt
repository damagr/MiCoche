package com.micoche

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

class PhotoTest {
    private val labels = listOf(OcrLine("Importe", 10, 30, 60), OcrLine("Litros", 10, 130, 160), OcrLine("Precio / Litros", 10, 230, 260))

    private fun number(digits: String, top: Int) = SegmentNumber(digits, 200, top, 400, top + 80)

    @Test fun surtidorCompleto() = assertEquals(
        Receipt(47500, 1299, 6170, null),
        parsePump(listOf(number("6170", 5), number("4750", 105), number("1299", 205)), labels),
    )

    @Test fun recuperaElDigitoQueFalta() = assertEquals(
        Receipt(47500, 1299, 6170, null),
        parsePump(listOf(number("617", 5), number("4750", 105), number("299", 205)), labels),
    )

    @Test fun sinPrecioNoSeInventaNada() {
        val receipt = parsePump(listOf(number("6170", 5), number("4750", 105)), labels)
        assertEquals(Receipt(47500, null, 6170, null), receipt)
        assertFalse(receipt.isSure)
    }

    @Test fun siNoCuadraNoEsSeguro() =
        assertFalse(parsePump(listOf(number("6170", 5), number("4250", 105), number("1299", 205)), labels).isSure)

    @Test fun distingueSurtidorYCuadro() {
        assertTrue(isPump(labels))
        assertFalse(isPump(listOf(OcrLine("73266 km 786,7", 0, 0, 10), OcrLine("km/h", 0, 20, 30))))
    }

    @Test fun kmConfirmadosPorElParcial() =
        assertEquals(KmReading(73266, ""), parseDashboard(listOf("860km", "6,0", "73266 km 786,7"), 72479))

    @Test fun kmCorregidosPorElParcial() {
        for (row in listOf("71266 km 786,7", "71266 km 7867")) {
            val reading = parseDashboard(listOf("860km", row, "220 249"), 72479)!!
            assertEquals(73266, reading.km)
            assertTrue(reading.note.isNotEmpty())
        }
    }

    @Test fun kmSinParcial() {
        assertEquals(73266, parseDashboard(listOf("73.266 km", "860 km"), 72479)!!.km)
        assertNull(parseDashboard(listOf("71266 km", "860 km"), 72479))
    }

    @Test fun leeSegmentos() {
        for (light in listOf(false, true)) for (size in listOf(50, 90)) {
            val image = screen("4750", size, light)
            assertEquals("$size $light", listOf("4750"), readSegments(image).map { it.digits })
        }
        for (digits in listOf("1299", "61706", "3845")) assertEquals(listOf(digits), readSegments(screen(digits, 80, false)).map { it.digits })
    }

    @Test fun imagenVacia() = assertTrue(readSegments(Gray(300, 200, IntArray(300 * 200) { 180 })).isEmpty())

    /** Dibuja una pantalla de segmentos con los dígitos inclinados y separados por huecos finos. */
    private fun screen(digits: String, size: Int, light: Boolean): Gray {
        val on = mapOf(
            '0' to "abcdef", '1' to "bc", '2' to "abdeg", '3' to "abcdg", '4' to "bcfg", '5' to "acdfg",
            '6' to "acdefg", '7' to "abc", '8' to "abcdefg", '9' to "abcdfg",
        )
        val w = size * (digits.length + 2)
        val h = size * 3
        val pixels = IntArray(w * h) { if (light) 40 else 170 }
        val width = size * 0.55f
        val thick = size * 0.13f
        digits.forEachIndexed { index, digit ->
            fun box(x0: Float, y0: Float, x1: Float, y1: Float) {
                for (y in (y0 + 1).roundToInt() until (y1 - 1).roundToInt()) for (x in (x0 + 1).roundToInt() until (x1 - 1).roundToInt()) {
                    val slanted = size + (index * size * 0.8f + x + (size - y) * 0.08f).roundToInt()
                    pixels[(size + y) * w + slanted] = if (light) 220 else 90
                }
            }
            val half = size / 2f
            for (segment in on.getValue(digit)) when (segment) {
                'a' -> box(0f, 0f, width, thick)
                'b' -> box(width - thick, 0f, width, half)
                'c' -> box(width - thick, half, width, size.toFloat())
                'd' -> box(0f, size - thick, width, size.toFloat())
                'e' -> box(0f, half, thick, size.toFloat())
                'f' -> box(0f, 0f, thick, half)
                'g' -> box(thick, half - thick / 2, width - thick, half + thick / 2)
            }
        }
        return Gray(w, h, pixels)
    }
}
