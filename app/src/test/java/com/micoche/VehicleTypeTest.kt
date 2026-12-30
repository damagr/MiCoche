package com.micoche

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class VehicleTypeTest {
    @Test fun estanTodosLosModelos() {
        val page = File("src/main/assets/taller/index.html").readText()
        for (file in VehicleType.entries.map { it.file }) {
            assertTrue(file, File("src/main/assets/taller/coches/$file.glb").exists())
            assertTrue(file, " $file:" in page)
            assertTrue(file, File("src/main/assets/taller/miniaturas/$file.webp").exists())
        }
    }
}
