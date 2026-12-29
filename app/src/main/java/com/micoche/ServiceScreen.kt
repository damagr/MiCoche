package com.micoche

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.LocalDate

private val SERVICE_TYPES = listOf(
    "Aceite y filtro", "Filtro de aire", "Filtro de habitáculo", "Bujías", "Líquido de frenos", "Pastillas de freno",
    "Neumáticos", "Suspensión", "Batería", "Correa de distribución", "Cadena", "Limpiaparabrisas", "Faros y luces", "Revisión general",
    "Reparación",
)
private const val OTHER = "Otro…"

/** Coche en 3D arriba; al tocar una tarjeta señala la parte del coche a la que se refiere. */
@Composable
fun ServiceList(
    garage: Garage,
    padding: PaddingValues,
    workshop: Workshop,
    selection: String?,
    onSelect: (String?) -> Unit,
    open: (Screen) -> Unit,
) {
    val today = remember { LocalDate.now() }
    val next = remember(garage) { nextServices(garage, today).sortedByDescending { it.urgency } }
    val focus = when (selection?.first()) {
        'd' -> garage.deadlines.find { "d${it.id}" == selection }?.let { CarPart.of(it.title) to it.urgency(today) }
        'p' -> next.find { "p${it.plan.id}" == selection }?.let { CarPart.of(it.plan.type) to it.urgency }
        's' -> garage.services.find { "s${it.id}" == selection }
            ?.let { (CarPart.of(it.type) ?: CarPart.of(it.notes)) to null }
        else -> null
    }
    val card: @Composable (String, Screen, @Composable (Boolean, @Composable () -> Unit, () -> Unit) -> Unit) -> Unit =
        { key, screen, content ->
            val selected = key == selection
            content(selected, { TextButton({ open(screen) }) { Text("Editar") } }) { onSelect(if (selected) null else key) }
        }

    Column(Modifier.padding(top = padding.calculateTopPadding())) {
        WorkshopView(
            workshop, garage.vehicles.first(), focus?.first, focus?.second,
            Modifier.fillMaxWidth().fillMaxHeight(0.38f),
        )
        LazyColumn(
            contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, padding.calculateBottomPadding()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item { AddTitle("Vencimientos") { open(Screen.EditDeadline(null)) } }
            if (garage.deadlines.isEmpty()) item { Empty("Añade la ITV, el seguro o el impuesto y te avisaré antes de que venzan.") }
            items(garage.deadlines, key = { "d${it.id}" }) {
                card("d${it.id}", Screen.EditDeadline(it)) { selected, edit, select ->
                    DeadlineCard(it, today, selected, edit.takeIf { selected }, select)
                }
            }

            item { AddTitle("Próximos mantenimientos") { open(Screen.EditPlan(null)) } }
            if (next.isEmpty()) item { Empty("Indica cada cuántos km o meses toca cada cosa. Los intervalos están en el manual del coche.") }
            items(next, key = { "p${it.plan.id}" }) {
                card("p${it.plan.id}", Screen.EditPlan(it.plan)) { selected, edit, select ->
                    NextServiceCard(it, garage.km, today, selected, edit.takeIf { selected }, select)
                }
            }

            item { AddTitle("Historial") { open(Screen.EditService(null)) } }
            if (garage.services.isEmpty()) item { Empty("Apunta aquí los mantenimientos y reparaciones que hagas.") }
            items(garage.services.asReversed(), key = { "s${it.id}" }) {
                card("s${it.id}", Screen.EditService(it)) { selected, edit, select ->
                    ItemCard(
                        it.type, if (it.cents > 0) euros(it.cents) else "",
                        listOf("${it.date.pretty()} · ${km(it.km)}", it.notes).filter(String::isNotEmpty).joinToString("\n"),
                        selected = selected, actions = edit.takeIf { selected }, onClick = select,
                    )
                }
            }
        }
    }
}

@Composable
private fun AddTitle(text: String, onAdd: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        SectionTitle(text, Modifier.weight(1f))
        TextButton(onAdd) { Text("Añadir") }
    }
}

private val Urgency.label
    get() = when (this) {
        Urgency.OK -> "● Al día"
        Urgency.SOON -> "◐ Pronto"
        Urgency.OVERDUE -> "▲ Pasado"
    }

@Composable
fun DeadlineCard(
    deadline: Deadline,
    today: LocalDate,
    selected: Boolean = false,
    actions: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    val urgency = deadline.urgency(today)
    ItemCard(
        deadline.title, urgency.label, "${deadline.date.pretty()} (${daysText(deadline.date, today)})",
        urgent = urgency == Urgency.OVERDUE, selected = selected, actions = actions, onClick = onClick,
    )
}

@Composable
fun NextServiceCard(
    next: NextService,
    currentKm: Int?,
    today: LocalDate,
    selected: Boolean = false,
    actions: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) = ItemCard(
    next.plan.type, if (next.last == null) "" else next.urgency.label,
    "${next.summary(currentKm, today)}\n${next.plan.interval()}",
    urgent = next.urgency == Urgency.OVERDUE, selected = selected, actions = actions, onClick = onClick,
)

/** Lista de tipos habituales, más los que ya haya usado, más uno libre. */
@Composable
private fun TypePicker(type: String, used: List<String>, onChange: (String) -> Unit) {
    val known = remember(used) { (SERVICE_TYPES + used).distinct() }
    var custom by rememberSaveable { mutableStateOf(false) }
    Choice("Tipo", if (custom) OTHER else type, known + OTHER, { it }) {
        custom = it == OTHER
        onChange(if (custom) "" else it)
    }
    if (custom) Field("Nombre", type, onChange)
}

