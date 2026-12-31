package com.micoche

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.UUID

// Datos inventados con el formato real de Fuelio.
private const val FUELIO = """"## Vehicle"
"Name","Description","DistUnit","FuelUnit","Plate","Make","Model","Year","Tank1Capacity","guid"
"Coche","","0","0","0000AAA","Marca","Modelo","2020","45.0","car-1"
"## Log"
"Data","Odo (km)","Fuel (litres)","Full","Price (optional)","City (optional)","Notes (optional)","Missed","VolumePrice","UniqueId","guid"
"2026-02-10 10:42","1500.0","42.9","1","59.16",,"Con ""oferta"", y
dos líneas","0","1.379","2","r-2"
"2026-01-05","1000.0","13.432","0","","Mi pueblo","","1","1.489","1","r-1"
"## Category"
"IdCategory","Name"
"1","Privado"
"""

class ImportTest {
    @Test fun leeFuelio() {
        val (vehicle, refuels) = parseFuelio(FUELIO)
        assertEquals(Vehicle(name = "Coche", make = "Marca", model = "Modelo", year = 2020, plate = "0000AAA", tankMl = 45000, guid = "car-1"), vehicle)
        assertEquals(2, refuels.size)
        val (second, first) = refuels
        assertEquals(LocalTime.of(10, 42), second.time)
        assertEquals(listOf(1500, 42900, 1379, 5916), listOf(second.km, second.ml, second.milliPrice, second.cents))
        assertEquals("Con \"oferta\", y\ndos líneas", second.notes)
        assertTrue(second.full)
        assertNull(first.time)
        assertFalse(first.full)
        assertTrue(first.missed)
        assertEquals("Mi pueblo", first.station)
        assertEquals(2000, first.cents) // sin importe: litros × precio
        assertEquals("r-1", first.guid)
    }

    @Test fun rechazaOtrosArchivos() {
        assertThrows(ImportException::class.java) { parseFuelio("hola,mundo\n1,2") }
        assertThrows(ImportException::class.java) { parseFuelio("") }
        assertThrows(ImportException::class.java) { parseFuelio(FUELIO.replace("Odo (km)", "Odo (mi)")) }
        assertThrows(ImportException::class.java) { parseFuelio(FUELIO.replace("2026-01-05", "05/01/2026")) }
    }

    private val garage = Garage(
        listOf(Vehicle(3, "Coche", year = 2020, guid = "g")),
        listOf(Refuel(1, 3, LocalDate.of(2026, 1, 2), LocalTime.of(9, 0), 10, 20, 30, 40, fuel = Fuel.DIESEL)),
        listOf(Service(1, 3, "Aceite", LocalDate.of(2026, 1, 3), 11, 5000)),
        listOf(ServicePlan(1, 3, "Aceite", 15000, 12)),
        listOf(Deadline(1, 3, DeadlineType.ITV, LocalDate.of(2027, 1, 1))),
        listOf(Parking(3, 39.1, -0.2, LocalDateTime.of(2026, 1, 1, 10, 0), "Planta 2")),
    )

    @Test fun copiaAnteriorALosElectricos() {
        val old = writeBackup(garage).replace("\"version\": 8", "\"version\": 7")
            .replace(Regex(""""plugIn": false,\s*"""), "").replace(Regex(""""batteryWh": null,\s*"""), "")
        assertEquals(false, "plugIn" in old || "batteryWh" in old)
        assertEquals(garage, readBackup(old))
    }

    @Test fun copiaDeIdaYVuelta() = assertEquals(garage, readBackup(writeBackup(garage)))

    @Test fun rechazaCopiasDañadas() {
        val text = writeBackup(garage)
        listOf(
            "", "{}", text.dropLast(20), text.replace("\"version\": 8", "\"version\": 99"),
            text.replace("2026-01-02", "2026-13-02"), text.replace("\"vehicleId\": 3", "\"vehicleId\": 4"),
        ).forEach { assertThrows(it.take(40), ImportException::class.java) { readBackup(it) } }
    }

    @Test fun copiaConImagenes() {
        val from = Files.createTempDirectory("fotos").toFile()
        val to = Files.createTempDirectory("fotos").toFile()
        val photo = "${UUID.randomUUID()}.jpg"
        val lost = "${UUID.randomUUID()}.jpg"
        File(from, photo).writeText("imagen")
        fun with(vararg names: String) = Garage(
            listOf(Vehicle(1, "A")), services = listOf(Service(1, 1, "Aceite", LocalDate.of(2026, 1, 2), 10, photos = names.toList())),
        )
        val zip = ByteArrayOutputStream().also { writeArchive(it, with(photo, lost), from) }.toByteArray()

        assertEquals(with(photo), readArchive(zip.inputStream(), to))
        assertEquals("imagen", File(to, photo).readText())
        assertEquals(garage, readArchive(writeBackup(garage).byteInputStream(), to)) // copia antigua
        assertThrows(ImportException::class.java) { readArchive(zip.copyOf(zip.size / 3).inputStream(), to) }
        assertThrows(ImportException::class.java) { readBackup(writeBackup(with("../micoche.db"))) }

        // Se borran las que no usa nadie, salvo las recientes.
        val now = System.currentTimeMillis()
        deleteUnusedPhotos(to, with(), now)
        assertEquals(1, to.listFiles()!!.size)
        deleteUnusedPhotos(to, with(photo), now + 100_000_000)
        assertEquals(1, to.listFiles()!!.size)
        deleteUnusedPhotos(to, with(), now + 100_000_000)
        assertEquals(0, to.listFiles()!!.size)
        from.deleteRecursively()
        to.deleteRecursively()
    }
}
