package com.micoche

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.time.format.DateTimeFormatter

private val MOMENT = DateTimeFormatter.ofPattern("EEEE d MMM, HH:mm", SPAIN)

@Composable
fun ParkingCard(vm: CarViewModel, vehicle: Vehicle, parking: Parking?) {
    val context = LocalContext.current
    var note by remember { mutableStateOf<String?>(null) }
    val park = rememberLocationRequest { granted ->
        if (granted) vm.park(vehicle.id) else vm.message = "Hace falta el permiso de ubicación para guardar dónde aparcas."
    }
    val searching = vm.accuracy?.let { "Afinando, espera junto al coche… ±$it m" } ?: "Buscando la ubicación…"
    Panel(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Aparcamiento", style = MaterialTheme.typography.titleMedium)
            if (parking == null) {
                OutlinedButton(park, Modifier.fillMaxWidth(), enabled = !vm.locating) {
                    Text(if (vm.locating) searching else "He aparcado aquí")
                }
            } else {
                Text(
                    listOf(parking.at.format(MOMENT), parking.note).filter { it.isNotEmpty() }.joinToString("\n"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button({
                    if (!openMap(context, parking.latitude, parking.longitude, vehicle.name)) vm.message = NO_MAPS
                }, Modifier.fillMaxWidth()) { Text("Volver al coche") }
                Row {
                    TextButton(park, enabled = !vm.locating) { Text(if (vm.locating) searching else "Actualizar") }
                    TextButton({ note = parking.note }) { Text("Nota") }
                    TextButton({ vm.delete(parking) }) { Text("Borrar") }
                }
            }
        }
    }
    note?.let { text ->
        AlertDialog(
            onDismissRequest = { note = null },
            title = { Text("Nota") },
            text = { Field("Planta, plaza, calle…", text, { note = it }) },
            confirmButton = {
                TextButton({
                    parking?.let { vm.save(it.copy(note = text.trim())) }
                    note = null
                }) { Text("Guardar") }
            },
            dismissButton = { TextButton({ note = null }) { Text("Cancelar") } },
        )
    }
}
