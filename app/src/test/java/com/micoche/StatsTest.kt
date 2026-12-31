package com.micoche

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class StatsTest {
    private fun refuel(date: String, km: Int, liters: Int, full: Boolean = true, missed: Boolean = false, fuel: Fuel = Fuel.G95) = Refuel(
        km.toLong(), 1, LocalDate.parse(date), km = km, ml = liters * 1000, milliPrice = 1500, cents = liters * 150,
        full = full, missed = missed, fuel = fuel,
    )

    @Test fun sumaLosParciales() {
        val list = consumptions(
            listOf(refuel("2026-01-01", 1000, 40), refuel("2026-01-10", 1200, 10, full = false), refuel("2026-01-20", 1500, 20)),
        )
        assertEquals(1, list.size)
        assertEquals(6.0, list[0].per100, 1e-9)
        assertEquals(6.0, list.average()!!, 1e-9)
    }

    @Test fun cortaSiFaltaUnRepostaje() {
        val list = consumptions(
            listOf(
                refuel("2026-01-01", 1000, 40), refuel("2026-02-01", 2500, 30, missed = true), refuel("2026-03-01", 3000, 35),
            ),
        )
        assertEquals(listOf(7.0), list.map { it.per100 })
    }

    @Test fun parcialOmitidoTambienCorta() {
        val list = consumptions(
            listOf(
                refuel("2026-01-01", 1000, 40), refuel("2026-02-01", 1500, 10, full = false, missed = true),
                refuel("2026-03-01", 2000, 35), refuel("2026-04-01", 2500, 30),
            ),
        )
        assertEquals(listOf(6.0), list.map { it.per100 })
    }

    @Test fun sinDatos() {
        assertNull(emptyList<Consumption>().average())
        assertNull(averagePrice(emptyList()))
        assertNull(fuelCostPerKm(listOf(refuel("2026-01-01", 1000, 40))))
        assertEquals(emptyList<YearSummary>(), yearSummaries(Garage(), LocalDate.of(2026, 6, 1)))
    }

    @Test fun gastoPorMes() {
        val months = spendByMonth(
            listOf(Expense(LocalDate.of(2025, 12, 31), 100), Expense(LocalDate.of(2026, 2, 1), 50), Expense(LocalDate.of(2026, 2, 9), 25)),
            LocalDate.of(2026, 2, 15), 3,
        )
        assertEquals(listOf(YearMonth.of(2025, 12) to 100, YearMonth.of(2026, 1) to 0, YearMonth.of(2026, 2) to 75), months)
    }

    @Test fun repartoDeKmPorAño() {
        val years = yearSummaries(
            Garage(
                refuels = listOf(refuel("2025-12-22", 1000, 40), refuel("2026-01-11", 1200, 40)),
                services = listOf(Service(1, 1, "Aceite", LocalDate.of(2026, 6, 1), 5000, 9000)),
            ),
            LocalDate.of(2026, 6, 1),
        )
        assertEquals(listOf(100, 3900), years.map { it.km })
        assertEquals(listOf(6000, 15000), years.map { it.cents })
    }

    @Test fun gastoPorClase() {
        val day = LocalDate.of(2026, 2, 1)
        val garage = Garage(
            refuels = listOf(refuel("2026-01-01", 1000, 40)),
            services = listOf(Service(1, 1, "Aceite y filtro", day, 1500, 9000), Service(2, 1, "Seguro", day, 1500, 20000)),
        )
        assertEquals(
            mapOf(SpendKind.FUEL to 6000, SpendKind.SERVICE to 9000, SpendKind.FEES to 20000),
            expenses(garage, day).groupBy { it.kind }.mapValues { (_, list) -> list.sumOf { it.cents } },
        )
    }

    @Test fun hibridoEnchufable() {
        val refuels = listOf(
            refuel("2026-01-01", 1000, 40), refuel("2026-01-05", 1100, 10, fuel = Fuel.ELECTRIC),
            refuel("2026-01-10", 1200, 8, fuel = Fuel.ELECTRIC), refuel("2026-01-20", 2000, 30),
            refuel("2026-01-25", 2100, 9, fuel = Fuel.ELECTRIC, missed = true),
        )
        // Una recarga no parte la cuenta del combustible, ni al revés.
        assertEquals(
            listOf(Energy.FUEL to 3.0, Energy.ELECTRICITY to 8.0), consumptions(refuels).map { it.energy to it.per100 },
        )
        val garage = Garage(listOf(Vehicle(1, "Coche", plugIn = true)), refuels)
        val today = LocalDate.of(2026, 6, 1)
        assertEquals(mapOf(Energy.FUEL to 70_000, Energy.ELECTRICITY to 27_000), yearSummaries(garage, today).single().amounts)
        assertEquals(
            mapOf(SpendKind.FUEL to 10500, SpendKind.ELECTRICITY to 4050),
            expenses(garage, today).groupBy { it.kind }.mapValues { (_, list) -> list.sumOf { it.cents } },
        )
    }

    @Test fun loQueUsaCadaCoche() {
        val petrol = Vehicle(1, "Coche")
        val electric = petrol.copy(fuel = Fuel.ELECTRIC)
        val hybrid = petrol.copy(plugIn = true)
        assertEquals(listOf(Fuel.ELECTRIC), electric.motor.fuels)
        assertEquals(false, Fuel.ELECTRIC in petrol.motor.fuels)
        assertEquals(Fuel.entries - Fuel.GLP, hybrid.motor.fuels)
        assertEquals(Motor.GAS, petrol.copy(fuel = Fuel.GLP).motor)
        assertEquals(Energy.entries.toList(), hybrid.energies)
        assertEquals(false, "Bujías" in serviceTypes(electric) || "Cadena" in serviceTypes(electric))
        assertEquals(true, "Cadena" in serviceTypes(electric.copy(type = VehicleType.MOTORCYCLE)))
        assertEquals(true, serviceTypes(hybrid).containsAll(listOf("Bujías", "Batería de tracción")))
        assertEquals(false, "Batería de tracción" in serviceTypes(petrol))
    }

    @Test fun marcasDelEje() {
        assertEquals(listOf(5.0, 6.0, 7.0, 8.0), niceTicks(5.47, 7.61))
        assertEquals(listOf(0.0, 50.0, 100.0, 150.0), niceTicks(0.0, 140.0))
        assertEquals(2, niceTicks(5.0, 5.0).size)
    }
}
