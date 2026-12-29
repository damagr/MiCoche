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
