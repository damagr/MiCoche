package com.micoche

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Partes que el taller sabe señalar en el coche. Los nombres los usa también assets/taller/index.html. */
enum class CarPart(words: String) {
    CABIN("habit[aá]culo|polen|salpicadero|aire acondicionado|climatizador"),
    WIPERS("limpiaparabrisas|escobilla"),
    LIGHTS("faro|luz|luces|bombilla"),
    BRAKES("freno|pastilla|disco"),
    TYRES("neum[aá]tico|rueda|pinchazo|equilibrado"),
    AXLES("suspensi[oó]n|amortiguador|eje\\b|ejes\\b|alineaci[oó]n|alineado|direcci[oó]n"),
    ENGINE("motor|aceite|filtro|buj[ií]a|bater[ií]a|correa|cadena|embrague|refrigerante|anticongelante|inyector|turbo"),
    ;

    private val pattern = Regex("\\b(?:$words)", RegexOption.IGNORE_CASE)

    companion object {
        /** La primera que se mencione en [text], o null si no se sabe cuál es. */
        fun of(text: String) = entries.firstOrNull { it.pattern.containsMatchIn(text) }
    }
}

enum class Urgency { OK, SOON, OVERDUE }

private const val SOON_KM = 1000
private const val SOON_DAYS = 30L

/** Próxima vez que toca un mantenimiento. Sin [last] no se puede saber. */
data class NextService(val plan: ServicePlan, val last: Service?, val km: Int?, val date: LocalDate?, val urgency: Urgency)

fun nextService(plan: ServicePlan, services: List<Service>, currentKm: Int?, today: LocalDate): NextService {
    val last = services.filter { it.type == plan.type }.maxWithOrNull(compareBy({ it.date }, { it.km }))
        ?: return NextService(plan, null, null, null, Urgency.OK)
    val km = plan.everyKm?.let { last.km + it }
    val date = plan.everyMonths?.let { last.date.plusMonths(it.toLong()) }
    // Lo que llegue antes.
    val urgency = maxOf(
        when {
            km == null || currentKm == null || currentKm < km - SOON_KM -> Urgency.OK
            currentKm < km -> Urgency.SOON
            else -> Urgency.OVERDUE
        },
        if (date == null) Urgency.OK else urgency(date, SOON_DAYS, today),
    )
    return NextService(plan, last, km, date, urgency)
}

fun nextServices(garage: Garage, today: LocalDate) =
    garage.plans.map { nextService(it, garage.services, garage.km, today) }

fun Deadline.urgency(today: LocalDate) = urgency(date, warnDays.toLong(), today)

private fun urgency(date: LocalDate, warnDays: Long, today: LocalDate) = when {
    date < today -> Urgency.OVERDUE
    date <= today.plusDays(warnDays) -> Urgency.SOON
    else -> Urgency.OK
}

fun daysText(date: LocalDate, today: LocalDate) = when (val days = ChronoUnit.DAYS.between(today, date)) {
    0L -> "hoy"
    1L -> "mañana"
    -1L -> "venció ayer"
    in Long.MIN_VALUE..-1L -> "venció hace ${-days} días"
    else -> "en $days días"
}

fun NextService.summary(currentKm: Int?, today: LocalDate): String {
    if (last == null) return "Apunta el último que hiciste para calcular el siguiente"
    return listOfNotNull(
        km?.let { due ->
            val left = due - (currentKm ?: 0)
            "A los ${km(due)} (" + (if (left >= 0) "faltan ${km(left)}" else "pasado por ${km(-left)}") + ")"
        },
        date?.let { "${it.pretty()} (${daysText(it, today)})" },
    ).joinToString("\n")
}

fun ServicePlan.interval() = "Cada " + listOfNotNull(
    everyKm?.let { km(it) },
    everyMonths?.let { if (it == 1) "mes" else "$it meses" },
).joinToString(" o ")

/**
 * Fecha que se propone al renovar; el usuario puede cambiarla.
 * ITV de turismos: cada 2 años hasta que el coche cumple 10 y después cada año.
 * Si se hace hasta un mes antes, se conserva el día del vencimiento.
 */
fun renewedDate(deadline: Deadline, vehicleYear: Int?, today: LocalDate): LocalDate {
    val base = if (deadline.date >= today && deadline.date <= today.plusMonths(1)) deadline.date else today
    val everyTwo = deadline.type == DeadlineType.ITV && vehicleYear != null && base.year - vehicleYear < 10
    return base.plusYears(if (everyTwo) 2 else 1)
}

/** [key] cambia con cada fase del aviso, para notificar cada una una sola vez. */
data class Reminder(val key: String, val title: String, val text: String)

fun reminders(garage: Garage, today: LocalDate): List<Reminder> = garage.vehicles.flatMap { vehicle ->
    val own = garage.only(vehicle)
    own.deadlines.filter { it.urgency(today) != Urgency.OK }.map {
        val days = ChronoUnit.DAYS.between(today, it.date)
        val stage = when { days < 0 -> "vencido"; days <= 1 -> "1"; days <= 7 -> "7"; else -> "pronto" }
        Reminder(
            "deadline:${it.id}:${it.date}:$stage",
            "${it.title}: ${daysText(it.date, today)}",
            "${vehicle.name} · ${it.date.pretty()}",
        )
    } + nextServices(own, today).filter { it.urgency != Urgency.OK }.map {
        Reminder(
            "plan:${it.plan.id}:${it.km}:${it.date}:${it.urgency}",
            if (it.urgency == Urgency.OVERDUE) "Toca: ${it.plan.type}" else "Pronto: ${it.plan.type}",
            "${vehicle.name} · ${it.summary(own.km, today)}",
        )
    }
}

val Deadline.title get() = if (type == DeadlineType.OTHER && notes.isNotEmpty()) notes else type.label