private fun Garage.types() = services.map { it.type } + plans.map { it.type }

@Composable
fun ServiceForm(service: Service?, garage: Garage, onBack: () -> Unit, onSave: (Service) -> Unit, onDelete: (Service) -> Unit) {
    var type by rememberSaveable { mutableStateOf(service?.type ?: SERVICE_TYPES.first()) }
    var date by rememberSaveable { mutableStateOf(service?.date ?: LocalDate.now()) }
    var km by rememberSaveable { mutableStateOf((service?.km ?: garage.km)?.toString().orEmpty()) }
    var cost by rememberSaveable { mutableStateOf(service?.cents?.let { scaledText(it, 2) }.orEmpty()) }
    var notes by rememberSaveable { mutableStateOf(service?.notes.orEmpty()) }
    val kmValue = km.toIntOrNull()
    val cents = if (cost.isBlank()) 0 else parseScaled(cost, 2)

    SubScreen(
        if (service == null) "Nuevo mantenimiento" else "Editar mantenimiento",
        onBack,
        onSave = {
            if (kmValue != null && cents != null) {
                onSave(
                    Service(service?.id ?: 0, garage.vehicles.first().id, type.trim(), date, kmValue, cents, notes.trim()),
                )
            }
        },
        canSave = type.isNotBlank() && kmValue != null && cents != null,
        onDelete = service?.let { { onDelete(it) } },
    ) {
        TypePicker(type, garage.types()) { type = it }
        DateField("Fecha", date) { date = it }
        Field("Cuentakilómetros", km, { km = it }, keyboard = KeyboardType.Number, suffix = "km")
        Field("Coste", cost, { cost = it }, keyboard = KeyboardType.Decimal, suffix = "€", isError = cents == null)
        Field("Notas", notes, { notes = it }, support = "Taller, pieza cambiada, garantía…")
    }
}

@Composable
fun PlanForm(plan: ServicePlan?, garage: Garage, onBack: () -> Unit, onSave: (ServicePlan) -> Unit, onDelete: (ServicePlan) -> Unit) {
    var type by rememberSaveable { mutableStateOf(plan?.type ?: SERVICE_TYPES.first()) }
    var km by rememberSaveable { mutableStateOf(plan?.everyKm?.toString().orEmpty()) }
    var months by rememberSaveable { mutableStateOf(plan?.everyMonths?.toString().orEmpty()) }
    val everyKm = km.toIntOrNull()?.takeIf { it > 0 }
    val everyMonths = months.toIntOrNull()?.takeIf { it in 1..600 }

    SubScreen(
        if (plan == null) "Nuevo intervalo" else "Editar intervalo",
        onBack,
        onSave = {
            onSave(ServicePlan(plan?.id ?: 0, garage.vehicles.first().id, type.trim(), everyKm, everyMonths))
        },
        canSave = type.isNotBlank() && (everyKm != null || everyMonths != null) &&
            (km.isBlank() || everyKm != null) && (months.isBlank() || everyMonths != null),
        onDelete = plan?.let { { onDelete(it) } },
        deleteMessage = "Dejaré de avisarte. El historial no se borra.",
    ) {
        Text("Rellena los km, los meses o los dos: avisaré con lo que llegue antes.")
        TypePicker(type, garage.types()) { type = it }
        Field("Cada", km, { km = it }, keyboard = KeyboardType.Number, suffix = "km")
        Field("O cada", months, { months = it }, keyboard = KeyboardType.Number, suffix = "meses")
    }
}

@Composable
fun DeadlineForm(
    deadline: Deadline?,
    garage: Garage,
    onBack: () -> Unit,
    onSave: (Deadline) -> Unit,
    onDelete: (Deadline) -> Unit,
    onRenew: (Deadline) -> Unit,
) {
    var type by rememberSaveable { mutableStateOf(deadline?.type ?: DeadlineType.ITV) }
    var date by rememberSaveable { mutableStateOf(deadline?.date ?: LocalDate.now()) }
    var warn by rememberSaveable { mutableStateOf((deadline?.warnDays ?: 30).toString()) }
    var cost by rememberSaveable { mutableStateOf(deadline?.cents?.let { scaledText(it, 2) }.orEmpty()) }
    var notes by rememberSaveable { mutableStateOf(deadline?.notes.orEmpty()) }
    val warnDays = warn.toIntOrNull()?.takeIf { it <= 365 }
    val cents = parseScaled(cost, 2)
    val valid = warnDays != null && (cost.isBlank() || cents != null)
    fun edited() = Deadline(
        deadline?.id ?: 0, garage.vehicles.first().id, type, date, warnDays ?: 30, cents, notes.trim(),
    )

    SubScreen(
        if (deadline == null) "Nuevo vencimiento" else "Editar vencimiento",
        onBack,
        onSave = { onSave(edited()) },
        canSave = valid,
        onDelete = deadline?.let { { onDelete(it) } },
    ) {
        Choice("Tipo", type, DeadlineType.entries, DeadlineType::label) { type = it }
        DateField("Vence el", date) { date = it }
        Field("Avisar antes", warn, { warn = it }, keyboard = KeyboardType.Number, suffix = "días", isError = warnDays == null)
        Field("Coste", cost, { cost = it }, keyboard = KeyboardType.Decimal, suffix = "€", isError = cost.isNotBlank() && cents == null)
        Field(if (type == DeadlineType.OTHER) "Nombre" else "Notas", notes, { notes = it })
        if (deadline != null) {
            OutlinedButton({ onRenew(edited()) }, Modifier.fillMaxWidth(), enabled = valid) { Text("Ya está hecho") }
            Text(
                "Lo guarda en el historial con su coste y propone la fecha del siguiente.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
