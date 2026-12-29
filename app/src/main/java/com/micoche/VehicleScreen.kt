package com.micoche

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.KeyboardType

@Composable
fun VehicleForm(vehicle: Vehicle?, currentKm: Int?, onBack: () -> Unit, onSave: (Vehicle) -> Unit, onDelete: (Vehicle) -> Unit) {
    val initial = vehicle ?: Vehicle()
    var name by rememberSaveable { mutableStateOf(initial.name) }
    var make by rememberSaveable { mutableStateOf(initial.make) }
    var model by rememberSaveable { mutableStateOf(initial.model) }
    var year by rememberSaveable { mutableStateOf(initial.year?.toString().orEmpty()) }
    var plate by rememberSaveable { mutableStateOf(initial.plate) }
    var tank by rememberSaveable { mutableStateOf(initial.tankMl?.let { scaledText(it, 3) }.orEmpty()) }
    var fuel by rememberSaveable { mutableStateOf(initial.fuel) }

    var km by rememberSaveable { mutableStateOf(initial.initialKm?.toString().orEmpty()) }
    var type by rememberSaveable { mutableStateOf(initial.type) }
    var color by rememberSaveable { mutableStateOf(initial.color) }

    SubScreen(
        if (vehicle == null) "Nuevo vehículo" else "Editar vehículo",
        onBack,
        onSave = {
            onSave(
                initial.copy(
                    name = name.trim(), make = make.trim(), model = model.trim(), year = year.toIntOrNull(),
                    plate = plate.trim().uppercase(), tankMl = parseScaled(tank, 3), fuel = fuel, color = color, type = type,
                    initialKm = km.toIntOrNull(),
                ),
            )
        },
        canSave = name.isNotBlank() && (km.isBlank() || km.toIntOrNull() != null),
        onDelete = vehicle?.let { { onDelete(it) } },
        deleteMessage = "Se borrarán también sus repostajes, mantenimientos y avisos. No se puede deshacer.",
    ) {
        Choice("Tipo", type, VehicleType.entries, VehicleType::label) { type = it }
        Field("Nombre", name, { name = it })
        Field("Marca", make, { make = it })
        Field("Modelo", model, { model = it })
        Field("Año", year, { year = it }, keyboard = KeyboardType.Number)
        Field(
            "Kilómetros iniciales", km, { km = it }, keyboard = KeyboardType.Number, suffix = "km",
            support = "Los que tenía al empezar a usar MiCoche." + currentKm?.let { " Ahora tiene ${km(it)}." }.orEmpty(),
            isError = km.isNotBlank() && km.toIntOrNull() == null,
        )
        Field("Matrícula", plate, { plate = it })
        Field("Depósito", tank, { tank = it }, keyboard = KeyboardType.Decimal, suffix = "L")
        Choice("Combustible", fuel, Fuel.entries, Fuel::label) { fuel = it }
        Choice("Color", color, CarColor.entries, CarColor::label) { color = it }
    }
}
