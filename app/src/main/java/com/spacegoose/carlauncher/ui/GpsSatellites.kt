package com.spacegoose.carlauncher.ui

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.spacegoose.carlauncher.vehicle.Constellation
import com.spacegoose.carlauncher.vehicle.Gnss
import com.spacegoose.carlauncher.vehicle.GnssMonitor
import com.spacegoose.carlauncher.vehicle.GnssSnapshot
import kotlin.math.cos
import kotlin.math.sin

/** Live satellites: a sky view (north up, overhead in the middle) and the numbers per system. */
@Composable
fun GpsSatellitesReadout(monitor: GnssMonitor, modifier: Modifier = Modifier) {
    DisposableEffect(monitor) {
        monitor.start()
        onDispose { monitor.stop() }
    }
    val snap by monitor.snapshot.collectAsStateWithLifecycle()
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        SkyPlot(snap, Modifier.widthIn(max = 220.dp).weight(1f).aspectRatio(1f))
        Column(Modifier.weight(1.3f)) {
            when {
                !snap.allowed -> Text("Allow location on the speed card to see the satellites.", style = MaterialTheme.typography.bodyLarge)
                !snap.gpsOn -> Text("GPS is off, or this device has none.", style = MaterialTheme.typography.bodyLarge)
                else -> {
                    Text(
                        "${snap.quality} · ${snap.used} used of ${snap.inView} in view",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(details(snap), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Gnss.bySystem(snap.satellites).forEach { (system, inView, used) ->
                        Row(Modifier.padding(top = 4.dp)) {
                            Text("●  ", color = colorOf(system), style = MaterialTheme.typography.bodyLarge)
                            Text("${system.label}: $used used, $inView in view", style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                    if (snap.inView == 0) {
                        Text(
                            "Looking for satellites. Out in the open this takes up to a minute; under a roof it may never find them.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
            }
        }
    }
}

private fun details(s: GnssSnapshot): String = buildList {
    s.accuracyM?.let { add("within ${it.toInt()} m") }
    s.altitudeM?.let { add("altitude ${it.toInt()} m") }
    s.timeToFirstFixMs?.let { add("first fix in ${"%.1f".format(it / 1000f)} s") }
    if (s.lastFixAt > 0) {
        val ago = (SystemClock.elapsedRealtime() - s.lastFixAt) / 1000
        if (ago > 5) add("last fix ${ago}s ago")
    }
}.joinToString(" · ").ifEmpty { "No position yet" }

private fun colorOf(c: Constellation): Color = when (c) {
    Constellation.GPS -> Color(0xFF4FC3F7)
    Constellation.GLONASS -> Color(0xFFFF7043)
    Constellation.GALILEO -> Color(0xFF9CCC65)
    Constellation.BEIDOU -> Color(0xFFFFB300)
    Constellation.QZSS -> Color(0xFFB388FF)
    Constellation.SBAS -> Color(0xFF90A4AE)
    Constellation.IRNSS -> Color(0xFFF06292)
    Constellation.OTHER -> Color(0xFFBDBDBD)
}

/** North up, the horizon at the edge and overhead in the middle. Filled dots are used in the fix; bigger is stronger. */
@Composable
private fun SkyPlot(snap: GnssSnapshot, modifier: Modifier) {
    val line = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f)
    Canvas(modifier) {
        val c = center
        val r = size.minDimension / 2f - 6.dp.toPx()
        for (ring in listOf(1f, 2f / 3f, 1f / 3f)) drawCircle(line, r * ring, c, style = Stroke(1.dp.toPx()))
        drawLine(line, Offset(c.x, c.y - r), Offset(c.x, c.y + r), 1.dp.toPx())
        drawLine(line, Offset(c.x - r, c.y), Offset(c.x + r, c.y), 1.dp.toPx())
        for (s in snap.satellites) {
            if (s.elevation < 0f) continue
            val dist = r * (1f - s.elevation / 90f)
            val a = Math.toRadians(s.azimuth.toDouble())
            val p = Offset(c.x + (dist * sin(a)).toFloat(), c.y - (dist * cos(a)).toFloat())
            val dot = (3 + Gnss.bars(s.cn0) * 1.5f).dp.toPx()
            val color = colorOf(s.constellation)
            if (s.usedInFix) drawCircle(color, dot, p) else drawCircle(color.copy(alpha = 0.8f), dot, p, style = Stroke(2.dp.toPx()))
        }
    }
}
