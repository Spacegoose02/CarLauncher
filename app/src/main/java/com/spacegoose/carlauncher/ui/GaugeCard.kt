package com.spacegoose.carlauncher.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.Button
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.spacegoose.carlauncher.vehicle.SourceStatus
import com.spacegoose.carlauncher.vehicle.SpeedReading
import com.spacegoose.carlauncher.vehicle.SpeedUnit
import kotlin.math.cos
import kotlin.math.sin

/**
 * A cockpit dial: tick marks and numbers round a 240 degree scale, a needle, and the speed in digits in the
 * middle. With an OBD-II adapter the engine speed shows under it.
 */
@Composable
fun GaugeCard(
    reading: SpeedReading?,
    status: SourceStatus,
    unit: SpeedUnit,
    rpm: Int?,
    onPermissionResult: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { onPermissionResult() }
    val hasFix = status == SourceStatus.ACTIVE && reading != null
    val speed = if (hasFix) unit.fromMetersPerSecond(reading!!.metersPerSecond) else 0
    val needle by animateFloatAsState(unit.gaugeFraction(speed), tween(600), label = "needle")
    val accent = MaterialTheme.colorScheme.primary
    val ink = MaterialTheme.colorScheme.onSurface
    val faint = ink.copy(alpha = 0.12f)

    DashCard(modifier) {
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val side = minOf(maxWidth, maxHeight)
            if (status == SourceStatus.NEEDS_PERMISSION) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Speed needs location", textAlign = TextAlign.Center)
                    Button(
                        onClick = { permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) },
                        modifier = Modifier.heightIn(min = TouchTarget - 8.dp),
                    ) { Text("Allow") }
                }
                return@BoxWithConstraints
            }
            val numberSize = fitText(side, side, chars = 3, heightFraction = 0.26f)
            val small = fitText(side, side, chars = 10, heightFraction = 0.065f, max = 20.dp)
            Canvas(Modifier.fillMaxSize()) {
                val s = size.minDimension
                val stroke = s * 0.03f
                val r = s / 2 - stroke
                val c = center
                val arc = Size(r * 2, r * 2)
                val topLeft = Offset(c.x - r, c.y - r)
                drawArc(faint, Start, Sweep, false, topLeft, arc, style = Stroke(stroke, cap = StrokeCap.Round))
                if (hasFix && needle > 0f) {
                    drawArc(accent, Start, Sweep * needle, false, topLeft, arc, style = Stroke(stroke, cap = StrokeCap.Round))
                }
                // A tick every 10, longer with a number every 20.
                val step = 10
                val paint = android.graphics.Paint().apply {
                    isAntiAlias = true
                    color = ink.copy(alpha = 0.7f).toArgb()
                    textAlign = android.graphics.Paint.Align.CENTER
                    textSize = s * 0.055f
                }
                for (v in 0..unit.gaugeMax step step) {
                    val a = Math.toRadians((Start + Sweep * v / unit.gaugeMax).toDouble())
                    val major = v % (step * 2) == 0
                    val outer = r - stroke * 1.4f
                    val inner = outer - if (major) s * 0.06f else s * 0.03f
                    drawLine(
                        ink.copy(alpha = if (major) 0.6f else 0.3f),
                        Offset(c.x + outer * cos(a).toFloat(), c.y + outer * sin(a).toFloat()),
                        Offset(c.x + inner * cos(a).toFloat(), c.y + inner * sin(a).toFloat()),
                        strokeWidth = if (major) s * 0.008f else s * 0.005f,
                    )
                    if (major) {
                        val t = inner - s * 0.06f
                        drawContext.canvas.nativeCanvas.drawText(
                            v.toString(),
                            c.x + t * cos(a).toFloat(),
                            c.y + t * sin(a).toFloat() + paint.textSize * 0.35f,
                            paint,
                        )
                    }
                }
                if (hasFix) {
                    val a = Math.toRadians((Start + Sweep * needle).toDouble())
                    val len = r * 0.62f
                    drawLine(
                        accent,
                        Offset(c.x - len * 0.12f * cos(a).toFloat(), c.y - len * 0.12f * sin(a).toFloat()),
                        Offset(c.x + len * cos(a).toFloat(), c.y + len * sin(a).toFloat()),
                        strokeWidth = s * 0.014f,
                        cap = StrokeCap.Round,
                    )
                    drawCircle(accent, s * 0.025f, c)
                }
            }
            Column(
                Modifier.offset(y = side * 0.22f),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    if (hasFix) speed.toString() else "--",
                    fontSize = numberSize,
                    lineHeight = numberSize,
                    fontWeight = FontWeight.Medium,
                    fontFamily = LocalDisplayFont.current,
                    style = LocalTextStyle.current.copy(fontFeatureSettings = TabularFigures),
                )
                Text(
                    when (status) {
                        SourceStatus.UNAVAILABLE -> "GPS is off"
                        SourceStatus.WAITING -> "No GPS fix yet"
                        else -> unit.label + (rpm?.let { "  ·  $it rpm" } ?: "")
                    },
                    fontSize = small,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

/** 240 degrees, open at the bottom, like the speed card's dial. */
private const val Start = 150f
private const val Sweep = 240f
