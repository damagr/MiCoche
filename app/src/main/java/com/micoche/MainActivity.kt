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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel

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
            "Vehículos: ${it.vehicles.size}. Repostajes: ${it.refuels.size}. Sustituirá todo lo que hay ahora en la app.",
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

private val Tab.label
    get() = when (this) {
        Tab.HOME -> "Inicio"
        Tab.REFUELS -> "Repostajes"
        Tab.SERVICES -> "Taller"
        Tab.STATS -> "Estadísticas"
        Tab.STATIONS -> "Gasolineras"
    }

private val Tab.icon
    @DrawableRes get() = when (this) {
        Tab.HOME -> R.drawable.ic_home
        Tab.REFUELS -> R.drawable.ic_fuel
        Tab.SERVICES -> R.drawable.ic_service
        Tab.STATS -> R.drawable.ic_stats
        Tab.STATIONS -> R.drawable.ic_place
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Tabs(vm: CarViewModel, all: Garage, garage: Garage, workshop: Workshop) {
    BackHandler(vm.tab != Tab.HOME) { vm.tab = Tab.HOME }
    Scaffold(
        topBar = { 
            TopAppBar(
                title = { VehicleMenu(vm, all, garage.vehicles.first()) },
                actions = { TextButton({ vm.screen = Screen.Data }) { Text("Datos") } },
            )
        },
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach {
                    NavigationBarItem(
                        vm.tab == it, { vm.tab = it },
                        icon = { AppIcon(it.icon, null) },
                        label = { Text(it.label, maxLines = 1) },
                    )
                }
            }
        },
        floatingActionButton = {
            if (vm.tab == Tab.HOME || vm.tab == Tab.REFUELS) {
                FloatingActionButton({ vm.screen = Screen.EditRefuel(null) }) {
                    AppIcon(R.drawable.ic_add, "Nuevo repostaje")
                }
            }
        },
    ) { insets ->
        // El hueco de abajo deja ver el último elemento por encima del botón flotante.
        val padding = PaddingValues(16.dp, insets.calculateTopPadding() + 8.dp, 16.dp, insets.calculateBottomPadding() + 88.dp)
        when (vm.tab) {
            Tab.HOME -> HomeScreen(vm, garage, padding) { vm.screen = it }
            Tab.REFUELS -> RefuelRoad(garage, padding) { vm.screen = Screen.EditRefuel(it) }
            Tab.SERVICES -> ServiceList(garage, padding, workshop, vm.selection, { vm.selection = it }) { vm.screen = it }
            Tab.STATS -> StatsScreen(garage, padding)
            Tab.STATIONS -> StationsScreen(vm, garage.vehicles.first().fuel, padding)
        }
    }
}

@Composable
private fun VehicleMenu(vm: CarViewModel, all: Garage, vehicle: Vehicle) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton({ open = true }) {
            Text(vehicle.name, style = MaterialTheme.typography.titleLarge, maxLines = 1)
            AppIcon(R.drawable.ic_dropdown, "Cambiar de vehículo")
        }
        DropdownMenu(open, { open = false }) {
            fun close(action: () -> Unit) = {
                open = false
                action()
            }
            all.vehicles.forEach { DropdownMenuItem({ Text(it.name) }, close { vm.select(it.id) }) }
            HorizontalDivider()
            DropdownMenuItem({ Text("Editar ${vehicle.name}") }, close { vm.screen = Screen.EditVehicle(vehicle) })
            DropdownMenuItem({ Text("Añadir vehículo") }, close { vm.screen = Screen.EditVehicle(null) })
        }
    }
}
