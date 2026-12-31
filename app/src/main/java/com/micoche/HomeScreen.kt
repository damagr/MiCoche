package com.micoche

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.LocalDate

@Composable
fun HomeScreen(vm: CarViewModel, garage: Garage, padding: PaddingValues, open: (Screen) -> Unit) {
    val today = LocalDate.now()
    val vehicle = garage.vehicles.first()
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(
            { open(Screen.EditVehicle(vehicle)) },
            Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
        ) {
            Column(Modifier.padding(20.dp)) {
                Text(garage.km?.let { km(it) } ?: "Sin kilómetros", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary)
                Text(
                    listOf(vehicle.make, vehicle.model, vehicle.year?.toString().orEmpty(), vehicle.plate)
                        .filter { it.isNotEmpty() }.joinToString(" · ").ifEmpty { vehicle.fuel.label },
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
        vm.updateState?.let { state ->
            ItemCard(
                "MiCoche ${state.update.version}",
                if (state.downloading) "Descargando…" else "Actualizar",
                if (state.failed) "No se ha podido descargar. Toca para reintentarlo." else "Hay una versión nueva.",
            ) { if (!state.downloading) vm.installUpdate() }
        }
        if (Energy.FUEL in vehicle.energies) {
            Button({ open(Screen.EditRefuel(null, camera = true)) }, Modifier.fillMaxWidth()) {
                AppIcon(R.drawable.ic_camera, null)
                Text("Repostar con fotos", Modifier.padding(start = 8.dp))
            }
        }
        if (Energy.ELECTRICITY in vehicle.energies) {
            Button({ open(Screen.EditRefuel(null, RefuelDraft(fuel = Fuel.ELECTRIC))) }, Modifier.fillMaxWidth()) {
                AppIcon(R.drawable.ic_bolt, null)
                Text("Apuntar recarga", Modifier.padding(start = 8.dp))
            }
        }
        val deadlines = garage.deadlines.filter { it.urgency(today) != Urgency.OK || it.paymentSoon(today) != null }
        val services = nextServices(garage, today).filter { it.urgency != Urgency.OK }
        if (deadlines.isNotEmpty() || services.isNotEmpty()) {
            SectionTitle("Pendiente")
            deadlines.forEach { DeadlineCard(it, today) { open(Screen.EditDeadline(it)) } }
            services.forEach { NextServiceCard(it, garage.km, today) { open(Screen.EditPlan(it.plan)) } }
        }
        ParkingCard(vm, vehicle, garage.parkings.firstOrNull())
        garage.refuels.lastOrNull()?.let {
            SectionTitle(if (it.fuel.energy == Energy.FUEL) "Último repostaje" else "Última recarga")
            ItemCard(it.date.pretty(), euros(it.cents), it.summary()) { open(Screen.EditRefuel(it)) }
        }
    }
}
