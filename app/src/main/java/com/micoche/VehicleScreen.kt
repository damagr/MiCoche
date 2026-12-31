package com.micoche

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
fun VehicleForm(vehicle: Vehicle?, currentKm: Int?, workshop: Workshop, onBack: () -> Unit, onSave: (Vehicle) -> Unit, onDelete: (Vehicle) -> Unit) {
    val initial = vehicle ?: Vehicle()
    var name by rememberSaveable { mutableStateOf(initial.name) }
    var make by rememberSaveable { mutableStateOf(initial.make) }
    var model by rememberSaveable { mutableStateOf(initial.model) }
    var year by rememberSaveable { mutableStateOf(initial.year?.toString().orEmpty()) }
    var plate by rememberSaveable { mutableStateOf(initial.plate) }
    var tank by rememberSaveable { mutableStateOf(initial.tankMl?.let { scaledText(it, 3) }.orEmpty()) }
    var fuel by rememberSaveable { mutableStateOf(initial.fuel) }
    var motor by rememberSaveable { mutableStateOf(initial.motor) }
    var battery by rememberSaveable { mutableStateOf(initial.batteryWh?.let { scaledText(it, 3) }.orEmpty()) }
    val energies = motor.fuels.map { it.energy }

    var km by rememberSaveable { mutableStateOf(initial.initialKm?.toString().orEmpty()) }
    var type by rememberSaveable { mutableStateOf(initial.type) }
    var color by rememberSaveable { mutableStateOf(initial.color) }

    var look by rememberSaveable { mutableStateOf(initial.look) }
    val edited = initial.copy(make = make.trim(), model = model.trim(), year = year.toIntOrNull(), type = type, color = color, look = look)

    SubScreen(
        if (vehicle == null) "Nuevo vehículo" else "Editar vehículo",
        onBack,
        onSave = {
            onSave(
                initial.copy(
                    name = name.trim(), make = make.trim(), model = model.trim(), year = year.toIntOrNull(),
                    plate = plate.trim().uppercase(), fuel = fuel, plugIn = motor == Motor.PLUG_IN,
                    tankMl = parseScaled(tank, 3).takeIf { Energy.FUEL in energies },
                    batteryWh = parseScaled(battery, 3).takeIf { Energy.ELECTRICITY in energies }, color = color, type = type,
                    initialKm = km.toIntOrNull(), look = look,
                ),
            )
        },
        canSave = name.isNotBlank() && (km.isBlank() || km.toIntOrNull() != null),
        onDelete = vehicle?.let { { onDelete(it) } },
        deleteMessage = "Se borrarán también sus repostajes, recargas, mantenimientos y avisos. No se puede deshacer.",
    ) {
        LookPicker(workshop, edited) { look = it }
        Choice("Tipo", type, VehicleType.entries, VehicleType::label) {
            type = it
            look = null // era para el coche de antes
        }
        Choice("Motor", motor, Motor.entries, Motor::label) {
            motor = it
            if (fuel !in it.fuels || it == Motor.GAS || fuel.energy == Energy.ELECTRICITY) fuel = it.fuels.first()
        }
        if (Energy.FUEL in energies && motor != Motor.GAS) {
            Choice("Combustible", fuel, motor.fuels.filter { it.energy == Energy.FUEL }, Fuel::label) { fuel = it }
        }
        Field("Nombre", name, { name = it })
        Field("Marca", make, {
            make = it
            look = null
        })
        Field("Modelo", model, {
            model = it
            look = null
        })
        Field("Año", year, { year = it }, keyboard = KeyboardType.Number)
        Field(
            "Kilómetros iniciales", km, { km = it }, keyboard = KeyboardType.Number, suffix = "km",
            support = "Los que tenía al empezar a usar MiCoche." + currentKm?.let { " Ahora tiene ${km(it)}." }.orEmpty(),
            isError = km.isNotBlank() && km.toIntOrNull() == null,
        )
        Field("Matrícula", plate, { plate = it })
        if (Energy.FUEL in energies) Field("Depósito", tank, { tank = it }, keyboard = KeyboardType.Decimal, suffix = "L")
        if (Energy.ELECTRICITY in energies) Field("Batería", battery, { battery = it }, keyboard = KeyboardType.Decimal, suffix = "kWh")
        Choice("Color", color, CarColor.entries, CarColor::label) { color = it }
    }
}

/** Formulario para pedir un modelo, con los requisitos que debe cumplir. */
private const val REQUEST_CAR_URL = "https://github.com/damagr/MiCoche/issues/new?template=pedir-coche.yml"

/** Cómo se verá en el taller y los modelos entre los que elegir. */
@Composable
private fun LookPicker(workshop: Workshop, vehicle: Vehicle, onPick: (String?) -> Unit) {
    val context = LocalContext.current
    // Mientras se escribe no se busca con cada letra.
    val settled by produceState(vehicle, vehicle) {
        delay(400)
        value = vehicle
    }
    val models by produceState(emptyList<CatalogModel>()) {
        value = withContext(Dispatchers.IO) { workshop.catalog.saved() }
        value = workshop.catalog.models()
    }
    val matching = models.match(vehicle)?.id ?: vehicle.type.file
    val shown = models.shownFor(vehicle)?.id ?: vehicle.generic()
    val pick = { key: String -> onPick(key.takeIf { it != matching }) }

    WorkshopView(workshop, settled, "", null, Modifier.fillMaxWidth().height(210.dp).clip(MaterialTheme.shapes.medium))
    val gallery = models.gallery(vehicle)
    if (gallery.isEmpty()) return
    Text("Elige cómo se ve en el taller", style = MaterialTheme.typography.titleSmall)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(gallery, key = { it.id }) { model ->
            val image by produceState<Bitmap?>(null, model) { value = workshop.catalog.thumbnail(model) }
            val years = if (model.to == Int.MAX_VALUE) "desde ${model.from}" else "${model.from}–${model.to}"
            LookCard(image, model.car, years, shown == model.id) { pick(model.id) }
        }
        item(key = vehicle.type.file) {
            val image by produceState<Bitmap?>(null, vehicle.type) {
                value = withContext(Dispatchers.IO) {
                    context.assets.open("taller/miniaturas/${vehicle.type.file}.webp").use(BitmapFactory::decodeStream)
                }
            }
            LookCard(image, vehicle.type.label, "sin marca", shown == vehicle.type.file) { pick(vehicle.type.file) }
        }
    }
    TextButton({
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(REQUEST_CAR_URL))) }
    }) { Text("¿No está tu coche? Pídelo en GitHub") }
}

@Composable
private fun LookCard(image: Bitmap?, title: String, detail: String, selected: Boolean, onClick: () -> Unit) {
    val border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    Column(
        Modifier.width(136.dp).clip(MaterialTheme.shapes.medium).border(border, MaterialTheme.shapes.medium)
            .selectable(selected, role = Role.RadioButton, onClick = onClick),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1.6f).background(Garage3d)) {
            image?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        }
        Column(Modifier.padding(8.dp)) {
            Text(title, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}
