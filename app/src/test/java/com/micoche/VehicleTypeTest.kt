package com.micoche

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class VehicleTypeTest {
    private fun model(make: String, model: String, type: VehicleType = VehicleType.SUV) =
        modelFile(Vehicle(1, "Coche", make = make, model = model, type = type))

    @Test fun eligeElModelo() {
        for (name in listOf("A3", "a3 Sportback", "A3 1.5 TFSI", "S3", "RS3")) assertEquals(name, "a3", model("Audi", name))
        for ((make, name) in listOf("Audi" to "A4", "Audi" to "Q3", "Renault" to "Clio", "Mazda" to "3", "" to ""))
            assertEquals("$make $name", "suv", model(make, name))
        assertEquals("moto", model("Audi", "A3", VehicleType.MOTORCYCLE))
    }

    @Test fun estanTodosLosModelos() {
        val page = File("src/main/assets/taller/index.html").readText()
        for (file in VehicleType.entries.map { it.file } + "a3") {
            assertTrue(file, File("src/main/assets/taller/coches/$file.glb").exists())
            assertTrue(file, " $file:" in page)
        }
    }
}
