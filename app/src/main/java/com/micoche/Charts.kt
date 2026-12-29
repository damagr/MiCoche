package com.micoche

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

/** [x] es la posición en el eje (días en las líneas, índice en las barras). */
data class ChartPoint(val x: Double, val value: Double, val label: String, val axis: String)

/** Entre 2 y 5 marcas redondas que abarcan todos los valores. */
fun niceTicks(min: Double, max: Double): List<Double> {
    val range = (max - min).takeIf { it > 0 } ?: abs(max).coerceAtLeast(1.0)
    val raw = range / 3
    val magnitude = 10.0.pow(floor(log10(raw)))
    val step = listOf(1.0, 2.0, 5.0, 10.0).first { it * magnitude >= raw * 0.999 } * magnitude
    val first = floor(min / step + 1e-9).toLong()
    val last = ceil(max / step - 1e-9).toLong().coerceAtLeast(first + 1)
    return (first..last).map { it * step }
}

/**
 * Gráfica de una sola serie. Al tocar o arrastrar, la cabecera muestra el dato elegido;
 * si no, el último.
 */
@Composable
fun ChartCard(title: String, points: List<ChartPoint>, bars: Boolean, format: (Double) -> String, axis: (Double) -> String) {
    var selected by remember(points) { mutableStateOf<Int?>(null) }
    val shown = points[selected ?: points.lastIndex]
    val colors = MaterialTheme.colorScheme
    val style = MaterialTheme.typography.labelSmall.copy(color = colors.onSurfaceVariant)
    val measurer = rememberTextMeasurer()
    val ticks = remember(points) { niceTicks(if (bars) 0.0 else points.minOf { it.value }, points.maxOf { it.value }) }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(format(shown.value), style = MaterialTheme.typography.headlineSmall)
            Text(shown.label, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)

            val tickLabels = remember(ticks, style) { ticks.map { measurer.measure(axis(it), style) } }
            val left = tickLabels.maxOf { it.size.width }.toFloat()
            fun xOf(point: ChartPoint, width: Float, gap: Float): Float {
                val start = left + gap
                if (bars) return start + (width - start) * (point.x.toFloat() + 0.5f) / points.size
                val from = points.first().x
                val span = (points.last().x - from).takeIf { it > 0 } ?: return (start + width) / 2
                // Margen para que los puntos de los extremos no se corten.
                return start + gap / 2 + (width - start - gap) * ((point.x - from) / span).toFloat()
            }
            Canvas(
                Modifier.fillMaxWidth().padding(top = 12.dp).height(170.dp)
                    .semantics { contentDescription = "Gráfica: $title. ${shown.label}: ${format(shown.value)}" }
                    .pointerInput(points) {
                        val gap = 8.dp.toPx()
                        fun pick(x: Float) {
                            selected = points.indices.minBy { abs(xOf(points[it], size.width.toFloat(), gap) - x) }
                        }
                        detectTapGestures { pick(it.x) }
                    }
                    .pointerInput(points) {
                        val gap = 8.dp.toPx()
                        detectHorizontalDragGestures { change, _ ->
                            selected = points.indices.minBy {
                                abs(xOf(points[it], size.width.toFloat(), gap) - change.position.x)
                            }
                        }
                    },
            ) {
                val gap = 8.dp.toPx()
                val textHeight = tickLabels.first().size.height
                val top = textHeight / 2f
                val bottom = size.height - textHeight - 6.dp.toPx()
                fun y(value: Double) = (bottom - (bottom - top) * ((value - ticks.first()) / (ticks.last() - ticks.first()))).toFloat()

                ticks.forEachIndexed { i, tick ->
                    drawLine(colors.outlineVariant, Offset(left + gap, y(tick)), Offset(size.width, y(tick)), 1.dp.toPx())
                    drawText(tickLabels[i], topLeft = Offset(left - tickLabels[i].size.width, y(tick) - textHeight / 2f))
                }

                if (bars) {
                    val slot = (size.width - left - gap) / points.size
                    val width = (slot - 2.dp.toPx()).coerceAtMost(24.dp.toPx())
                    points.forEachIndexed { i, point ->
                        if (point.value <= 0) return@forEachIndexed
                        val x = xOf(point, size.width, gap)
                        val radius = CornerRadius(4.dp.toPx())
                        val bar = RoundRect(
                            Rect(x - width / 2, y(point.value), x + width / 2, bottom), topLeft = radius, topRight = radius,
                        )
                        val faded = selected != null && selected != i
                        drawPath(Path().apply { addRoundRect(bar) }, colors.primary, alpha = if (faded) 0.45f else 1f)
                    }
                } else {
                    val line = Path()
                    points.forEachIndexed { i, point ->
                        val x = xOf(point, size.width, gap)
                        if (i == 0) line.moveTo(x, y(point.value)) else line.lineTo(x, y(point.value))
                    }
                    drawPath(line, colors.primary, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    val center = Offset(xOf(shown, size.width, gap), y(shown.value))
                    if (selected != null) {
                        drawLine(colors.outline, Offset(center.x, top), Offset(center.x, bottom), 1.dp.toPx())
                    }
                    drawCircle(colors.surfaceContainerHighest, 6.dp.toPx(), center)
                    drawCircle(colors.primary, 4.dp.toPx(), center)
                }

                // Etiquetas del eje, de derecha a izquierda, saltando las que no caben.
                var limit = Float.MAX_VALUE
                points.indices.reversed().filter { bars || it == 0 || points[it].axis != points[it - 1].axis }.forEach { i ->
                    val text = measurer.measure(points[i].axis, style)
                    val x = (xOf(points[i], size.width, gap) - text.size.width / 2f)
                        .coerceIn(left + gap, size.width - text.size.width)
                    if (x + text.size.width + gap <= limit) {
                        drawText(text, topLeft = Offset(x, size.height - textHeight))
                        limit = x
                    }
                }
            }
        }
    }
}
