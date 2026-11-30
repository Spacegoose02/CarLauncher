package com.spacegoose.carlauncher.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.spacegoose.carlauncher.vehicle.SpeedUnit
import com.spacegoose.carlauncher.vehicle.Trip
import com.spacegoose.carlauncher.vehicle.TripComputer
import java.util.Locale

/** The trip so far: distance big, then driving time, average and top speed, and fuel when the car reports it. */
@Composable
fun TripCard(trip: Trip, unit: SpeedUnit, tankLitres: Int, onReset: () -> Unit, modifier: Modifier = Modifier) {
    val imperial = unit == SpeedUnit.MPH
    val distance = trip.distanceMeters / if (imperial) 1609.344 else 1000.0
    val distanceText = String.format(Locale.getDefault(), if (distance < 100) "%.1f" else "%.0f", distance)
    val stats = buildList {
        add("Driving" to driveTime(trip.movingMillis))
        add("Average" to (TripComputer.averageMetersPerSecond(trip)?.let { "${unit.fromMetersPerSecond(it)} ${unit.label}" } ?: "--"))
        add("Top" to "${unit.fromMetersPerSecond(trip.maxMetersPerSecond)} ${unit.label}")
        val l100 = TripComputer.litresPer100Km(trip, tankLitres)
        val used = TripComputer.fuelUsedPercent(trip)
        when {
            l100 != null -> add(
                "Economy" to if (imperial) String.format(Locale.getDefault(), "%.1f mpg", TripComputer.mpg(l100))
                else String.format(Locale.getDefault(), "%.1f L/100", l100),
            )
            used != null -> add("Fuel used" to "$used%")
        }
    }
    DashCard(modifier) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(14.dp)) {
            val big = fitText(maxWidth * 0.75f, maxHeight, chars = distanceText.length + 1, heightFraction = 0.34f)
            val label = fitText(maxWidth / 2, maxHeight, chars = 10, heightFraction = 0.09f, max = 16.dp)
            val value = fitText(maxWidth / 2, maxHeight, chars = 9, heightFraction = 0.13f, max = 26.dp)
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Trip", fontSize = label, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    IconButton(onClick = onReset, modifier = Modifier.size(TouchTarget * 0.75f)) {
                        Icon(Icons.Filled.RestartAlt, "Start a new trip", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(distanceText, fontSize = big, fontWeight = FontWeight.Light, fontFamily = LocalDisplayFont.current, lineHeight = big, maxLines = 1)
                    Text(
                        if (imperial) " mi" else " km",
                        fontSize = value,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                }
                // Two columns of small stats.
                stats.chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth()) {
                        pair.forEach { (name, v) -> Stat(name, v, label, value, Modifier.weight(1f)) }
                        if (pair.size == 1) Box(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun Stat(name: String, value: String, labelSize: TextUnit, valueSize: TextUnit, modifier: Modifier) {
    Column(modifier) {
        Text(name, fontSize = labelSize, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        Text(value, fontSize = valueSize, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** "42 min" or "2 h 05". */
private fun driveTime(ms: Long): String {
    val minutes = ms / 60_000
    return if (minutes < 60) "$minutes min" else String.format(Locale.getDefault(), "%d h %02d", minutes / 60, minutes % 60)
}
