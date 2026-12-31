package com.micoche

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

/** Android puede cerrar la app con un formulario abierto: al volver tiene que ser el mismo. */
class ScreenTest {
    @Test fun seGuardaYSeRecupera() {
        val day = LocalDate.of(2026, 12, 30)
        val refuel = Refuel(3, 1, day, LocalTime.of(9, 5), 1000, 40_000, 1_499, 5_996, fuel = Fuel.G95)
        for (screen in listOf(
            Screen.Tabs, Screen.Data, Screen.EditVehicle(null), Screen.EditVehicle(Vehicle(1, "Coche", make = "Ford", look = "urbano")),
            Screen.EditService(null), Screen.EditService(Service(2, 1, "Bujías", day, 1000, 500, "Nota", listOf("a.jpg"))),
            Screen.EditRefuel(refuel), Screen.EditRefuel(null, RefuelDraft("Repsol", 1_499, Fuel.G95), camera = true),
            Screen.EditRefuel(null, RefuelDraft(fuel = Fuel.ELECTRIC)),
            Screen.EditPlan(null), Screen.EditDeadline(null),
        )) assertEquals(screen, Json.decodeFromString<Screen>(Json.encodeToString<Screen>(screen)))
    }

    @Test fun lasFacturasAntiguasSeAnidan() {
        val day = LocalDate.of(2026, 10, 1)
        val oil = Service(1, 1, "Aceite y filtro", day, 1000, 500, "Taller")
        val tyres = Service(2, 1, "Neumáticos", day, 1000, notes = "En la misma factura que «Aceite y filtro»")
        val lost = tyres.copy(id = 3, date = day.plusDays(1))
        assertEquals(listOf(oil, tyres.copy(parentId = 1, notes = ""), lost), linkInvoices(listOf(oil, tyres, lost)))
    }
}
