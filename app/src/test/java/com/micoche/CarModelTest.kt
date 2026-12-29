package com.micoche

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CarModelTest {
    private fun model(make: String, model: String) = CarModel.of(Vehicle(1, "Coche", make = make, model = model))

    @Test fun eligeElCoche() {
        for (name in listOf("A3", "a3 Sportback", "A3 1.5 TFSI", "S3", "RS3")) assertEquals(name, CarModel.A3, model("Audi", name))
        for ((make, name) in listOf("Audi" to "A4", "Audi" to "Q3", "Renault" to "Clio", "Mazda" to "3", "" to ""))
            assertEquals("$make $name", CarModel.GENERIC, model(make, name))
    }

    @Test fun estanTodosLosArchivos() =
        CarModel.entries.forEach { assertTrue(it.file, File("src/main/assets/taller/coches/${it.file}.glb").exists()) }
}
