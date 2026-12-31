package com.micoche

import android.Manifest
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        scheduleReminders(this)
        setContent {
            AppTheme {
                Surface(Modifier.fillMaxSize()) { App(viewModel()) }
            }
        }
    }
}

@Composable
private fun App(vm: CarViewModel) {
    val all = vm.garage.collectAsState().value ?: return
    val vehicle = vm.current(all)
    val garage = remember(all, vehicle) { vehicle?.let(all::only) }
    val context = LocalContext.current
    val workshop = rememberWorkshop()
    val permission = rememberLauncherForActivityResult(RequestPermission()) { granted ->
        if (!granted) vm.message = "Sin el permiso de notificaciones solo verás los avisos al abrir la app."
    }
    fun askToNotify() {
        if (!canNotify(context)) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    val back = { vm.screen = Screen.Tabs }

    when (val screen = vm.screen) {
        is Screen.EditVehicle -> VehicleForm(screen.vehicle, screen.vehicle?.let { all.only(it).km }, workshop, back, vm::save, vm::delete)
        is Screen.EditRefuel ->
            if (garage != null) RefuelForm(screen.refuel, screen.draft, screen.camera, garage.vehicles.first(), garage.refuels, back, vm::save, vm::delete)
        is Screen.EditService ->
            if (garage != null) ServiceForm(screen.service, garage, back, vm::save, vm::delete)
        is Screen.EditPlan ->
            if (garage != null) PlanForm(screen.plan, garage, back, { vm.save(it); askToNotify() }, vm::delete)
        is Screen.EditDeadline -> if (garage != null) {
            // Al renovar se abre el mismo formulario con otra fecha: hay que empezarlo de nuevo.
            key(screen) {
                DeadlineForm(
                    screen.deadline, garage, back, { vm.save(it); askToNotify() }, vm::delete, { vm.renew(it, garage) },
                )
            }
        }
        Screen.Data -> DataScreen(vm, garage != null, back)
        is Screen.ImportFuelio -> FuelioPreview(screen.export, back) { vm.importFuelio(screen.export, it) }
        Screen.Tabs -> if (garage == null) Welcome(vm) else Tabs(vm, all, garage, workshop)
    }

    vm.message?.let {
        AlertDialog(
            onDismissRequest = { vm.message = null },
            text = { Text(it) },
            confirmButton = { TextButton({ vm.message = null }) { Text("Aceptar") } },
        )
    }
    vm.pendingRestore?.let {
        Confirm(
            "¿Restaurar la copia?",
            "Vehículos: ${it.vehicles.size}. Repostajes y recargas: ${it.refuels.size}. Sustituirá todo lo que hay ahora en la app.",
            "Restaurar",
            { vm.pendingRestore = null },
        ) { vm.restore(it) }
    }
}

@Composable
private fun Welcome(vm: CarViewModel) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        Alignment.CenterHorizontally,
    ) {
        Text("MiCoche", style = MaterialTheme.typography.displaySmall)
        Text("Añade tu vehículo para empezar.", style = MaterialTheme.typography.bodyLarge)
        Button({ vm.screen = Screen.EditVehicle(null) }) { Text("Añadir vehículo") }
        TextButton({ vm.screen = Screen.Data }) { Text("Importar de Fuelio o restaurar una copia") }
    }
}

/** Las gasolineras no le sirven a un eléctrico. */
private fun tabs(vehicle: Vehicle) = Tab.entries.filter { it != Tab.STATIONS || Energy.FUEL in vehicle.energies }

private fun Tab.label(vehicle: Vehicle) =
    when (this) {
        Tab.HOME -> "Inicio"
        Tab.REFUELS -> if (Energy.FUEL in vehicle.energies) "Repostajes" else "Recargas"
        Tab.SERVICES -> "Taller"
        Tab.STATS -> "Estadísticas"
        Tab.STATIONS -> "Gasolineras"
    }

