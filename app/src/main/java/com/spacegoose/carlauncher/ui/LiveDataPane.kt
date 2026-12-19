package com.spacegoose.carlauncher.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.spacegoose.carlauncher.vehicle.SpeedUnit
import com.spacegoose.carlauncher.vehicle.obd.ObdHistory
import com.spacegoose.carlauncher.vehicle.obd.ObdMetric
import com.spacegoose.carlauncher.vehicle.obd.ObdReading
import com.spacegoose.carlauncher.vehicle.obd.ObdStatus
import com.spacegoose.carlauncher.vehicle.obd.Sample
import java.util.Locale

/** How each graph shows its metric: the unit conversion, the smallest range worth drawing, and the warning line. */
private data class GraphSpec(
    val metric: ObdMetric,
    val label: String,
    val unit: String,
    val convert: (Float) -> Float,
    val decimals: Int,
    val minSpan: Float,
    /** A line drawn across the graph where the value turns worrying, in the converted unit; null for none. */
    val warnAt: Float? = null,
    val warnAbove: Boolean = true,
)

private fun specs(imperial: Boolean): List<GraphSpec> {
    val temp: (Float) -> Float = if (imperial) { c -> c * 9f / 5f + 32f } else { c -> c }
    val tempUnit = if (imperial) "°F" else "°C"
    return listOf(
        GraphSpec(ObdMetric.RPM, "RPM", "", { it }, 0, 1000f),
        GraphSpec(ObdMetric.SPEED, "Speed", if (imperial) "mph" else "km/h", { if (imperial) it / 1.609344f else it }, 0, 20f),
        GraphSpec(ObdMetric.COOLANT, "Coolant", tempUnit, temp, 0, 10f, warnAt = temp(110f)),
        GraphSpec(ObdMetric.BATTERY, "Battery", "V", { it }, 1, 1f, warnAt = 12f, warnAbove = false),
        GraphSpec(ObdMetric.LOAD, "Engine load", "%", { it }, 0, 20f),
        GraphSpec(ObdMetric.THROTTLE, "Throttle", "%", { it }, 0, 20f),
        GraphSpec(ObdMetric.INTAKE, "Intake air", tempUnit, temp, 0, 10f),
        GraphSpec(ObdMetric.FUEL, "Fuel", "%", { it }, 0, 10f, warnAt = 10f, warnAbove = false),
    )
}

/**
 * The last five minutes of engine data as small line graphs, one per value, with the value now in large type.
 * Graphs for values this car doesn't report are left out.
 */
@Composable
fun LiveDataPane(history: ObdHistory, reading: ObdReading, status: ObdStatus, unit: SpeedUnit, modifier: Modifier = Modifier) {
    val imperial = unit == SpeedUnit.MPH
    val shown = specs(imperial).filter { history.samples(it.metric).isNotEmpty() || it.metric.read(reading) != null }
    if (shown.isEmpty()) {
        Box(modifier, contentAlignment = Alignment.Center) {
            Text(
                if (status == ObdStatus.CONNECTED) "Waiting for the first readings..." else status.message,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    BoxWithConstraints(modifier) {
        val columns = when {
            maxWidth > 900.dp -> 4
            maxWidth > 560.dp -> 3
            else -> 2
        }
        val rows = shown.chunked(columns)
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            rows.forEach { row ->
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { spec ->
                        Graph(spec, history.samples(spec.metric), spec.metric.read(reading), history.windowMillis, Modifier.weight(1f))
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            Text(
                "Last ${history.windowMillis / 60_000} minutes",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Graph(spec: GraphSpec, samples: List<Sample>, now: Float?, windowMillis: Long, modifier: Modifier) {
    val line = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    val warnColor = WarnAmberLine
    val nowText = now?.let { format(spec.convert(it), spec.decimals) } ?: "--"
    val warning = now != null && spec.warnAt != null &&
        (if (spec.warnAbove) spec.convert(now) >= spec.warnAt else spec.convert(now) <= spec.warnAt)
    Surface(modifier.fillMaxSize(), shape = RoundedCornerShape(18.dp), color = glassSurface(), border = glassEdge()) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(spec.label, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    nowText + if (spec.unit.isEmpty() || now == null) "" else " ${spec.unit}",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    // Text stays in text colours; a warning shows as a marker word, not by tinting the number alone.
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                )
            }
            if (warning) {
                Text("⚠ " + if (spec.warnAbove) "High" else "Low", style = MaterialTheme.typography.labelLarge, color = warnColor)
            }
            Spacer(Modifier.height(6.dp))
            Canvas(Modifier.fillMaxWidth().weight(1f)) {
                val values = samples.map { Sample(it.atMillis, spec.convert(it.value)) }
                val warnLine = spec.warnAt
                val range = ObdHistory.range(values, spec.minSpan) ?: return@Canvas
                // A little room above and below, so the line never sits on the edge.
                val pad = (range.second - range.first) * 0.1f
                val lo = range.first - pad
                val hi = range.second + pad
                fun y(v: Float) = size.height * (1f - (v - lo) / (hi - lo))
                // Recessive guides at a quarter, half and three quarters.
                for (f in listOf(0.25f, 0.5f, 0.75f)) {
                    drawLine(grid, Offset(0f, size.height * f), Offset(size.width, size.height * f), strokeWidth = 1.dp.toPx())
                }
                if (warnLine != null && warnLine in lo..hi) {
                    drawLine(
                        warnColor.copy(alpha = 0.7f), Offset(0f, y(warnLine)), Offset(size.width, y(warnLine)),
                        strokeWidth = 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f)),
                    )
                }
                if (values.isEmpty()) return@Canvas
                val end = values.last().atMillis
                val start = end - windowMillis
                fun x(t: Long) = size.width * ((t - start).toFloat() / windowMillis)
                val path = Path()
                values.forEachIndexed { i, s ->
                    if (i == 0) path.moveTo(x(s.atMillis), y(s.value)) else path.lineTo(x(s.atMillis), y(s.value))
                }
                drawPath(path, line, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                // The latest value, marked at the right-hand end.
                val last = values.last()
                drawCircle(line, radius = 4.dp.toPx(), center = Offset(x(last.atMillis), y(last.value)))
            }
        }
    }
}

private fun format(v: Float, decimals: Int): String =
    if (decimals == 0) Math.round(v).toString() else String.format(Locale.getDefault(), "%.${decimals}f", v)

private val WarnAmberLine = Color(0xFFFFB020)
