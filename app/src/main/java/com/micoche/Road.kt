package com.micoche

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.graphics.toColorInt
import kotlin.math.atan2
import kotlin.math.min
import kotlin.math.roundToInt

private val LANE = 84.dp
private val ROAD = 24.dp

/**
 * Curva de la carretera en la fila [index], de alto [height]. Entra y sale por el centro, siempre con la
 * misma inclinación, para que empalme con las filas de al lado aunque midan distinto.
 */
private class Bend(index: Int, private val height: Float, density: Density) {
    private val middle = with(density) { 38.dp.toPx() }
    private val reach = min(height / 3, with(density) { 40.dp.toPx() })
    private val side = middle + (if (index % 2 == 0) SLOPE else -SLOPE) * reach

    fun path() = Path().apply {
        moveTo(middle, 0f)
        cubicTo(side, reach, side, height - reach, middle, height)
    }

    fun at(t: Float): Offset {
        val u = 1 - t
        val ends = u * u * u + t * t * t
        return Offset(
            ends * middle + (1 - ends) * side,
            3 * u * u * t * reach + 3 * u * t * t * (height - reach) + t * t * t * height,
        )
    }

    /** Grados que se desvía de la vertical la carretera en [t]. */
    fun angle(t: Float): Float {
        val ahead = at((t - 0.02f).coerceAtLeast(0f))
        val behind = at((t + 0.02f).coerceAtMost(1f))
        return Math.toDegrees(atan2(ahead.x - behind.x, behind.y - ahead.y).toDouble()).toFloat()
    }

    companion object {
        const val SLOPE = 0.7f
    }
}

private fun DrawScope.road(path: Path, asphalt: Color, edge: Color, line: Color) {
    drawPath(path, edge, style = Stroke(ROAD.toPx() + 3.dp.toPx()))
    drawPath(path, asphalt, style = Stroke(ROAD.toPx()))
    // Rayas enteras en cada fila, para que no se note el empalme.
    val length = PathMeasure().apply { setPath(path, false) }.length
    val dash = length / (length / 18.dp.toPx()).roundToInt().coerceAtLeast(1) / 2
    drawPath(path, line, style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash), dash / 2)))
}

/** El coche visto desde arriba, centrado en el origen y mirando hacia arriba. */
private fun DrawScope.car(paint: Color, type: VehicleType, angle: Float) = withTransform({ rotate(angle, Offset.Zero) }) {
    val wide = if (type == VehicleType.MOTORCYCLE) 6.dp.toPx() else 14.dp.toPx()
    val long = 26.dp.toPx()
    val glass = Color(0xFF171513)
    val lamp = Color(0xFFFFE9B0)
    fun part(color: Color, x: Float, y: Float, w: Float, h: Float, round: Float) =
        drawRoundRect(color, Offset(wide * (x - w / 2), long * (y - h / 2)), Size(wide * w, long * h), CornerRadius(wide * round))
    part(Color(0xFFF3EEE6), 0f, 0f, 1.16f, 1.08f, .36f) // borde claro, para que un coche oscuro se vea
    part(paint, 0f, 0f, 1f, 1f, .3f)
    if (type == VehicleType.MOTORCYCLE) {
        part(glass, 0f, .16f, .7f, .36f, .3f) // asiento
        part(glass, 0f, -.22f, 2.2f, .07f, .1f) // manillar
        part(lamp, 0f, -.44f, .6f, .1f, .2f)
    } else {
        part(glass, 0f, -.14f, .76f, .17f, .16f)
        part(glass, 0f, .3f, .7f, .1f, .1f)
        for (x in listOf(-.32f, .32f)) part(lamp, x, -.45f, .24f, .08f, .1f)
    }
}

/**
 * Dónde está el coche: en la primera parada con la lista arriba y en la última con la lista abajo.
 * null si aún no se ha medido nada.
 */
private fun DrawScope.carPlace(state: LazyListState, stops: Int): Pair<Offset, Float>? {
    val info = state.layoutInfo
    val items = info.visibleItemsInfo
    if (items.isEmpty()) return null
    // Filas, con decimales, que quedan por encima de cada borde de la zona visible.
    fun rowAt(y: Int): Float {
        val item = items.lastOrNull { it.offset <= y } ?: items.first()
        return item.index + ((y - item.offset).toFloat() / item.size).coerceIn(0f, 1f)
    }
    val top = rowAt(0)
    val travel = info.totalItemsCount - (rowAt(info.viewportEndOffset - info.afterContentPadding) - top)
    val position = if (travel > 0.01f) (top / travel).coerceIn(0f, 1f) * (stops - 1) else 0f
    val along = position + 0.5f // la parada está a mitad de la fila
    val item = items.find { it.index == along.toInt() } ?: return null
    val bend = Bend(item.index, item.size.toFloat(), this)
    val t = along - item.index
    return bend.at(t) + Offset(0f, (item.offset - info.viewportStartOffset).toFloat()) to bend.angle(t)
}

