package com.spacegoose.carlauncher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.ForkLeft
import androidx.compose.material.icons.filled.ForkRight
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Merge
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.RampLeft
import androidx.compose.material.icons.filled.RampRight
import androidx.compose.material.icons.filled.RoundaboutLeft
import androidx.compose.material.icons.filled.RoundaboutRight
import androidx.compose.material.icons.filled.Straight
import androidx.compose.material.icons.filled.Toll
import androidx.compose.material.icons.filled.Train
import androidx.compose.material.icons.filled.TurnLeft
import androidx.compose.material.icons.filled.TurnRight
import androidx.compose.material.icons.filled.TurnSharpLeft
import androidx.compose.material.icons.filled.TurnSharpRight
import androidx.compose.material.icons.filled.TurnSlightLeft
import androidx.compose.material.icons.filled.TurnSlightRight
import androidx.compose.material.icons.filled.UTurnLeft
import androidx.compose.material.icons.filled.UTurnRight
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.spacegoose.carlauncher.maps.nav.Destination
import com.spacegoose.carlauncher.maps.nav.Instructions
import com.spacegoose.carlauncher.maps.nav.NavState
import com.spacegoose.carlauncher.maps.nav.NavStatus
import com.spacegoose.carlauncher.maps.nav.Navigator
import com.spacegoose.carlauncher.maps.nav.PlaceSearch
import com.spacegoose.carlauncher.maps.nav.TurnIcon
import com.spacegoose.carlauncher.maps.osm.CrossStreet
import com.spacegoose.carlauncher.maps.osm.Geo
import com.spacegoose.carlauncher.maps.osm.HazardAlert
import com.spacegoose.carlauncher.maps.osm.HazardKind
import com.spacegoose.carlauncher.maps.osm.SpeedLimit
import com.spacegoose.carlauncher.vehicle.GeoPoint
import com.spacegoose.carlauncher.vehicle.SpeedUnit
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date

private val NavGreen = Color(0xFF0B7A3E)

fun TurnIcon.vector(): ImageVector = when (this) {
    TurnIcon.STRAIGHT -> Icons.Filled.Straight
    TurnIcon.SLIGHT_LEFT -> Icons.Filled.TurnSlightLeft
    TurnIcon.LEFT -> Icons.Filled.TurnLeft
    TurnIcon.SHARP_LEFT -> Icons.Filled.TurnSharpLeft
    TurnIcon.SLIGHT_RIGHT -> Icons.Filled.TurnSlightRight
    TurnIcon.RIGHT -> Icons.Filled.TurnRight
    TurnIcon.SHARP_RIGHT -> Icons.Filled.TurnSharpRight
    TurnIcon.UTURN_LEFT -> Icons.Filled.UTurnLeft
    TurnIcon.UTURN_RIGHT -> Icons.Filled.UTurnRight
    TurnIcon.MERGE -> Icons.Filled.Merge
    TurnIcon.FORK_LEFT -> Icons.Filled.ForkLeft
    TurnIcon.FORK_RIGHT -> Icons.Filled.ForkRight
    TurnIcon.RAMP_LEFT -> Icons.Filled.RampLeft
    TurnIcon.RAMP_RIGHT -> Icons.Filled.RampRight
    TurnIcon.ROUNDABOUT_LEFT -> Icons.Filled.RoundaboutLeft
    TurnIcon.ROUNDABOUT_RIGHT -> Icons.Filled.RoundaboutRight
    TurnIcon.ARRIVE -> Icons.Filled.Flag
    TurnIcon.DEPART -> Icons.Filled.Navigation
}

