package com.micoche

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class UpcomingTest {
    private val today = LocalDate.of(2026, 6, 15)
    private val plan = ServicePlan(1, 1, "Aceite", 15000, 12)
    private fun oil(date: String, km: Int) = Service(0, 1, "Aceite", LocalDate.parse(date), km)

    @Test fun loQueLlegueAntes() {
        fun at(date: String, km: Int, now: Int) = nextService(plan, listOf(oil(date, km)), now, today).urgency
        assertEquals(Urgency.OK, at("2026-01-01", 50000, 60000))
        assertEquals(Urgency.SOON, at("2026-01-01", 50000, 64000))
        assertEquals(Urgency.OVERDUE, at("2026-01-01", 50000, 65000))
        assertEquals(Urgency.SOON, at("2025-07-01", 50000, 51000))
        assertEquals(Urgency.OVERDUE, at("2025-06-01", 50000, 51000))
    }

    @Test fun usaElUltimoDelMismoTipo() {
        val services = listOf(oil("2026-02-01", 60000), oil("2025-01-01", 45000), Service(0, 1, "Batería", today, 70000))
        val next = nextService(plan, services, 61000, today)
        assertEquals(75000, next.km)
        assertEquals(LocalDate.of(2027, 2, 1), next.date)
        assertNull(nextService(plan, emptyList(), 61000, today).km)
    }

    @Test fun cuentaDesdeLaUltimaVezIndicada() {
        val since = plan.copy(lastDate = LocalDate.of(2025, 12, 15), lastKm = 50000)
        val next = nextService(since, emptyList(), 58000, today)
        assertEquals(65000, next.km)
        assertEquals(LocalDate.of(2026, 12, 15), next.date)
        assertEquals(Urgency.OK, next.urgency)
        // Manda el más reciente, esté en el historial o en el intervalo.
        assertEquals(75000, nextService(since, listOf(oil("2026-05-01", 60000)), 61000, today).km)
        assertEquals(65000, nextService(since, listOf(oil("2024-05-01", 30000)), 58000, today).km)
        // Con un solo dato se cuenta solo con ese; sin ninguno no se avisa.
        val onlyDate = nextService(since.copy(lastKm = null), emptyList(), 58000, today)
        assertNull(onlyDate.km)
        assertEquals(LocalDate.of(2026, 12, 15), onlyDate.date)
        assertEquals(false, nextService(plan, emptyList(), 58000, today).isKnown)
    }

    @Test fun kilometrosIniciales() {
        val garage = Garage(listOf(Vehicle(1, "A", initialKm = 50000)))
        assertEquals(50000, garage.km)
        assertEquals(60000, garage.copy(services = listOf(oil("2026-05-01", 60000))).km)
    }

    @Test fun neumaticosPorEjes() {
        fun plan(id: Long, type: String) = ServicePlan(id, 1, type, 40000)
        fun done(type: String, date: String, km: Int) = Service(0, 1, type, LocalDate.parse(date), km)
        val history = listOf(done("Neumáticos", "2025-01-01", 40000), done("Neumáticos delanteros", "2026-01-01", 60000))
        fun km(type: String) = nextService(plan(1, type), history, 61000, today).km
        assertEquals(100000, km("Neumáticos delanteros"))
        assertEquals(80000, km("Neumáticos traseros")) // cuentan desde que se cambiaron los cuatro
        assertEquals(80000, km("Neumáticos")) // cambiar solo dos no vale por los cuatro
        assertNull(km("Pastillas de freno traseras"))

        val plans = listOf(plan(1, "Neumáticos delanteros"))
        assertNull(duplicated(plan(0, "Neumáticos traseros"), plans))
        assertNull(duplicated(plan(1, "Neumáticos delanteros"), plans))
        assertEquals(plans[0], duplicated(plan(0, "neumáticos delanteros"), plans))
    }

    @Test fun pagosFraccionados() {
        val due = LocalDate.of(2026, 7, 1)
        val payments = splitPayments(10001, 2, due)
        assertEquals(listOf(Payment(LocalDate.of(2025, 7, 1), 5001), Payment(LocalDate.of(2026, 1, 1), 5000)), payments)
        assertEquals(12, splitPayments(12000, 12, due).map { it.date }.distinct().size)
        val insurance = Deadline(1, 1, DeadlineType.INSURANCE, due, cents = 10001, payments = payments)
        val garage = Garage(listOf(Vehicle(1, "A")), services = listOf(oil("2025-01-01", 1000)), deadlines = listOf(insurance))

        // Solo se avisa de los pagos cercanos, y solo cuentan como gasto los que ya han llegado.
        val day = LocalDate.of(2025, 12, 29)
        assertEquals(listOf("payment:1:2026-01-01"), reminders(garage, day).map { it.key })
        assertTrue(reminders(garage, day.minusDays(1)).isEmpty())
        assertEquals(5001, expenses(garage, day).sumOf { it.cents })
        assertEquals(10001, expenses(garage, today).sumOf { it.cents })

        // Al renovar, el gasto es el mismo pero en el historial, y el año siguiente repite los pagos.
        val done = renewalServices(insurance, garage, today)
        assertEquals(payments.map { it.date to it.cents }, done.map { it.date to it.cents })
        assertEquals("Pago 1 de 2", done[0].notes)
        assertEquals(
            listOf(LocalDate.of(2026, 7, 1), LocalDate.of(2027, 1, 1)),
            renewedPayments(insurance, LocalDate.of(2027, 7, 1), today).map { it.date },
        )
    }

    private fun itv(date: LocalDate, type: DeadlineType = DeadlineType.ITV) = Deadline(1, 1, type, date)

    @Test fun renovarItv() {
        // Hecha en el último mes: conserva el día. 2018 -> 2026 son 8 años: otros dos.
        assertEquals(LocalDate.of(2028, 7, 1), renewedDate(itv(LocalDate.of(2026, 7, 1)), 2018, today))
        assertEquals(LocalDate.of(2027, 7, 1), renewedDate(itv(LocalDate.of(2026, 7, 1)), 2016, today))
        // Con retraso o con mucha antelación cuenta desde hoy.
        assertEquals(LocalDate.of(2028, 6, 15), renewedDate(itv(LocalDate.of(2026, 5, 1)), 2018, today))
        assertEquals(LocalDate.of(2027, 7, 1), renewedDate(itv(LocalDate.of(2026, 7, 1), DeadlineType.INSURANCE), 2018, today))
    }

    @Test fun avisosPorFases() {
        fun keys(date: LocalDate) = reminders(Garage(listOf(Vehicle(1, "A")), deadlines = listOf(itv(date))), today).map { it.key.substringAfterLast(':') }
        assertTrue(keys(today.plusDays(31)).isEmpty())
        assertEquals(listOf("pronto"), keys(today.plusDays(30)))
        assertEquals(listOf("7"), keys(today.plusDays(7)))
        assertEquals(listOf("1"), keys(today))
        assertEquals(listOf("vencido"), keys(today.minusDays(1)))
        assertEquals("mañana", daysText(today.plusDays(1), today))
        assertEquals("venció hace 3 días", daysText(today.minusDays(3), today))
    }
}