/** Los repostajes son las paradas de una carretera; el coche la recorre al deslizar. Lo más reciente, arriba. */
@Composable
fun RefuelRoad(garage: Garage, padding: PaddingValues, onOpen: (Refuel) -> Unit) {
    val vehicle = garage.vehicles.first()
    val refuels = remember(garage) { garage.refuels.asReversed() }
    val consumption = remember(garage) { consumptions(garage.refuels).associateBy { it.refuelId } }
    if (refuels.isEmpty()) {
        Box(Modifier.padding(padding)) { Empty(
            if (Energy.FUEL in vehicle.energies) "Aún no hay repostajes. Añade el primero con el botón +."
            else "Aún no hay recargas. Añade la primera con el botón +.",
        ) }
        return
    }
    val state = rememberLazyListState()
    val colors = MaterialTheme.colorScheme
    // Hacia abajo se vuelve al pasado: el coche da la vuelta.
    val turn by animateFloatAsState(if (state.lastScrolledForward && state.canScrollBackward) 180f else 0f, label = "giro")
    val asphalt = colors.surfaceContainerHighest
    val edge = colors.outlineVariant
    val line = colors.onSurfaceVariant
    val paint = Color(vehicle.color.hex.toColorInt())

    LazyColumn(
        Modifier.drawWithContent {
            drawContent()
            carPlace(state, refuels.size)?.let { (place, angle) ->
                translate(16.dp.toPx() + place.x, place.y) { car(paint, vehicle.type, angle + turn) }
            }
        },
        state,
        contentPadding = padding,
    ) {
        itemsIndexed(refuels, key = { _, refuel -> refuel.id }) { index, refuel ->
            // En un híbrido enchufable, la anterior de lo mismo: es desde donde se cuenta el consumo.
            val previous = refuels.subList(index + 1, refuels.size).find { it.fuel.energy == refuel.fuel.energy }
            Box(
                Modifier.fillMaxWidth().heightIn(min = 104.dp)
                    .drawBehind {
                        val bend = Bend(index, size.height, this)
                        // Por encima de la última parada sigue el camino que queda por hacer.
                        if (index == 0) translate(top = -size.height) { road(Bend(1, size.height, this).path(), asphalt, edge, line) }
                        road(bend.path(), asphalt, edge, line)
                        val stop = bend.at(0.5f)
                        drawCircle(colors.background, 8.dp.toPx(), stop)
                        drawCircle(colors.primary, 6.dp.toPx(), stop, style = if (refuel.full) Fill else Stroke(2.5.dp.toPx()))
                    }
                    .padding(start = LANE).clip(MaterialTheme.shapes.medium)
                    .clickable(onClickLabel = "Editar") { onOpen(refuel) },
                contentAlignment = Alignment.CenterStart,
            ) {
                Column(Modifier.padding(start = 8.dp, top = 12.dp, end = 8.dp, bottom = 12.dp)) {
                    if (index == 0 || refuels[index - 1].date.year != refuel.date.year) YearSign(refuel.date.year)
                    Row(Modifier.fillMaxWidth()) {
                        Text(
                            refuel.date.pretty(), Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
                        )
                        Text(euros(refuel.cents), style = MaterialTheme.typography.titleMedium, color = colors.primary)
                    }
                    Text(km(refuel.km), style = MaterialTheme.typography.titleLarge)
                    Text(
                        listOfNotNull(refuel.quantity(), refuel.unitPrice(), if (refuel.full) null else "parcial")
                            .joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    listOfNotNull(
                        previous?.let { refuel.km - it.km }?.takeIf { it > 0 }?.let { "+${km(it)}" },
                        consumption[refuel.id]?.let { consumptionText(it.per100, it.energy) },
                    ).takeIf { it.isNotEmpty() }?.let {
                        Text(it.joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    }
                    if (refuel.station.isNotEmpty()) {
                        Text(refuel.station, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                }
            }
        }
        item {
            Box(
                Modifier.fillMaxWidth().heightIn(min = 64.dp).drawBehind {
                    // La carretera acaba redondeada, siguiendo la inclinación con la que llega.
                    val bend = Bend(refuels.size, size.height, this)
                    withTransform({ rotate(bend.angle(0f), bend.at(0f)) }) {
                        for ((color, width) in listOf(edge to ROAD + 3.dp, asphalt to ROAD)) {
                            val round = Size(width.toPx(), width.toPx())
                            drawArc(color, 0f, 180f, true, bend.at(0f) - Offset(round.width / 2, round.height / 2), round)
                        }
                    }
                },
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    "Aquí empezó el viaje" + vehicle.initialKm?.let { ", con ${km(it)}" }.orEmpty(),
                    Modifier.padding(start = LANE + 8.dp),
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun YearSign(year: Int) = Surface(
    Modifier.padding(bottom = 6.dp), shape = MaterialTheme.shapes.small,
    color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
) { Text(year.toString(), Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.titleSmall) }
