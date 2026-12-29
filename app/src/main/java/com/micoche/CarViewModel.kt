package com.micoche

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class Tab { HOME, REFUELS }

sealed interface Screen {
    data object Tabs : Screen
    /** null para uno nuevo. */
    data class EditVehicle(val vehicle: Vehicle?) : Screen
    data class EditRefuel(val refuel: Refuel?) : Screen
}

class CarViewModel(app: Application) : AndroidViewModel(app) {
    private val dao = CarDatabase.get(app).dao()
    private val prefs = app.getSharedPreferences("ajustes", Context.MODE_PRIVATE)

    /** null mientras se carga. */
    val garage = dao.garage().stateIn(viewModelScope, SharingStarted.Eagerly, null)

    var tab by mutableStateOf(Tab.HOME)
    var screen by mutableStateOf<Screen>(Screen.Tabs)

    private var vehicleId by mutableLongStateOf(prefs.getLong("vehicle", 0))

    fun current(garage: Garage) = garage.vehicles.find { it.id == vehicleId } ?: garage.vehicles.firstOrNull()

    fun select(id: Long) {
        vehicleId = id
        prefs.edit { putLong("vehicle", id) }
    }

    /** Guarda o borra y vuelve a las pestañas. */
    private fun change(action: suspend () -> Unit) {
        screen = Screen.Tabs
        viewModelScope.launch { action() }
    }

    fun save(vehicle: Vehicle) = change {
        val id = dao.save(vehicle)
        if (vehicle.id == 0L) select(id)
    }

    fun delete(vehicle: Vehicle) = change { dao.delete(vehicle) }
    fun save(refuel: Refuel) = change { dao.save(refuel) }
    fun delete(refuel: Refuel) = change { dao.delete(refuel) }
}
