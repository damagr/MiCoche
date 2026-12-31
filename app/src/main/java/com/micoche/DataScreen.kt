package com.micoche

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** Importar de Fuelio y copia de seguridad. */
@Composable
fun DataScreen(vm: CarViewModel, hasData: Boolean, onBack: () -> Unit) {
    // Los exploradores de archivos no se ponen de acuerdo en el tipo de un CSV: se admite cualquiera.
    val fuelio = rememberLauncherForActivityResult(OpenDocument()) { it?.let(vm::openFuelio) }
    val restore = rememberLauncherForActivityResult(OpenDocument()) { it?.let(vm::openBackup) }
    val export = rememberLauncherForActivityResult(CreateDocument("application/zip")) { it?.let(vm::exportBackup) }

    val context = LocalContext.current
    val models by produceState(emptyList<CatalogModel>()) { value = withContext(Dispatchers.IO) { Catalog(context).saved() } }

    SubScreen("Datos", onBack) {
        SectionTitle("Copia de seguridad")
        Text("Guarda todos tus vehículos, con las imágenes del historial, en un archivo que puedes llevar a otro móvil.")
        Button({ export.launch("micoche-${LocalDate.now()}.zip") }, Modifier.fillMaxWidth(), enabled = hasData) {
            Text("Exportar copia")
        }
        OutlinedButton({ restore.launch(arrayOf("*/*")) }, Modifier.fillMaxWidth()) { Text("Restaurar copia") }
        SectionTitle("Fuelio")
        Text("Elige el archivo CSV de tu vehículo. Si ya lo importaste, solo se añaden los repostajes nuevos.")
        OutlinedButton({ fuelio.launch(arrayOf("*/*")) }, Modifier.fillMaxWidth()) { Text("Importar de Fuelio") }
        SectionTitle("Créditos")
        Text(
            "Vehículos en 3D: " + (listOf("Generic passenger car pack, de Comrade1280", "125cc Naked Motorcycle, de drydoctoregg") +
                models.filter { it.author != "MiCoche" }.map { "${it.title}, de ${it.author}" }).joinToString("; ") +
                ". En Sketchfab, con licencia CC BY 4.0; simplificados y con otros materiales. Enlaces en github.com/damagr/MiCoche/tree/main/modelos",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun FuelioPreview(export: FuelioExport, onBack: () -> Unit, onImport: (Fuel) -> Unit) {
    var fuel by rememberSaveable { mutableStateOf(Fuel.G95) }
    val refuels = export.refuels
    SubScreen("Importar de Fuelio", onBack) {
        Text(export.vehicle.name, style = MaterialTheme.typography.headlineMedium)
        Text(
            listOf(export.vehicle.make, export.vehicle.model, export.vehicle.plate)
                .filter { it.isNotEmpty() }.joinToString(" · "),
        )
        Text("${refuels.size} repostajes", style = MaterialTheme.typography.titleLarge)
        if (refuels.isNotEmpty()) {
            Text("Del ${refuels.minOf { it.date }.pretty()} al ${refuels.maxOf { it.date }.pretty()}")
            Text("${liters(refuels.sumOf { it.ml })} · ${euros(refuels.sumOf { it.cents })}")
        }
        Choice("Combustible de estos repostajes", fuel, Fuel.entries.filter { it.energy == Energy.FUEL }, Fuel::label) { fuel = it }
        Button({ onImport(fuel) }, Modifier.fillMaxWidth()) { Text("Importar") }
    }
}
