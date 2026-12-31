package com.micoche

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val RADII = listOf(5, 10, 25)
private const val MAX_SHOWN = 100

@Composable
fun StationsScreen(vm: CarViewModel, carFuel: Fuel, padding: PaddingValues) {
    val context = LocalContext.current
    val state = vm.stations
    val locate = rememberLocationRequest { granted ->
        if (granted) vm.loadNearby() else vm.message = "Sin permiso de ubicación puedes elegir la provincia."
    }
    var fuel by rememberSaveable(carFuel) { mutableStateOf(carFuel) }
    var byPrice by rememberSaveable { mutableStateOf(true) }
    var radius by rememberSaveable { mutableIntStateOf(10) }
    val town = vm.town
    val onlyFavorites = state.search == StationSearch.FAVORITES
    LaunchedEffect(Unit) {
        if (state.list == null && !state.loading) {
            vm.reloadStations(canLocate(context))
        }
    }

    val shown = remember(state, fuel, byPrice, radius, town, vm.favorites) {
        val here = state.here
        val near = state.list?.stations.orEmpty().filter { fuel in it.prices }
            .map { it to here?.let { (lat, lon) -> distanceKm(lat, lon, it.latitude, it.longitude) } }
            .filter { (station, distance) ->
                if (onlyFavorites) station.id in vm.favorites
                else if (distance != null) distance <= radius
                else station.town.contains(town.trim(), ignoreCase = true)
            }
        val order = if (byPrice || here == null) {
            compareBy<Pair<Station, Double?>>({ it.first.prices[fuel] }, { it.second })
        } else {
            compareBy({ it.second }, { it.first.prices[fuel] })
        }
        near.sortedWith(order)
    }

    LazyColumn(contentPadding = padding, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(locate, Modifier.fillMaxWidth(), enabled = !state.loading) { Text("Buscar cerca de mí") }
                if (vm.favorites.isNotEmpty() || onlyFavorites) {
                    OutlinedButton(vm::loadFavorites, Modifier.fillMaxWidth(), enabled = !state.loading) {
                        AppIcon(R.drawable.ic_star, null)
                        Text("Mis favoritas (${vm.favorites.size})", Modifier.padding(start = 8.dp))
                    }
                }
                Choice(
                    "Provincia", state.province.takeIf { !onlyFavorites }, (1..PROVINCES.size).sortedBy { PROVINCES[it - 1].removePrefix("Á") },
                    { it?.let { code -> PROVINCES[code - 1] } ?: "Elegir" },
                ) { it?.let(vm::loadProvince) }
                if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (state.list != null) {
                    // Manda en el orden y en el precio grande; las tarjetas enseñan todos los demás.
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Fuel.entries.filter { it.energy == Energy.FUEL }.forEach { FilterChip(fuel == it, { fuel = it }, { Text(it.label) }) }
                    }
                    if (state.here != null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            RADII.forEach { FilterChip(radius == it, { radius = it }, { Text("$it km") }) }
                            FilterChip(!byPrice, { byPrice = !byPrice }, { Text("Más cercanas") })
                        }
                    } else if (!onlyFavorites) {
                        Field("Filtrar por municipio", town, vm::filterTown)
                    }
                    Text(
                        "${fuel.label} · datos del Ministerio, ${state.list.date}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (shown.isEmpty()) {
                        Empty(
                            if (onlyFavorites && vm.favorites.isEmpty()) "No tienes favoritas. Toca la estrella de una gasolinera para guardarla."
                            else "No hay gasolineras con ${fuel.label.lowercase()} con estos filtros.",
                        )
                    }
                }
            }
        }
        items(shown.take(MAX_SHOWN), key = { it.first.id }) { (station, distance) ->
            StationCard(
                station, fuel, distance, station.id in vm.favorites, { vm.toggleFavorite(station) },
                onMap = {
                    if (!openMap(context, station.latitude, station.longitude, station.name)) vm.message = NO_MAPS
                },
                onRefuel = {
                    vm.screen = Screen.EditRefuel(
                        null, RefuelDraft("${station.name}, ${station.town}", price = station.prices.getValue(fuel), fuel = fuel),
                    )
                },
            )
        }
        if (shown.size > MAX_SHOWN) item { Empty("Hay ${shown.size}: se muestran las $MAX_SHOWN primeras.") }
    }
}

const val NO_MAPS = "No hay ninguna aplicación de mapas instalada."

@Composable
private fun StationCard(
    station: Station,
    fuel: Fuel,
    distance: Double?,
    favorite: Boolean,
    onFavorite: () -> Unit,
    onMap: () -> Unit,
    onRefuel: () -> Unit,
) {
    Panel(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 4.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(station.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Text(pricePerLiter(station.prices.getValue(fuel)), style = MaterialTheme.typography.titleMedium)
            }
            val others = station.prices.filterKeys { it != fuel }
            if (others.isNotEmpty()) {
                Text(
                    others.entries.joinToString("\n") { (other, price) -> "${other.label}: ${pricePerLiter(price)}" },
                    Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium,
                )
            }
            Text(
                listOfNotNull(distance?.let { "${number(it, 1)} km en línea recta" }, "${station.address}, ${station.town}", station.hours)
                    .joinToString("\n"),
                Modifier.padding(top = 4.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onMap) { Text("Cómo llegar") }
                TextButton(onRefuel) { Text("Repostar aquí") }
                Spacer(Modifier.weight(1f))
                IconToggleButton(favorite, { onFavorite() }) {
                    AppIcon(
                        if (favorite) R.drawable.ic_star else R.drawable.ic_star_outline,
                        if (favorite) "Quitar de favoritas" else "Guardar en favoritas",
                    )
                }
            }
        }
    }
}