@DrawableRes
private fun Tab.icon(vehicle: Vehicle) =
    when (this) {
        Tab.HOME -> R.drawable.ic_home
        Tab.REFUELS -> if (Energy.FUEL in vehicle.energies) R.drawable.ic_fuel else R.drawable.ic_bolt
        Tab.SERVICES -> R.drawable.ic_service
        Tab.STATS -> R.drawable.ic_stats
        Tab.STATIONS -> R.drawable.ic_place
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Tabs(vm: CarViewModel, all: Garage, garage: Garage, workshop: Workshop) {
    val vehicle = garage.vehicles.first()
    val tabs = tabs(vehicle)
    // Al cambiar a un eléctrico, la pestaña que estaba abierta puede no existir.
    val tab = vm.tab.takeIf { it in tabs } ?: Tab.HOME
    BackHandler(tab != Tab.HOME) { vm.tab = Tab.HOME }
    Scaffold(
        topBar = { 
            TopAppBar(
                title = { VehicleMenu(vm, all, vehicle) },
                actions = { TextButton({ vm.screen = Screen.Data }) { Text("Datos") } },
            )
        },
        bottomBar = {
            NavigationBar {
                tabs.forEach {
                    NavigationBarItem(
                        tab == it, { vm.tab = it },
                        icon = { AppIcon(it.icon(vehicle), null) },
                        label = { Text(it.label(vehicle), maxLines = 1) },
                    )
                }
            }
        },
        floatingActionButton = {
            if (tab == Tab.HOME || tab == Tab.REFUELS) {
                FloatingActionButton({ vm.screen = Screen.EditRefuel(null) }) {
                    AppIcon(
                        R.drawable.ic_add,
                        when (vehicle.energies.singleOrNull()) {
                            Energy.FUEL -> "Nuevo repostaje"
                            Energy.ELECTRICITY -> "Nueva recarga"
                            null -> "Nuevo repostaje o recarga"
                        },
                    )
                }
            }
        },
    ) { insets ->
        // El hueco de abajo deja ver el último elemento por encima del botón flotante.
        val padding = PaddingValues(16.dp, insets.calculateTopPadding() + 8.dp, 16.dp, insets.calculateBottomPadding() + 88.dp)
        when (tab) {
            Tab.HOME -> HomeScreen(vm, garage, padding) { vm.screen = it }
            Tab.REFUELS -> RefuelRoad(garage, padding) { vm.screen = Screen.EditRefuel(it) }
            Tab.SERVICES -> ServiceList(garage, padding, workshop, vm.selection, { vm.selection = it }) { vm.screen = it }
            Tab.STATS -> StatsScreen(garage, padding)
            Tab.STATIONS -> StationsScreen(vm, vehicle.fuel, padding)
        }
    }
}

@Composable
private fun VehicleMenu(vm: CarViewModel, all: Garage, vehicle: Vehicle) {
    var open by rememberSaveable { mutableStateOf(false) }
    Row(
        Modifier.clickable(onClickLabel = "Cambiar de vehículo", role = Role.Button) { open = true }.heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            vehicle.name, Modifier.weight(1f, fill = false),
            style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        AppIcon(R.drawable.ic_dropdown, null)
    }
    if (open) VehicleSheet(vm, all, vehicle) { open = false }
}

/** Panel para cambiar de vehículo, editar el que está en uso o añadir otro. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VehicleSheet(vm: CarViewModel, all: Garage, vehicle: Vehicle, onDismiss: () -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    // Se cierra con su animación y después actúa.
    fun close(action: () -> Unit): () -> Unit = {
        scope.launch { state.hide() }.invokeOnCompletion {
            onDismiss()
            action()
        }
    }
    ModalBottomSheet(onDismiss, sheetState = state, containerColor = MaterialTheme.colorScheme.surface) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
            Arrangement.spacedBy(16.dp),
        ) {
            Text("Tus vehículos", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
            Panel(Modifier.fillMaxWidth()) {
                all.vehicles.forEach {
                    val active = it.id == vehicle.id
                    val car = listOf(it.make, it.model).filter(String::isNotBlank).joinToString(" ")
                    SheetRow(
                        it.name, listOf(if (active) "En uso" else "", car).filter(String::isNotEmpty).joinToString(" · "),
                        Modifier.selectable(active, role = Role.RadioButton, onClick = close { vm.select(it.id) }),
                    ) { RadioButton(active, null) }
                }
            }
            Panel(Modifier.fillMaxWidth()) {
                SheetRow(
                    "Editar ${vehicle.name}", "",
                    Modifier.clickable(role = Role.Button, onClick = close { vm.screen = Screen.EditVehicle(vehicle) }),
                ) { IconTile(R.drawable.ic_edit) }
                SheetRow(
                    "Añadir vehículo", "",
                    Modifier.clickable(role = Role.Button, onClick = close { vm.screen = Screen.EditVehicle(null) }),
                ) { IconTile(R.drawable.ic_add) }
            }
        }
    }
}

@Composable
private fun SheetRow(title: String, detail: String, action: Modifier, leading: @Composable () -> Unit) = Row(
    Modifier.fillMaxWidth().then(action).heightIn(min = 64.dp).padding(horizontal = 14.dp, vertical = 8.dp),
    Arrangement.spacedBy(14.dp),
    Alignment.CenterVertically,
) {
    leading()
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (detail.isNotEmpty()) {
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Icono sobre un recuadro de color. */
@Composable
private fun IconTile(@DrawableRes icon: Int) = Box(
    Modifier.size(44.dp).background(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.shapes.medium),
    Alignment.Center,
) { AppIcon(icon, null) }