/** The next turn, big: arrow, distance, and what to do. Then the one after, when it comes soon after. */
@Composable
fun ManeuverBanner(state: NavState, unit: SpeedUnit, modifier: Modifier = Modifier) {
    val route = state.route
    val progress = state.progress
    Column(
        modifier.widthIn(max = 560.dp).background(NavGreen, CardShape).padding(horizontal = 18.dp, vertical = 12.dp),
    ) {
        if (route == null || progress == null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                if (state.status == NavStatus.ROUTING) CircularProgressIndicator(Modifier.size(28.dp), color = Color.White, strokeWidth = 3.dp)
                Text(
                    state.message ?: "Finding a route to ${state.destination.name}…",
                    color = Color.White,
                    style = MaterialTheme.typography.titleLarge,
                )
            }
            return@Column
        }
        if (state.status == NavStatus.ARRIVED) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Icon(Icons.Filled.Flag, null, tint = Color.White, modifier = Modifier.size(48.dp))
                Text("You have arrived at ${state.destination.name}", color = Color.White, style = MaterialTheme.typography.titleLarge)
            }
            return@Column
        }
        val m = route.maneuvers[progress.nextIndex]
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Icon(Instructions.icon(m).vector(), null, tint = Color.White, modifier = Modifier.size(64.dp))
            Column(Modifier.weight(1f, fill = false)) {
                Text(
                    Geo.formatDistance(progress.metersToNext, unit),
                    color = Color.White,
                    fontSize = 34.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    Instructions.text(m, state.destination.name),
                    color = Color.White,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        val then = route.maneuvers.getOrNull(progress.nextIndex + 1)
        val gap = route.maneuverAlong.getOrElse(progress.nextIndex + 1) { Double.MAX_VALUE } - route.maneuverAlong[progress.nextIndex]
        if (then != null && gap < 400) {
            Row(
                Modifier.padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Then", color = Color.White, style = MaterialTheme.typography.titleMedium)
                Icon(Instructions.icon(then).vector(), null, tint = Color.White, modifier = Modifier.size(28.dp))
            }
        }
        if (state.status == NavStatus.REROUTING) {
            Text(
                state.message ?: "Finding a new route…",
                color = Color.White,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

/** Time and distance left, arrival time, mute and end. */
@Composable
fun NavBottomBar(
    state: NavState,
    unit: SpeedUnit,
    voice: Boolean,
    onToggleVoice: () -> Unit,
    onEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val progress = state.progress
    Row(
        modifier.background(MaterialTheme.colorScheme.surface.copy(alpha = 0.92f), CardShape).padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (progress != null) {
            val arrival = Date(System.currentTimeMillis() + (progress.secondsLeft * 1000).toLong())
            Column {
                Text(
                    Instructions.formatDuration(progress.secondsLeft),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = NavGreen,
                )
                Text(
                    "${Geo.formatDistance(progress.metersLeft, unit)} · ${DateFormat.getTimeInstance(DateFormat.SHORT).format(arrival)}",
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        } else {
            Text(state.destination.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        FilledTonalIconButton(onClick = onToggleVoice, modifier = Modifier.size(TouchTarget)) {
            Icon(
                if (voice) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                if (voice) "Mute directions" else "Speak directions",
                Modifier.size(30.dp),
            )
        }
        FilledTonalIconButton(onClick = onEnd, modifier = Modifier.size(TouchTarget)) {
            Icon(Icons.Filled.Close, "End navigation", Modifier.size(32.dp))
        }
    }
}

/**
 * The posted limit as a road sign: the white rectangle used in the US and Canada for mph, the red ring for
 * km/h. It turns red when the car is going over.
 */
@Composable
fun SpeedLimitSign(limit: SpeedLimit, speedMps: Float?, modifier: Modifier = Modifier) {
    val over = speedMps != null && speedMps > limit.metersPerSecond + if (limit.unit == SpeedUnit.MPH) 0.9 else 0.8
    if (limit.unit == SpeedUnit.MPH) {
        Column(
            modifier
                .background(if (over) Color(0xFFFFCDD2) else Color.White, RoundedCornerShape(8.dp))
                .border(3.dp, if (over) Color(0xFFD32F2F) else Color.Black, RoundedCornerShape(8.dp))
                .padding(horizontal = 10.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("SPEED\nLIMIT", color = Color.Black, fontSize = 11.sp, lineHeight = 12.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Text("${limit.value}", color = Color.Black, fontSize = 30.sp, fontWeight = FontWeight.Bold)
        }
    } else {
        Box(
            modifier
                .size(68.dp)
                .background(if (over) Color(0xFFFFCDD2) else Color.White, CircleShape)
                .border(8.dp, Color(0xFFD32F2F), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text("${limit.value}", color = Color.Black, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** The street the car is on, and the next streets crossing it. */
@Composable
fun StreetLabel(name: String, cross: List<CrossStreet>, unit: SpeedUnit, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            name,
            color = Color.White,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.background(Color(0xE6263238), RoundedCornerShape(50)).padding(horizontal = 14.dp, vertical = 4.dp),
        )
        if (cross.isNotEmpty()) {
            Text(
                cross.take(2).joinToString("  ·  ") { "${it.name} ${Geo.formatDistance(it.meters, unit)}" },
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(top = 4.dp)
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f), RoundedCornerShape(50))
                    .padding(horizontal = 10.dp, vertical = 2.dp),
            )
        }
    }
}

/** A level crossing, speed bump, toll or tunnel ahead. */
@Composable
fun HazardBanner(alert: HazardAlert, unit: SpeedUnit, modifier: Modifier = Modifier) {
    val icon = when (alert.hazard.kind) {
        HazardKind.LEVEL_CROSSING -> Icons.Filled.Train
        HazardKind.TOLL -> Icons.Filled.Toll
        HazardKind.SPEED_BUMP, HazardKind.TUNNEL -> Icons.Filled.WarningAmber
    }
    Row(
        modifier.background(Color(0xFFFFD54F), CardShape).padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, null, tint = Color.Black, modifier = Modifier.size(28.dp))
        Text(
            "${alert.hazard.kind.label} · ${Geo.formatDistance(alert.meters, unit)}",
            color = Color.Black,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )
    }
}

/** Where to? Search, recent places, Home and Work. Picking one starts navigation. */
@Composable
fun DestinationDialog(
    navigator: Navigator,
    position: GeoPoint?,
    unit: SpeedUnit,
    online: Boolean,
    home: GeoPoint?,
    work: GeoPoint?,
    onPick: (Destination) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Destination>?>(null) }
    var searching by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var submitted by remember { mutableStateOf(0) }
    val recents by navigator.recents.collectAsStateWithLifecycle()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    // Searches as you type, after a short pause, or at once on the keyboard's search key.
    LaunchedEffect(query, submitted) {
        val q = query.trim()
        if (q.length < 3) {
            results = null
            error = null
            return@LaunchedEffect
        }
        if (submitted == 0) delay(600)
        searching = true
        error = null
        runCatching { navigator.search(q, position) }
            .onSuccess { results = it }
            .onFailure { error = if (online) "Search didn't work. Try again." else "Search needs a signal. Recent places still work." }
        searching = false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Where to?") },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it; submitted = 0 },
                    placeholder = { Text("Search for a place or address") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { submitted++ }),
                    textStyle = MaterialTheme.typography.bodyLarge,
                    trailingIcon = {
                        if (searching) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                        else if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, "Clear") }
                    },
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
                error?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
                }
                val shown = results
                LazyColumn(Modifier.heightIn(max = 380.dp).padding(top = 8.dp)) {
                    if (shown != null) {
                        if (shown.isEmpty() && !searching) item {
                            Text("Nothing found.", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(vertical = 12.dp))
                        }
                        items(shown) { d -> PlaceRow(Icons.Filled.Place, d, position, unit) { onPick(d) } }
                    } else {
                        if (home != null) item {
                            PlaceRow(Icons.Filled.Home, Destination("Home", "", home.lat, home.lon), position, unit) {
                                onPick(Destination("Home", "", home.lat, home.lon))
                            }
                        }
                        if (work != null) item {
                            PlaceRow(Icons.Filled.Work, Destination("Work", "", work.lat, work.lon), position, unit) {
                                onPick(Destination("Work", "", work.lat, work.lon))
                            }
                        }
                        items(recents) { d -> PlaceRow(Icons.Filled.History, d, position, unit) { onPick(d) } }
                        if (home == null && work == null && recents.isEmpty()) item {
                            Text(
                                "Type a place, an address, or coordinates (40.71, -74.00). Routes come from OpenStreetMap " +
                                    "and need a signal to start; guidance keeps going without one.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 8.dp),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun PlaceRow(icon: ImageVector, d: Destination, position: GeoPoint?, unit: SpeedUnit, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable(onClick = onClick).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
        Column(Modifier.weight(1f)) {
            Text(d.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (d.detail.isNotBlank()) {
                Text(
                    d.detail,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        PlaceSearch.distanceLabel(position, d, unit)?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    HorizontalDivider()
}
