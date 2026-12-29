package com.micoche

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.LocalDate

private const val DAY_MS = 86_400_000L

@Composable
fun AppIcon(@DrawableRes id: Int, description: String?) = Icon(painterResource(id), description)

/** Pantalla con flecha de volver. Con [onSave] muestra «Guardar»; con [onDelete], la papelera con confirmación. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubScreen(
    title: String,
    onBack: () -> Unit,
    onSave: (() -> Unit)? = null,
    canSave: Boolean = true,
    onDelete: (() -> Unit)? = null,
    deleteMessage: String = "No se puede deshacer.",
    content: @Composable ColumnScope.() -> Unit,
) {
    var confirming by remember { mutableStateOf(false) }
    BackHandler(onBack = onBack)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = { IconButton(onBack) { AppIcon(R.drawable.ic_back, "Volver") } },
                actions = {
                    if (onDelete != null) {
                        IconButton({ confirming = true }) { AppIcon(R.drawable.ic_delete, "Borrar") }
                    }
                    if (onSave != null) TextButton(onSave, enabled = canSave) { Text("Guardar") }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()
                .verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
    if (confirming && onDelete != null) {
        Confirm("¿Borrar?", deleteMessage, "Borrar", { confirming = false }) {
            confirming = false
            onDelete()
        }
    }
}

@Composable
fun Confirm(title: String, message: String, action: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = { TextButton(onConfirm) { Text(action) } },
        dismissButton = { TextButton(onDismiss) { Text("Cancelar") } },
    )
}

@Composable
fun Field(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth(),
    keyboard: KeyboardType = KeyboardType.Text,
    suffix: String? = null,
    support: String? = null,
    isError: Boolean = false,
) {
    OutlinedTextField(
        value, onChange, modifier,
        label = { Text(label) },
        suffix = suffix?.let { { Text(it) } },
        supportingText = support?.let { { Text(it) } },
        isError = isError,
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            capitalization = if (keyboard == KeyboardType.Text) KeyboardCapitalization.Sentences else KeyboardCapitalization.None,
            keyboardType = keyboard,
        ),
    )
}

/** Campo que no se escribe: al tocarlo abre un menú o un calendario. */
@Composable
private fun PickerField(label: String, value: String, @DrawableRes icon: Int, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier) {
        OutlinedTextField(
            value, {}, Modifier.fillMaxWidth(),
            readOnly = true,
            singleLine = true,
            label = { Text(label) },
            trailingIcon = { AppIcon(icon, null) },
        )
        Box(
            Modifier.matchParentSize().semantics { contentDescription = "$label: $value" }
                .clickable(role = Role.Button, onClickLabel = "Cambiar", onClick = onClick),
        )
    }
}

@Composable
fun <T> Choice(
    label: String,
    value: T,
    options: List<T>,
    text: (T) -> String,
    modifier: Modifier = Modifier.fillMaxWidth(),
    onChange: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        PickerField(label, text(value), R.drawable.ic_dropdown, Modifier.fillMaxWidth()) { open = true }
        DropdownMenu(open, { open = false }) {
            options.forEach {
                DropdownMenuItem({ Text(text(it)) }, onClick = {
                    open = false
                    onChange(it)
                })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateField(
    label: String,
    value: LocalDate?,
    modifier: Modifier = Modifier.fillMaxWidth(),
    max: LocalDate = LocalDate.MAX,
    onChange: (LocalDate) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    PickerField(label, value?.pretty().orEmpty(), R.drawable.ic_event, modifier) { open = true }
    if (open) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = value?.let { it.toEpochDay() * DAY_MS },
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis / DAY_MS <= max.toEpochDay()
            },
        )
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton({
                    open = false
                    state.selectedDateMillis?.let { onChange(LocalDate.ofEpochDay(it / DAY_MS)) }
                }) { Text("Aceptar") }
            },
            dismissButton = { TextButton({ open = false }) { Text("Cancelar") } },
        ) { DatePicker(state) }
    }
}

@Composable
fun SwitchRow(text: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked, onChange)
    }
}

/** Tarjeta con título, texto a la derecha y detalle debajo. */
@Composable
fun ItemCard(
    title: String,
    end: String,
    detail: String,
    modifier: Modifier = Modifier,
    urgent: Boolean = false,
    selected: Boolean = false,
    extra: (@Composable () -> Unit)? = null,
    actions: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    OutlinedCard(
        onClick, modifier.fillMaxWidth(),
        colors = CardDefaults.outlinedCardColors(if (selected) colors.secondaryContainer else colors.surfaceContainerLow),
        border = BorderStroke(1.dp, if (selected) colors.primary else colors.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Text(
                    end,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (urgent) MaterialTheme.colorScheme.error else Color.Unspecified,
                )
            }
            if (detail.isNotEmpty()) {
                Text(
                    detail,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            extra?.invoke()
            actions?.invoke()
        }
    }
}

/** Tarjeta sin acción, con el mismo borde que [ItemCard]. */
@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = OutlinedCard(
    modifier,
    colors = CardDefaults.outlinedCardColors(MaterialTheme.colorScheme.surfaceContainerLow),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    content = content,
)

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) = Row(modifier.padding(top = 8.dp)) {
    Text("> ", Modifier.clearAndSetSemantics {}, MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleLarge)
    Text(text, style = MaterialTheme.typography.titleLarge)
}

@Composable
fun Empty(text: String) = Text(
    text,
    Modifier.fillMaxWidth().padding(vertical = 4.dp),
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)
