package com.micoche

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CarPartTest {
    @Test fun parteDeCadaMantenimiento() {
        mapOf(
            "Aceite y filtro" to CarPart.ENGINE, "Filtro de aire" to CarPart.ENGINE, "Filtro de habitáculo" to CarPart.CABIN,
            "Bujías" to CarPart.ENGINE, "Cadena" to CarPart.ENGINE, "Batería" to CarPart.ENGINE, "Líquido de frenos" to CarPart.BRAKES, "Neumáticos" to CarPart.TYRES,
            "Suspensión" to CarPart.AXLES, "Limpiaparabrisas" to CarPart.WIPERS, "Faros y luces" to CarPart.LIGHTS,
            "Cambio de RUEDA" to CarPart.TYRES, "Pastillas de freno" to CarPart.BRAKES,
        ).forEach { (text, part) -> assertEquals(text, part, CarPart.of(text)) }
        listOf("Revisión general", "Reparación", "Batería de tracción", "Toma de carga", "ITV", "", "Ejemplo").forEach { assertNull(it, CarPart.of(it)) }
        assertEquals(CarEnd.FRONT, CarEnd.of("Neumáticos delanteros"))
        assertEquals(CarEnd.REAR, CarEnd.of("Pastillas de freno TRASERAS"))
        listOf("Neumáticos", "Delanteros y traseros").forEach { assertNull(it, CarEnd.of(it)) }
    }

    @Test fun copiaAntiguaSinColorNiTipo() {
        val old = writeBackup(Garage(listOf(Vehicle(1, "A")))).replace(Regex("\"version\": \\d+"), "\"version\": 1")
            .replace(Regex(""""color": "WHITE",\s*"""), "").replace(Regex(""""type": "HATCHBACK",\s*"""), "")
            .replace(Regex(""",\s*"initialKm": null"""), "").replace(Regex(""""initialKm": null,\s*"""), "")
        assertEquals(false, "color" in old || "HATCHBACK" in old || "initialKm" in old)
        val vehicle = readBackup(old).vehicles.single()
        assertEquals(CarColor.WHITE, vehicle.color)
        assertEquals(VehicleType.HATCHBACK, vehicle.type)
    }
}
