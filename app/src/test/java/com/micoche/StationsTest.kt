package com.micoche

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class StationsTest {
    private fun row(id: String, sale: String, latitude: String = "39,5") =
        """{"IDEESS":"$id","Rótulo":"STELS ","Dirección":"CALLE 1","Municipio":"Ademuz","Horario":"L-D: 24H","Latitud":"$latitude",
        "Longitud (WGS84)":"-1,285361","Tipo Venta":"$sale","Precio Gasoleo A":"1,619","Precio Gasolina 95 E5":"1,489","Precio Gasolina 98 E5":"","Otro":"x"}"""

    @Test fun leeLaRespuesta() {
        val list = parseStations("""{"Fecha":"29/12/2026 15:07:33","ListaEESSPrecio":[${row("1", "P")},${row("2", "R")},${row("3", "P", "")}],"Nota":""}""")
        assertEquals("29/12/2026 15:07:33", list.date)
        assertEquals(
            listOf(Station("1", "STELS", "CALLE 1", "Ademuz", "L-D: 24H", 39.5, -1.285361, mapOf(Fuel.G95 to 1489, Fuel.DIESEL to 1619))),
            list.stations,
        )
        assertThrows(IOException::class.java) { parseStations("<html>503</html>") }
    }

    @Test fun distancias() {
        assertEquals(0.0, distanceKm(39.0, -0.3, 39.0, -0.3), 1e-9)
        assertEquals(302.0, distanceKm(40.4168, -3.7038, 39.4699, -0.3763), 3.0) // Madrid - Valencia
    }

    @Test fun provincias() {
        assertEquals(52, PROVINCES.size)
        assertEquals(listOf("Madrid", "Valencia", "Zaragoza"), listOf(28, 46, 50).map { PROVINCES[it - 1] })
    }

    @Test fun provinciasCercanas() {
        assertEquals(46, likelyProvinces(39.4699, -0.3763).first())
        assertEquals(35, likelyProvinces(28.96, -13.55).first()) // Lanzarote
        assertTrue(2 in likelyProvinces(38.74, -0.99)) // Caudete: es de Albacete y queda más cerca de Alicante
    }
}
