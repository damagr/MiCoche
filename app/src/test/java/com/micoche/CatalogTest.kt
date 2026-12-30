package com.micoche

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Con el catálogo que se publica en la carpeta modelos. */
class CatalogTest {
    private val folder = File("../modelos")
    private val catalog = parseCatalog(File(folder, "catalogo.json").readText())

    private fun model(make: String, model: String, year: Int? = null, type: VehicleType = VehicleType.HATCHBACK) =
        catalog.match(Vehicle(1, "Coche", make = make, model = model, year = year, type = type))?.id

    @Test fun eligeLaGeneracion() {
        assertEquals("clio-ii", model("Renault", "Clio", 2009))
        assertEquals("clio-ii", model("RENAULT", "Clio Campus 1.2", 2009))
        assertNull(model("Renault", "Clio", 2020))
        assertEquals("megane-ii", model("Renault", "Mégane", 2005))
        assertEquals("octavia-i", model("Škoda", "Octavia", 2001))
        assertEquals("octavia-iv", model("Skoda", "Octavia"))
        assertEquals("serie3-e46", model("BMW", "320d", 2003))
        assertEquals("serie3-e90", model("BMW", "Serie 3", 2005))
        assertEquals("a4-b5", model("Audi", "A4", 2000, VehicleType.SEDAN))
        assertEquals("a4-b5-avant", model("Audi", "A4", 2000, VehicleType.ESTATE))
        assertEquals("civic-x", model("Honda", "Civic", 2018))
        assertEquals("jazz-i", model("Honda", "Jazz", 2006))
        for (year in listOf(null, 2004)) assertEquals("mondeo-iii", model("Ford", "mondeo", year))
        for (name in listOf("CR-V", "CRV", "CR V")) assertEquals(name, "cr-v-iv", model("Honda", name, 2015))
        for (name in listOf("A3", "a3 Sportback", "A3 1.5 TFSI", "S3", "RS3")) assertEquals(name, "a3", model("Audi", name, 2018))
    }

    @Test fun losDemasUsanElGenerico() {
        for ((make, name) in listOf("Audi" to "Q3", "Mazda" to "3", "Fiat" to "500X", "Mini" to "Countryman", "" to ""))
            assertNull("$make $name", model(make, name, 2010))
        assertNull(model("Audi", "A3", 2018, VehicleType.MOTORCYCLE))
    }

    @Test fun seElige() {
        val clio = Vehicle(1, "Coche", make = "Renault", model = "Clio", year = 2009)
        assertEquals(listOf("clio-ii", "duster-i", "megane-ii"), (catalog.gallery(clio).map { it.id } + "duster-i").distinct().sorted())
        assertEquals("clio-ii", catalog.gallery(clio).first().id)
        assertEquals("megane-ii", catalog.shownFor(clio.copy(look = "megane-ii"))?.id)
        assertNull(catalog.shownFor(clio.copy(look = "urbano")))
        assertEquals("urbano", clio.copy(look = "urbano").generic())
        assertEquals("clio-ii", catalog.shownFor(clio.copy(look = "ya-no-existe"))?.id)
        // Sin marca, los de su tipo.
        val suv = catalog.gallery(Vehicle(1, "Coche", type = VehicleType.SUV))
        assertEquals(setOf("duster-i", "duster-ii", "tucson-iii", "cr-v-iv"), suv.map { it.id }.toSet())
        assertTrue(catalog.gallery(Vehicle(1, "Moto", type = VehicleType.MOTORCYCLE)).isEmpty())
    }

    @Test fun losArchivosSonLosDelCatalogo() {
        val files = folder.listFiles { file -> file.extension == "glb" }!!.map { it.nameWithoutExtension }.toSet()
        assertEquals(files, catalog.map { it.id }.toSet())
        for (model in catalog) assertEquals(model.id, model.sha256, sha256(File(folder, "${model.id}.glb").readBytes()))
        for (model in catalog) assertTrue(model.id, File(folder, "miniaturas/${model.id}.webp").exists())
        assertTrue(catalog.all { it.body in VehicleType.entries.map(VehicleType::name) })
        assertTrue(catalog.all { it.type == null || it.type in VehicleType.entries.map(VehicleType::name) })
    }
}
