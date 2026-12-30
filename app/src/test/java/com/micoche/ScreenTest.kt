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
            Screen.EditPlan(null), Screen.EditDeadline(null),
        )) assertEquals(screen, Json.decodeFromString<Screen>(Json.encodeToString<Screen>(screen)))
    }
}
