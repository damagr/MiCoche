package com.micoche

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class RefuelMathTest {
    @Test fun numeros() {
        assertEquals(43020, parseScaled("43,02", 3))
        assertEquals(1379, parseScaled(" 1.379 ", 3))
        assertNull(parseScaled("", 3))
        assertNull(parseScaled("-1", 3))
        assertNull(parseScaled("99999999999", 3))
        assertEquals("43,02", scaledText(43020, 3))
        assertEquals("50", scaledText(5000, 2))
        assertEquals("1.234,50 €", euros(123450))
    }

    @Test fun calculaElTercero() {
        val total = Amounts().type(Amount.LITERS, "40").type(Amount.PRICE, "1,5")
        assertEquals("60", total[Amount.TOTAL])
        // Corregir un dato recalcula el que no se ha escrito.
        assertEquals("66", total.type(Amount.LITERS, "44")[Amount.TOTAL])
        assertEquals("40", Amounts().type(Amount.PRICE, "1,5").type(Amount.TOTAL, "60")[Amount.LITERS])
        assertEquals("1,5", Amounts().type(Amount.LITERS, "40").type(Amount.TOTAL, "60")[Amount.PRICE])
    }

    @Test fun respetaElImporteConDescuento() {
        val discount = Amounts().type(Amount.LITERS, "40").type(Amount.PRICE, "1,5").type(Amount.TOTAL, "58")
        assertEquals("40", discount[Amount.LITERS])
        assertEquals("1,5", discount[Amount.PRICE])
        assertEquals(6000, discount.mismatch)
    }

    @Test fun vaciarUnCampoNoLoRellena() {
        val amounts = Amounts().type(Amount.LITERS, "40").type(Amount.PRICE, "1,5").type(Amount.TOTAL, "")
        assertEquals("", amounts[Amount.TOTAL])
    }

    @Test fun recargaGratis() {
        val free = Amounts().type(Amount.LITERS, "20").type(Amount.PRICE, "0")
        assertEquals("0", free[Amount.TOTAL])
        assertEquals(0, free.value(Amount.TOTAL))
        // Sin precio no se puede saber la cantidad.
        assertEquals("", Amounts().type(Amount.PRICE, "0").type(Amount.TOTAL, "5")[Amount.LITERS])
    }

    @Test fun avisaDeKmIncoherentes() {
        fun refuel(id: Long, day: Int, km: Int) = Refuel(
            id, 1, LocalDate.of(2026, 1, day), km = km, ml = 1, milliPrice = 1, cents = 1, fuel = Fuel.G95,
        )
        val refuels = listOf(refuel(1, 1, 1000), refuel(2, 20, 2000))
        assertNull(kmWarning(refuels, 0, LocalDate.of(2026, 1, 10), 1500))
        assertNotNull(kmWarning(refuels, 0, LocalDate.of(2026, 1, 10), 900))
        assertNotNull(kmWarning(refuels, 0, LocalDate.of(2026, 1, 10), 2500))
        assertNull(kmWarning(refuels, 2, LocalDate.of(2026, 1, 20), 1100))
    }
}
