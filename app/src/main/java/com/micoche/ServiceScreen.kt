package com.micoche

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.LocalDate

private val SERVICE_TYPES = listOf(
    "Aceite y filtro", "Filtro de aire", "Filtro de habitáculo", "Bujías", "Líquido de frenos", "Pastillas de freno",
    "Pastillas de freno delanteras", "Pastillas de freno traseras",
    "Discos de freno", "Discos de freno delanteros", "Discos de freno traseros", "Neumáticos", "Neumáticos delanteros", "Neumáticos traseros",
    "Suspensión", "Batería", "Correa de distribución", "Cadena", "Limpiaparabrisas", "Faros y luces",
    "Filtro de combustible", "Refrigerante", "Correa auxiliar", "Bomba de agua", "Embrague", "Aceite de la caja de cambios", "Alternador",
    "Motor de arranque", "Escape", "Aire acondicionado", "Dirección", "Rodamientos", "Alineación y equilibrado", "Pinchazo", "Parabrisas",
    "Chapa y pintura", "Revisión general", "Reparación",
)
private val ENGINE_TYPES = setOf(
    "Aceite y filtro", "Filtro de aire", "Bujías", "Correa de distribución", "Filtro de combustible", "Correa auxiliar",
    "Embrague", "Aceite de la caja de cambios", "Alternador", "Motor de arranque", "Escape",
)
private val ELECTRIC_TYPES = listOf("Batería de tracción", "Toma de carga", "Aceite de la reductora")
private const val OTHER = "Otro…"

