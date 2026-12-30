package com.micoche

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Facturas inventadas. */
class InvoiceParserTest {
    private val today = LocalDate.of(2026, 12, 29)

    @Test fun facturaConDosTrabajos() {
        val invoice = parseInvoice(
            """
            Neumáticos Ejemplo, S.L.
            CALLE MAYOR Nº 17-3-5
            FECHA: 05/11/2026 Nº. FACTURA:: 000123
            DATOS VEHICULO: MARCA MODELO XXX00000000000000 0000AAA 71200 Kms.
            1P REVISION 20 PUNTOS GRATIS 0,30 60,00 100,00
            1 MANTENIMIENTO 1,00 60,00 60,00
            2N SUSTITUIR NEUMATICOS DELANTEROS 1,00 60,00 60,00
            F1 FILTRO ACEITE 1 20,00 20,00
            A1 ACEITE SINTETICO 0W20 4 20,00 80,00
            N1 MARCA 225/45 R17 91Y 2 90,00 180,00
            LAV LAVADO EXTERIOR SIN CARGO 1 6,00 100,00
            Total descuento % I.V.A. Base Imponible Importe I.V.A. TOTAL FACTURA
            21,00 400,00 84,00 120,00 280,00 484,00
            Forma de pago: Contado Fecha pago: 06/11/2026 Cuenta: ES00 0000
            Reparación garantizada. Amortiguadores y baterías aparte.
            """.trimIndent().lines(),
            today,
        )
        assertEquals(
            Invoice(48400, true, LocalDate.of(2026, 11, 5), 71200, listOf("Aceite y filtro", "Neumáticos delanteros"), "Neumáticos Ejemplo, S.L."),
            invoice,
        )
    }

    @Test fun otroFormato() {
        val invoice = parseInvoice(
            listOf(
                "TALLERES PRUEBA", "Matriculación: 01/02/2018", "Fecha factura 3-9-25", "Kilómetros: 120.500", "Próxima revisión: 135.500 km",
                "Pastillas freno del. 1.045,10 €", "Pastillas traseras 40,00", "Líquido de frenos 12,00", "Subtotal 1.097,10", "TOTAL 1.327,49 €",
            ),
            today,
        )
        assertEquals(132749, invoice.cents)
        assertFalse(invoice.isSure)
        assertEquals(LocalDate.of(2025, 9, 3), invoice.date)
        assertEquals(120500, invoice.km)
        assertEquals(listOf("Líquido de frenos", "Pastillas de freno delanteras", "Pastillas de freno traseras"), invoice.types)
    }

    /** Foto un poco torcida: cada importe queda media línea más arriba que su descripción. */
    @Test fun fotoTorcida() {
        fun row(y: Int, text: String, vararg amounts: String) = listOf(OcrLine(text, 560, y - 24, y + 24, 1190, -0.8f)) +
            amounts.mapIndexed { i, it -> OcrLine(it, 2480 + 580 * i, y - 38 - 3 * i, y + 1 - 3 * i, 2583 + 580 * i) }
        val rows = toRows(
            row(1417, "REVISION 20 PUNTOS GRATIS", "60,00") + row(1474, "MANTENIMIENTO", "60,00", "50,00") +
                row(1526, "SUSTITUIR NEUMATICOS DELANTEROS", "60,00", "50,00") + row(1588, "PRE ITV", "60,00") +
                row(1643, "FILTRO ACEITE", "20,00", "20,00") + row(1705, "MARCA OW20", "20,00", "80,00") + row(1764, "JUNTA", "3,00", "3,00"),
        )
        assertEquals("FILTRO ACEITE 20,00 20,00", rows[4])
        assertEquals(listOf("Aceite y filtro", "Neumáticos delanteros"), parseInvoice(rows, today).types)
    }

    @Test fun variosTrabajosYLoDesconocido() {
        val invoice = parseInvoice(
            listOf(
                "D100 DISCOS DELANTEROS 2 45,00 90,00", "EMBRAGUE COMPLETO 1 300,00", "ALINEAR DIRECCION 40,00", "ACEITE CAJA 75W90 2 15,00 30,00",
                "FILTRO AIRE ACONDICIONADO 12,00", "CORREA ALTERNADOR 25,00", "(*) 016488 JUNTA TÓRICA 1 3,03 3,03", "A-22 Soporte motor 1 50,00",
                "MANO DE OBRA 3 60,00 180,00", "NFU CATEGORIA-N2 2 1,80 3,60", "Base imponible 700,00", "TOTAL 847,00", "LAVADO SIN CARGO 6,00",
            ),
            today,
        )
        assertEquals(
            listOf(
                "Filtro de habitáculo", "Discos de freno delanteros", "Correa auxiliar", "Embrague", "Aceite de la caja de cambios",
                "Alineación y equilibrado",
            ),
            invoice.types,
        )
        assertEquals(listOf("Junta tórica", "Soporte motor"), invoice.unknown)
    }

    @Test fun sinDatos() {
        val invoice = parseInvoice(listOf("Hola", "Neumáticos S.L.", "12/12/2027"), today)
        assertTrue(invoice.isEmpty)
        assertNull(invoice.date)
        assertEquals(listOf("Revisión general"), parseInvoice(listOf("Mantenimiento anual 90,00"), today).types)
    }
}
