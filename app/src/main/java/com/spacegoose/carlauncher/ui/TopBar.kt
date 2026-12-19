package com.spacegoose.carlauncher.ui

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.spacegoose.carlauncher.headsup.HeadsUpItem
import com.spacegoose.carlauncher.integrations.weather.WeatherNow
import com.spacegoose.carlauncher.vehicle.SourceStatus
import com.spacegoose.carlauncher.vehicle.SpeedReading
import com.spacegoose.carlauncher.vehicle.SpeedUnit
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay

/**
 * The slim bar along the top of the Wide and Cockpit layouts: the time and date, the speed, the fuel left (from
 * an OBD-II adapter), anything heads-up, the weather, and the quick controls and settings buttons.
 */
@Composable
fun TopBar(
    speed: SpeedReading?,
    speedStatus: SourceStatus,
    unit: SpeedUnit,
    fuelPercent: Int?,
    weather: WeatherNow?,
    onWeather: () -> Unit,
    onQuickControls: () -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
    /** With the side dock there is no bottom dock to carry these, so they ride in the bar. */
    headsUp: List<HeadsUpItem> = emptyList(),
    onHeadsUpTap: (HeadsUpItem) -> Unit = {},
) {
    val context = LocalContext.current
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalDateTime.now()
            delay(1000L * (60 - now.second).coerceIn(1, 60))
        }
    }
    val time = now.format(DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm"))
    val date = now.format(DateTimeFormatter.ofPattern("EEEE, MMMM d"))

    BoxWithConstraints(modifier) {
        val h = maxHeight
        val big = with(LocalDensity.current) { (h * 0.62f).coerceAtMost(56.dp).toSp() }
        val mid = with(LocalDensity.current) { (h * 0.3f).coerceAtMost(26.dp).toSp() }
        val button = (h - 8.dp).coerceIn(40.dp, TouchTarget)
        // Narrow bars (the launcher in split-screen) drop the date first, then the weather's place name.
        val roomy = maxWidth > 900.dp
        val showPlace = maxWidth > 700.dp
        Row(
            Modifier.fillMaxHeight().padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            RollingText(time, fontSize = big, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onBackground)
            if (roomy) {
                Text(date, fontSize = mid, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (speedStatus == SourceStatus.ACTIVE && speed != null) {
                Text(
                    "${unit.fromMetersPerSecond(speed.metersPerSecond)} ${unit.label}",
                    fontSize = mid,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = LocalDisplayFont.current,
                    style = LocalTextStyle.current.copy(fontFeatureSettings = TabularFigures),
                    maxLines = 1,
                )
            }
            if (fuelPercent != null) Pill(h) {
                Icon(Icons.Filled.LocalGasStation, null, Modifier.size(h * 0.36f), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text("Fuel $fuelPercent%", fontSize = mid * 0.85f, fontWeight = FontWeight.Medium, maxLines = 1)
            }
            Box(Modifier.weight(1f)) {
                if (headsUp.isNotEmpty()) HeadsUpChips(headsUp, height = h * 0.8f, onTap = onHeadsUpTap)
            }
            if (weather != null) {
                Row(
                    Modifier.clickable(onClick = onWeather),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(weather.emoji, fontSize = mid)
                    Text(weather.temp, fontSize = mid, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    if (weather.place.isNotBlank() && showPlace) {
                        Text(weather.place, fontSize = mid * 0.85f, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                }
            }
            FilledTonalIconButton(onClick = onQuickControls, modifier = Modifier.size(button)) {
                Icon(Icons.Filled.Tune, "Quick controls", Modifier.size(button * 0.5f))
            }
            FilledTonalIconButton(onClick = onSettings, modifier = Modifier.size(button)) {
                Icon(Icons.Filled.Settings, "Launcher settings", Modifier.size(button * 0.5f))
            }
        }
    }
}

@Composable
private fun Pill(height: Dp, content: @Composable () -> Unit) {
    Row(
        Modifier
            .background(glassSurface(), RoundedCornerShape(50))
            .padding(horizontal = 16.dp, vertical = (height * 0.12f)),
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}