/** Los que le tocan según lleve motor de combustión, eléctrico o los dos. */
fun serviceTypes(vehicle: Vehicle): List<String> {
    // La cadena de una moto eléctrica es la de la rueda.
    val engine = if (vehicle.type == VehicleType.MOTORCYCLE) ENGINE_TYPES else ENGINE_TYPES + "Cadena"
    return (if (Energy.FUEL in vehicle.energies) SERVICE_TYPES else SERVICE_TYPES - engine) +
        (if (Energy.ELECTRICITY in vehicle.energies) ELECTRIC_TYPES else emptyList())
}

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
    val history = remember(garage) {
        val ids = garage.services.map { it.id }.toSet()
        garage.services.filter { it.parentId !in ids }.asReversed()
    }
    val focus = when (selection?.first()) {
        'd' -> garage.deadlines.find { "d${it.id}" == selection }?.let { it.title to it.urgency(today) }
        'p' -> next.find { "p${it.plan.id}" == selection }?.let { it.plan.type to it.urgency }
        's' -> garage.services.find { "s${it.id}" == selection }
            ?.let { (if (CarPart.of(it.type) != null) it.type else it.notes) to null }
        else -> null
    }
    val card: @Composable (String, Screen, @Composable (Boolean, @Composable () -> Unit, () -> Unit) -> Unit) -> Unit =
        { key, screen, content ->
            val selected = key == selection
            content(selected, { TextButton({ open(screen) }) { Text("Editar") } }) { onSelect(if (selected) null else key) }
        }

    Column(Modifier.padding(top = padding.calculateTopPadding())) {
        WorkshopView(
            workshop, garage.vehicles.first(), focus?.first.orEmpty(), focus?.second,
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
            items(history, key = { "s${it.id}" }) {
                val nested = garage.services.filter { other -> other.parentId == it.id }
                card("s${it.id}", Screen.EditService(it)) { selected, edit, select ->
                    ItemCard(
                        it.type, if (it.cents > 0) euros(it.cents) else "",
                        listOf("${it.date.pretty()} · ${km(it.km)}", it.notes).filter(String::isNotEmpty).joinToString("\n"),
                        selected = selected,
                        extra = if (nested.isEmpty() && it.photos.isEmpty()) null else { ->
                            nested.forEach { other ->
                                val key = "s${other.id}"
                                NestedService(other, key == selection, { open(Screen.EditService(other)) }) {
                                    onSelect(key.takeIf { it != selection })
                                }
                            }
                            if (it.photos.isNotEmpty()) PhotoStrip(it.photos, 64.dp)
                        },
                        actions = edit.takeIf { selected }, onClick = select,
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
        deadline.title, urgency.label,
        listOfNotNull(
            "${deadline.date.pretty()} (${daysText(deadline.date, today)})",
            deadline.nextPayment(today)?.let { "Próximo pago: ${euros(it.cents)}, ${it.date.pretty()} (${daysText(it.date, today)})" },
        ).joinToString("\n"),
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
    next.plan.type, if (next.isKnown) next.urgency.label else "",
    "${next.summary(currentKm, today)}\n${next.plan.interval()}",
    urgent = next.urgency == Urgency.OVERDUE, selected = selected, actions = actions, onClick = onClick,
)

/** Lista de tipos habituales, más los que ya haya usado, más uno libre. */
/** Otro trabajo de la misma factura, dentro de la tarjeta del principal. */
@Composable
private fun NestedService(service: Service, selected: Boolean, onEdit: () -> Unit, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).background(if (selected) colors.secondaryContainer else Color.Transparent)
            .selectable(selected, onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 8.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) {
        Text("+", Modifier.clearAndSetSemantics {}, colors.primary, style = MaterialTheme.typography.titleSmall)
        Column(Modifier.weight(1f)) {
            Text(service.type, style = MaterialTheme.typography.titleSmall)
            if (service.notes.isNotEmpty()) {
                Text(service.notes, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
        }
        if (service.cents > 0) Text(euros(service.cents), style = MaterialTheme.typography.titleSmall)
        if (selected) TextButton(onEdit) { Text("Editar") }
    }
}

@Composable
private fun TypePicker(type: String, types: List<String>, except: List<String> = emptyList(), onChange: (String) -> Unit) {
    val known = remember(types, except) { types - except.toSet() }
    var custom by rememberSaveable { mutableStateOf(false) }
    Choice("Tipo", if (custom) OTHER else type, known + OTHER, { it }) {
        custom = it == OTHER
        onChange(if (custom) "" else it)
    }
    if (custom) Field("Nombre", type, onChange)
}

private fun Garage.types() = (serviceTypes(vehicles.first()) + services.map { it.type } + plans.map { it.type }).distinct()

@Composable
fun ServiceForm(service: Service?, garage: Garage, onBack: () -> Unit, onSave: (Service, List<Service>) -> Unit, onDelete: (List<Service>) -> Unit) {
    val nested = garage.services.filter { service != null && it.parentId == service.id }
    var type by rememberSaveable { mutableStateOf(service?.type ?: serviceTypes(garage.vehicles.first()).first()) }
    var date by rememberSaveable { mutableStateOf(service?.date ?: LocalDate.now()) }
    var km by rememberSaveable { mutableStateOf((service?.km ?: garage.km)?.toString().orEmpty()) }
    var cost by rememberSaveable { mutableStateOf(service?.cents?.let { scaledText(it, 2) }.orEmpty()) }
    var notes by rememberSaveable { mutableStateOf(service?.notes.orEmpty()) }
    var photos by rememberSaveable { mutableStateOf(service?.photos.orEmpty()) }
    var copying by remember { mutableStateOf(false) }
    // Lo demás que trae la factura, y lo que de ello se va a apuntar.
    var others by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var also by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var unknown by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var adding by rememberSaveable { mutableStateOf(false) }
    val toggle = { work: String -> also = if (work in also) also - work else also + work }
    val kmValue = km.toIntOrNull()
    val cents = if (cost.isBlank()) 0 else parseScaled(cost, 2)

    SubScreen(
        if (service == null) "Nuevo mantenimiento" else "Editar mantenimiento",
        onBack,
        onSave = {
            if (kmValue != null && cents != null) {
                val main = Service(service?.id ?: 0, garage.vehicles.first().id, type.trim(), date, kmValue, cents, notes.trim(), photos, service?.parentId)
                // El coste va entero en el primero, para no contarlo dos veces.
                onSave(
                    main,
                    nested.map { it.copy(date = date, km = kmValue, photos = photos) } +
                        (also - main.type).map { main.copy(id = 0, type = it, cents = 0, notes = "") },
                )
            }
        },
        canSave = type.isNotBlank() && kmValue != null && cents != null && !copying,
        onDelete = service?.let { { onDelete(nested + it) } },
        deleteMessage = if (nested.isEmpty()) "No se puede deshacer."
        else "Se borrará también lo que va en la misma factura: ${nested.joinToString { it.type }}. No se puede deshacer.",
    ) {
        if (service == null) {
            InvoicePicker({ copying = it }) { invoice, pages ->
                photos = photos + pages
                if (invoice.isEmpty) {
                    "No he encontrado los datos, pero la factura queda adjunta. Rellena el resto a mano."
                } else {
                    invoice.types.firstOrNull()?.let { type = it }
                    others = invoice.types.drop(1)
                    also = others
                    unknown = invoice.unknown
                    invoice.date?.let { date = it }
                    // Si no trae los km, los que tendría el coche ese día.
                    (invoice.km ?: invoice.date?.let { estimatedKm(garage, it) })?.let { km = it.toString() }
                    invoice.cents?.let { cost = scaledText(it, 2) }
                    if (notes.isBlank()) notes = invoice.shop
                    val missing = listOfNotNull(
                        "el tipo".takeIf { invoice.types.isEmpty() }, "la fecha".takeIf { invoice.date == null },
                        "los km (son aproximados)".takeIf { invoice.km == null }, "el total".takeIf { invoice.cents == null },
                    )
                    when {
                        missing.isNotEmpty() -> "Revisa los datos. No he encontrado ${missing.joinToString(", ")}."
                        !invoice.isSure -> "Revisa los datos, sobre todo el total: no he podido comprobarlo con el IVA."
                        else -> "Revisa los datos antes de guardar."
                    }
                }
            }
        }
        TypePicker(type, garage.types()) { type = it }
        if (others.isNotEmpty()) {
            Text("En la misma factura. Lo marcado se apunta dentro de este registro:")
            WorkChips(others, also, toggle)
        }
        if (unknown.isNotEmpty()) {
            Text("No sé qué es esto. Toca lo que quieras apuntar:")
            WorkChips(unknown, also, toggle)
        }
        if (nested.isNotEmpty()) Text("Ya incluye: ${nested.joinToString { it.type }}.")
        if (service?.parentId == null) TextButton({ adding = true }) { Text("Añadir otro trabajo") }
        if (adding) {
            val present = also + type + nested.map { it.type }
            AddWork(garage.types(), present, { adding = false }) {
                if (it !in present) {
                    if (it !in others + unknown) others = others + it
                    also = also + it
                }
                adding = false
            }
        }
        DateField("Fecha", date) { date = it }
        Field("Cuentakilómetros", km, { km = it }, keyboard = KeyboardType.Number, suffix = "km")
        Field("Coste", cost, { cost = it }, keyboard = KeyboardType.Decimal, suffix = "€", isError = cents == null)
        Field("Notas", notes, { notes = it }, support = "Taller, pieza cambiada, garantía…")
        PhotoPicker(photos, { copying = it }) { photos = it }
    }
}

@Composable
private fun WorkChips(works: List<String>, chosen: List<String>, onToggle: (String) -> Unit) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        works.forEach { FilterChip(it in chosen, { onToggle(it) }, { Text(it) }) }
    }

@Composable
private fun AddWork(types: List<String>, present: List<String>, onDismiss: () -> Unit, onAdd: (String) -> Unit) {
    var type by rememberSaveable { mutableStateOf(types.first { it !in present }) }
    AlertDialog(
        onDismiss,
        { TextButton({ onAdd(type.trim()) }, enabled = type.isNotBlank()) { Text("Añadir") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancelar") } },
        title = { Text("Otro trabajo de la factura") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { TypePicker(type, types, present) { type = it } } },
    )
}

@Composable
fun PlanForm(plan: ServicePlan?, garage: Garage, onBack: () -> Unit, onSave: (ServicePlan) -> Unit, onDelete: (ServicePlan) -> Unit) {
    var type by rememberSaveable { mutableStateOf(plan?.type ?: serviceTypes(garage.vehicles.first()).firstOrNull { type -> garage.plans.none { it.type == type } }.orEmpty()) }
    var km by rememberSaveable { mutableStateOf(plan?.everyKm?.toString().orEmpty()) }
    var months by rememberSaveable { mutableStateOf(plan?.everyMonths?.toString().orEmpty()) }
    val everyKm = km.toIntOrNull()?.takeIf { it > 0 }
    val everyMonths = months.toIntOrNull()?.takeIf { it in 1..600 }
    var lastDate by rememberSaveable { mutableStateOf(plan?.lastDate) }
    var lastKm by rememberSaveable { mutableStateOf(plan?.lastKm?.toString().orEmpty()) }
    val edited = ServicePlan(
        plan?.id ?: 0, garage.vehicles.first().id, type.trim(), everyKm, everyMonths, lastDate, lastKm.toIntOrNull(),
    )
    val repeated = duplicated(edited, garage.plans)

    SubScreen(
        if (plan == null) "Nuevo intervalo" else "Editar intervalo",
        onBack,
        onSave = { onSave(edited) },
        canSave = type.isNotBlank() && repeated == null && (everyKm != null || everyMonths != null) &&
            (km.isBlank() || everyKm != null) && (months.isBlank() || everyMonths != null) &&
            (lastKm.isBlank() || edited.lastKm != null),
        onDelete = plan?.let { { onDelete(it) } },
        deleteMessage = "Dejaré de avisarte. El historial no se borra.",
    ) {
        Text("Rellena los km, los meses o los dos: avisaré con lo que llegue antes.")
        TypePicker(type, garage.types()) { type = it }
        if (repeated != null) {
            Text(
                "Ya tienes un intervalo de «${repeated.type}». Edita ese o elige otro tipo: hay delanteros y traseros por separado, " +
                    "y con «$OTHER» puedes poner el nombre que quieras.",
                color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium,
            )
        }
        Field("Cada", km, { km = it }, keyboard = KeyboardType.Number, suffix = "km")
        Field("O cada", months, { months = it }, keyboard = KeyboardType.Number, suffix = "meses")
        SectionTitle("Última vez")
        val done = edited.lastInHistory(garage.services)
        if (done != null) {
            Text("Cuento desde el último del historial: ${done.date.pretty()}, con ${km(done.km)}.")
        } else {
            Text("¿Cuándo se hizo? Cuento desde ahí, no desde hoy. Si es nuevo, pon cuándo se estrenó.")
            DateField("Fecha", lastDate, max = LocalDate.now()) { lastDate = it }
            Field("Cuentakilómetros", lastKm, { lastKm = it }, keyboard = KeyboardType.Number, suffix = "km")
            listOfNotNull(
                "Sin la fecha no puedo avisarte por tiempo.".takeIf { everyMonths != null && lastDate == null },
                "Sin los km no puedo avisarte por kilómetros.".takeIf { everyKm != null && edited.lastKm == null },
            ).forEach {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private val PaymentsSaver = listSaver<List<Pair<LocalDate, String>>, String>(
    save = { rows -> rows.flatMap { listOf(it.first.toString(), it.second) } },
    restore = { saved -> saved.chunked(2).map { (date, amount) -> LocalDate.parse(date) to amount } },
)

private fun <T> List<T>.with(index: Int, value: T) = mapIndexed { i, old -> if (i == index) value else old }

private fun splitText(count: Int) = when (count) {
    1 -> "De una vez"
    12 -> "Mes a mes (12 pagos)"
    else -> "En $count pagos"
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
    var rows by rememberSaveable(stateSaver = PaymentsSaver) {
        mutableStateOf(deadline?.payments.orEmpty().map { it.date to scaledText(it.cents, 2) })
    }
    val split = type != DeadlineType.ITV && rows.isNotEmpty()
    fun setRows(new: List<Pair<LocalDate, String>>) {
        rows = new
        // El total es la suma en cuanto están todas las cantidades.
        val amounts = new.map { parseScaled(it.second, 2) }
        if (amounts.isNotEmpty() && null !in amounts) cost = scaledText(amounts.sumOf { it!! }, 2)
    }
    fun setCost(text: String) {
        cost = text
        val total = parseScaled(text, 2)
        if (rows.isNotEmpty() && total != null) {
            rows = splitPayments(total, rows.size, date).mapIndexed { i, payment -> rows[i].first to scaledText(payment.cents, 2) }
        }
    }
    val warnDays = warn.toIntOrNull()?.takeIf { it <= 365 }
    val cents = parseScaled(cost, 2)
    val valid = warnDays != null && (cost.isBlank() || cents != null) && (!split || rows.all { parseScaled(it.second, 2) != null })
    fun edited() = Deadline(
        deadline?.id ?: 0, garage.vehicles.first().id, type, date, warnDays ?: 30, cents, notes.trim(),
        if (split) rows.map { (day, amount) -> Payment(day, parseScaled(amount, 2) ?: 0) }.sortedBy { it.date } else emptyList(),
    )

    SubScreen(
        if (deadline == null) "Nuevo vencimiento" else "Editar vencimiento",
        onBack,
        onSave = { onSave(edited()) },
        canSave = valid,
        onDelete = deadline?.let { { onDelete(it) } },
    ) {
        Choice("Tipo", type, DeadlineType.entries, DeadlineType::label) { type = it }
        DateField("Vence el", date) { new ->
            // Las fechas de los pagos se mueven con el vencimiento, salvo que se hayan cambiado a mano.
            if (rows.map { it.first } == splitPayments(0, rows.size, date).map { it.date }) {
                rows = splitPayments(0, rows.size, new).mapIndexed { i, payment -> payment.date to rows[i].second }
            }
            date = new
        }
        Field("Avisar antes", warn, { warn = it }, keyboard = KeyboardType.Number, suffix = "días", isError = warnDays == null)
        Field(
            if (split) "Coste total" else "Coste", cost, ::setCost,
            keyboard = KeyboardType.Decimal, suffix = "€", isError = cost.isNotBlank() && cents == null,
        )
        if (type != DeadlineType.ITV) {
            Choice("Se paga", rows.size.coerceAtLeast(1), listOf(1, 2, 4, 12), ::splitText) { count ->
                rows = if (count == 1) emptyList() else splitPayments(cents ?: 0, count, date)
                    .map { it.date to if (cents == null) "" else scaledText(it.cents, 2) }
            }
        }
        if (split) {
            rows.forEachIndexed { i, (day, amount) ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    DateField("Pago ${i + 1}", day, Modifier.weight(1.25f)) { setRows(rows.with(i, it to amount)) }
                    Field(
                        "Cantidad", amount, { setRows(rows.with(i, day to it)) }, Modifier.weight(1f),
                        keyboard = KeyboardType.Decimal, suffix = "€", isError = amount.isNotBlank() && parseScaled(amount, 2) == null,
                    )
                    IconButton({ setRows(rows.filterIndexed { j, _ -> j != i }) }) { AppIcon(R.drawable.ic_delete, "Quitar el pago ${i + 1}") }
                }
            }
            TextButton({ setRows(rows + (rows.last().first.plusMonths(1) to "")) }) { Text("Añadir otro pago") }
            Text(
                "Te avisaré 3 días antes de cada pago. Los que ya han pasado cuentan en tus gastos.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Field(if (type == DeadlineType.OTHER) "Nombre" else "Notas", notes, { notes = it })
        if (deadline != null) {
            OutlinedButton({ onRenew(edited()) }, Modifier.fillMaxWidth(), enabled = valid) { Text("Ya está hecho") }
            Text(
                if (split) "Guarda en el historial los pagos hechos y prepara el siguiente con las mismas fechas."
                else "Lo guarda en el historial con su coste y propone la fecha del siguiente.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
