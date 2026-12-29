package com.micoche

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

// Tiques inventados.
class ReceiptTest {
    @Test fun tiqueCompleto() = assertEquals(
        Receipt(42900, 1379, 5916, LocalDate.of(2026, 12, 9)),
        parseReceipt(
            listOf(
                "ESTACION DE SERVICIO", "NIF B12345678", "Fecha 09/12/2026 10:42", "Surtidor 4 SIN PLOMO 95",
                "Litros 42,90", "Precio/L 1,379 €", "Base imponible 48,89", "IVA 21,00% 10,27", "TOTAL 59,16 €",
            ),
        ),
    )

    @Test fun todoEnUnaFila() = assertEquals(
        Receipt(30000, 1500, 4500, LocalDate.of(2026, 1, 5)),
        parseReceipt(listOf("05-01-26 09:15", "GASOLEO A 30,00 L x 1,500 45,00", "IVA 7,81", "Tarjeta 45,00")),
    )

    @Test fun conDescuentoUsaElProducto() {
        val receipt = parseReceipt(listOf("Litros 40.00", "€/L 1.500", "Importe 60.00", "Descuento 2.00", "TOTAL 58.00"))
        assertEquals(Receipt(40000, 1500, 6000, null), receipt)
    }

    @Test fun sinPrecioSeFiaDeLasEtiquetas() =
        assertEquals(Receipt(40000, null, 6000, null), parseReceipt(listOf("Litros 40,00", "TOTAL 60,00 EUR", "IVA 10,41")))

    @Test fun nadaQueLeer() = assertTrue(parseReceipt(listOf("Gracias por su visita", "31/02/2026 10:00")).isEmpty)

    @Test fun juntaFilas() = assertEquals(
        listOf("Litros 42,90", "TOTAL 59,16"),
        toRows(listOf(OcrLine("Litros", 10, 100, 130), OcrLine("TOTAL", 10, 150, 180), OcrLine("59,16", 300, 155, 184), OcrLine("42,90", 300, 104, 134))),
    )
}
