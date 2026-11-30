package com.spacegoose.carlauncher.ui

import android.text.format.DateFormat
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.spacegoose.carlauncher.integrations.weather.WeatherNow
import com.spacegoose.carlauncher.media.NowPlaying
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay

/**
 * The parked screen: a big clock and date on black, the song playing and the weather. The whole thing drifts a
 * few pixels each minute so nothing burns into the screen. Any touch closes it.
 */
@Composable
fun AmbientScreen(nowPlaying: NowPlaying?, weather: WeatherNow?, accent: Color, onWake: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalDateTime.now()
            delay(1000L * (60 - now.second).coerceIn(1, 60))
        }
    }
    val shift = (now.minute % Drift.size).let { Drift[it] }
    val time = now.format(DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm"))
    val date = now.format(DateTimeFormatter.ofPattern("EEEE, MMMM d"))
    Box(
        modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onWake),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize().offset(shift.first.dp, shift.second.dp), contentAlignment = Alignment.Center) {
            val big = fitText(maxWidth, maxHeight, chars = 5, heightFraction = 0.42f)
            val mid = fitText(maxWidth, maxHeight, chars = 22, heightFraction = 0.07f, max = 34.dp)
            val art = (maxHeight * 0.22f).coerceIn(56.dp, 140.dp)
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                RollingText(time, fontSize = big, fontWeight = FontWeight.ExtraLight, color = Color.White)
                Text(
                    listOfNotNull(date, weather?.let { "${it.temp} ${it.label}".trim() }).joinToString("  ·  "),
                    fontSize = mid,
                    color = Color.White.copy(alpha = 0.7f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                nowPlaying?.let { song ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier.widthIn(max = 640.dp),
                    ) {
                        song.art?.let {
                            Image(
                                it.asImageBitmap(),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(art).clip(RoundedCornerShape(16.dp)),
                            )
                        }
                        Column {
                            Text(song.title, fontSize = mid, color = Color.White, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(song.artist, fontSize = mid * 0.8f, color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

/** Where the parked screen sits each minute, in dp from centre. */
private val Drift = listOf(0 to 0, 6 to -4, -5 to 5, 4 to 6, -6 to -5, 2 to -6, -3 to 3, 5 to 2)
