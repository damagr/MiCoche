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
    ENGINE("motor|aceite|filtro|buj[ií]a|bater[ií]a(?! de tracci)|correa|cadena|embrague|refrigerante|anticongelante|inyector|turbo|alternador|bomba"),
    ;

    private val pattern = Regex("\\b(?:$words)", RegexOption.IGNORE_CASE)

    companion object {
        /** La primera que se mencione en [text], o null si no se sabe cuál es. */
        fun of(text: String) = entries.firstOrNull { it.pattern.containsMatchIn(text) }
    }
}

/** Eje al que se refiere un mantenimiento. */
enum class CarEnd {
    FRONT, REAR;

    companion object {
        /** Null si no se dice o si son los dos. */
        fun of(text: String): CarEnd? {
            val front = text.contains("delanter", ignoreCase = true)
            return if (front == text.contains("traser", ignoreCase = true)) null else if (front) FRONT else REAR
        }
    }
}

enum class Urgency { OK, SOON, OVERDUE }

private const val SOON_KM = 1000
private const val SOON_DAYS = 30L

/** Próxima vez que toca un mantenimiento. [km] y [date] son null si no se usan o si no se sabe cuándo se hizo el último. */
data class NextService(val plan: ServicePlan, val km: Int?, val date: LocalDate?, val urgency: Urgency) {
    val isKnown get() = km != null || date != null
}

private val AXLE = Regex(" (?:delanter|traser)[oa]s$", RegexOption.IGNORE_CASE)

/** Si hacer [done] cuenta para el intervalo [planned]: cambiar los cuatro neumáticos vale también para los delanteros. */
private fun covers(done: String, planned: String) =
    done.equals(planned, ignoreCase = true) || done.equals(planned.replace(AXLE, ""), ignoreCase = true)

/** Solo hay un intervalo por tipo: el que ya existe con el de [plan], si es otro. */
fun duplicated(plan: ServicePlan, plans: List<ServicePlan>) =
    plans.find { it.id != plan.id && it.type.equals(plan.type, ignoreCase = true) }

/** El último del historial, salvo que en el intervalo se haya indicado uno posterior. */
fun ServicePlan.lastInHistory(services: List<Service>): Service? =
    services.filter { covers(it.type, type) }.maxWithOrNull(compareBy({ it.date }, { it.km }))?.takeIf {
        when {
            lastDate != null -> it.date >= lastDate
            lastKm != null -> it.km >= lastKm
            else -> true
        }
    }

fun nextService(plan: ServicePlan, services: List<Service>, currentKm: Int?, today: LocalDate): NextService {
    val last = plan.lastInHistory(services)
    val lastKm = if (last != null) last.km else plan.lastKm
    val lastDate = if (last != null) last.date else plan.lastDate
    val km = plan.everyKm?.let { every -> lastKm?.plus(every) }
    val date = plan.everyMonths?.let { lastDate?.plusMonths(it.toLong()) }
    // Lo que llegue antes.
    val urgency = maxOf(
        when {
            km == null || currentKm == null || currentKm < km - SOON_KM -> Urgency.OK
            currentKm < km -> Urgency.SOON
            else -> Urgency.OVERDUE
        },
        if (date == null) Urgency.OK else urgency(date, SOON_DAYS, today),
    )
    return NextService(plan, km, date, urgency)
}

fun nextServices(garage: Garage, today: LocalDate) =
    garage.plans.map { nextService(it, garage.services, garage.km, today) }

fun Deadline.urgency(today: LocalDate) = urgency(date, warnDays.toLong(), today)

private const val PAYMENT_DAYS = 3L

fun Deadline.nextPayment(today: LocalDate) = payments.filter { it.date >= today }.minByOrNull { it.date }

/** El siguiente pago, si faltan pocos días. */
fun Deadline.paymentSoon(today: LocalDate) = nextPayment(today)?.takeIf { it.date <= today.plusDays(PAYMENT_DAYS) }

/** [count] pagos iguales repartidos en el año que acaba el día del vencimiento. Los céntimos que sobran van en el primero. */
fun splitPayments(cents: Int, count: Int, due: LocalDate): List<Payment> {
    val start = due.minusYears(1)
    return List(count) {
        Payment(start.plusMonths(it * 12L / count), cents / count + if (it == 0) cents % count else 0)
    }
}

/** Lo que pasa al historial al renovar: cada pago ya hecho o, si se paga de una vez, el coste con fecha de hoy. */
fun renewalServices(deadline: Deadline, garage: Garage, today: LocalDate): List<Service> {
    val km = garage.km ?: 0
    val paid = deadline.payments.filter { it.date <= today }
    if (deadline.payments.isEmpty()) {
        return listOf(Service(vehicleId = deadline.vehicleId, type = deadline.title, date = today, km = km, cents = deadline.cents ?: 0))
    }
    return paid.map {
        Service(
            vehicleId = deadline.vehicleId, type = deadline.title, date = it.date, km = estimatedKm(garage, it.date) ?: km,
            cents = it.cents, notes = "Pago ${deadline.payments.indexOf(it) + 1} de ${deadline.payments.size}",
        )
    }
}

/** El siguiente periodo repite los pagos en las mismas fechas; los que falten de este se conservan. */
fun renewedPayments(deadline: Deadline, next: LocalDate, today: LocalDate): List<Payment> {
    val years = (next.year - deadline.date.year).coerceAtLeast(1).toLong()
    return (deadline.payments.filter { it.date > today } + deadline.payments.map { it.copy(date = it.date.plusYears(years)) })
        .sortedBy { it.date }
}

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
    if (!isKnown) return "Edítalo y di cuándo se hizo la última vez: sin eso no puedo avisarte"
    return listOfNotNull(
        km?.let { due ->
            val left = currentKm?.let { due - it }
            "A los ${km(due)}" + when {
                left == null -> ""
                left >= 0 -> " (faltan ${km(left)})"
                else -> " (pasado por ${km(-left)})"
            }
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
    } + own.deadlines.mapNotNull { deadline -> deadline.paymentSoon(today)?.let { deadline to it } }.map { (deadline, payment) ->
        Reminder(
            "payment:${deadline.id}:${payment.date}",
            "Pago de ${deadline.title}: ${daysText(payment.date, today)}",
            "${vehicle.name} · ${euros(payment.cents)} el ${payment.date.pretty()}",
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
