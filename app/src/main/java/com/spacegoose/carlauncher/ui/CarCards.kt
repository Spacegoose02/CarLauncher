package com.spacegoose.carlauncher.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.spacegoose.carlauncher.vehicle.SpeedUnit
import com.spacegoose.carlauncher.vehicle.maintenance.DueLevel
import com.spacegoose.carlauncher.vehicle.maintenance.Maintenance
import com.spacegoose.carlauncher.vehicle.maintenance.MaintenanceState
import com.spacegoose.carlauncher.vehicle.obd.ObdReading

/** The next few maintenance items, most urgent first, each with a bar. Tap for the full schedule. */
@Composable
fun MaintenanceCard(state: MaintenanceState, unit: SpeedUnit, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val imperial = unit == SpeedUnit.MPH
    val now = System.currentTimeMillis()
    val statuses = remember(state, now / 60_000) { Maintenance.statuses(state, now) }
    DashCard(modifier.clip(CardShape).clickable(onClick = onOpen)) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val label = fitText(maxWidth, maxHeight, chars = 14, heightFraction = 0.09f, max = 16.dp)
            val rowHeight = 56.dp
            val fits = ((maxHeight - 24.dp) / rowHeight).toInt().coerceIn(1, 4)
            val recorded = statuses.filter { it.recorded }
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Maintenance", fontSize = label, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (recorded.isEmpty()) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(
                            "Tap to record your last oil change, tire rotation and the rest",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    recorded.take(fits).forEach { s ->
                        Column(Modifier.fillMaxWidth()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(s.item.emoji)
                                Spacer(Modifier.width(8.dp))
                                Text(s.item.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f),
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    Maintenance.describe(s, imperial),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (s.level == DueLevel.OK) FontWeight.Normal else FontWeight.SemiBold,
                                    color = if (s.level == DueLevel.OK) MaterialTheme.colorScheme.onSurfaceVariant else levelColor(s),
                                    maxLines = 1,
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            LinearProgressIndicator(
                                progress = { s.progress.coerceIn(0f, 1f) },
                                color = levelColor(s),
                                trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * The car itself: its photo (background removed) and name, with tiles for the speed, the odometer, the next
 * maintenance and, when an OBD-II adapter is connected, fuel and battery. Tap for the car screen.
 */
@Composable
fun MyCarCard(
    photo: ImageBitmap?,
    carName: String,
    speed: Int?,
    unit: SpeedUnit,
    maintenance: MaintenanceState,
    reading: ObdReading,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val imperial = unit == SpeedUnit.MPH
    val now = System.currentTimeMillis()
    val next = remember(maintenance, now / 60_000) { Maintenance.statuses(maintenance, now).firstOrNull { it.recorded } }
    val tiles = buildList {
        add(Tile("Speed", speed?.toString() ?: "--", unit.label))
        add(Tile("Odometer", distance(maintenance.odometerKm, imperial), ""))
        next?.let { add(Tile(it.item.name, Maintenance.describe(it, imperial), "", warn = it.level != DueLevel.OK)) }
        reading.fuelPercent?.let { add(Tile("Fuel", "$it", "%", warn = it <= 12)) }
        reading.batteryVolts?.let { add(Tile("Battery", String.format(java.util.Locale.getDefault(), "%.1f", it), "V", warn = it < 11.8f)) }
    }
    DashCard(modifier.clip(CardShape).clickable(onClick = onOpen)) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth > maxHeight * 1.3f
            val title = fitText(maxWidth, maxHeight, chars = 18, heightFraction = 0.1f, max = 24.dp)
            if (wide) {
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Column(Modifier.weight(1.1f).fillMaxHeight()) {
                        Text(carName.ifBlank { "My car" }, fontSize = title, fontWeight = FontWeight.SemiBold, maxLines = 1,
                            overflow = TextOverflow.Ellipsis)
                        CarPicture(photo, Modifier.weight(1f).fillMaxWidth())
                    }
                    TileGrid(tiles, columns = 2, modifier = Modifier.weight(1f).fillMaxHeight())
                }
            } else {
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(carName.ifBlank { "My car" }, fontSize = title, fontWeight = FontWeight.SemiBold, maxLines = 1,
                        overflow = TextOverflow.Ellipsis)
                    CarPicture(photo, Modifier.weight(1f).fillMaxWidth())
                    TileGrid(tiles.take(4), columns = 2, modifier = Modifier.weight(0.9f).fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun CarPicture(photo: ImageBitmap?, modifier: Modifier) {
    Box(modifier.padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
        if (photo != null) {
            Image(photo, contentDescription = "Your car", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        } else {
            Text("🚗", style = MaterialTheme.typography.displayLarge)
        }
    }
}

private data class Tile(val label: String, val value: String, val unit: String, val warn: Boolean = false)

@Composable
private fun TileGrid(tiles: List<Tile>, columns: Int, modifier: Modifier) {
    val rows = tiles.chunked(columns)
    if (rows.isEmpty()) return
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        rows.forEach { row ->
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { t ->
                    Surface(
                        Modifier.weight(1f).fillMaxHeight(),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f),
                    ) {
                        BoxWithConstraints(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), contentAlignment = Alignment.CenterStart) {
                            val text = t.value + if (t.unit.isEmpty()) "" else " ${t.unit}"
                            // Sized to the tile it's in, so the whole value shows rather than "48,2...".
                            val value = fitText(maxWidth, maxHeight, chars = text.length.coerceAtLeast(4), heightFraction = 0.42f, max = 30.dp)
                            Column(verticalArrangement = Arrangement.Center) {
                                Text(t.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    text,
                                    fontSize = value,
                                    lineHeight = value,
                                    fontWeight = if (t.warn) FontWeight.SemiBold else FontWeight.Light,
                                    color = if (t.warn) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}
