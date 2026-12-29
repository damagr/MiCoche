package com.micoche

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CarPartTest {
    @Test fun parteDeCadaMantenimiento() {
        mapOf(
            "Aceite y filtro" to CarPart.ENGINE, "Filtro de aire" to CarPart.ENGINE, "Filtro de habitáculo" to CarPart.CABIN,
            "Bujías" to CarPart.ENGINE, "Líquido de frenos" to CarPart.BRAKES, "Neumáticos" to CarPart.TYRES,
            "Suspensión" to CarPart.AXLES, "Limpiaparabrisas" to CarPart.WIPERS, "Faros y luces" to CarPart.LIGHTS,
            "Cambio de RUEDA" to CarPart.TYRES, "Pastillas de freno" to CarPart.BRAKES,
        ).forEach { (text, part) -> assertEquals(text, part, CarPart.of(text)) }
        listOf("Revisión general", "Reparación", "ITV", "", "Ejemplo").forEach { assertNull(it, CarPart.of(it)) }
    }

    @Test fun copiaAntiguaSinColor() {
        val old = writeBackup(Garage(listOf(Vehicle(1, "A")))).replace("\"version\": 2", "\"version\": 1")
            .replace(Regex(""""color": "WHITE",\s*"""), "")
        assertEquals(false, "color" in old)
        assertEquals(CarColor.WHITE, readBackup(old).vehicles.single().color)
    }
}
