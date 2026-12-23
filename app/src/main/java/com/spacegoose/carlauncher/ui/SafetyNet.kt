package com.spacegoose.carlauncher.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.text.format.DateUtils
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.spacegoose.carlauncher.config.BackupInfo
import com.spacegoose.carlauncher.vehicle.ParkedSpot
import kotlinx.coroutines.launch

/** Across the top of the dashboard in safe mode: what happened, and the way out. */
@Composable
fun SafeModeBanner(onSettings: () -> Unit, onExit: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(Icons.Filled.HealthAndSafety, null)
            Text(
                "Safe mode: the launcher crashed several times, so the map, car data and widgets are paused.",
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            FilledTonalButton(onClick = onSettings, modifier = Modifier.heightIn(min = TouchTarget - 8.dp)) { Text("See what happened") }
            FilledTonalButton(onClick = onExit, modifier = Modifier.heightIn(min = TouchTarget - 8.dp)) { Text("Back to normal") }
        }
    }
}

/** Settings: the last crash's report, to copy into a bug report, and safe mode's switch. */
@Composable
internal fun CrashSection(report: String?, safeMode: Boolean, onExitSafeMode: () -> Unit, onClear: () -> Unit) {
    val context = LocalContext.current
    var expanded by remember { mutableStateOf(false) }
    if (safeMode) {
        Hint("Safe mode is on after repeated crashes: the built-in layout, the map as a button, no car data or widgets.")
        Action("Leave safe mode", onExitSafeMode)
    }
    if (report == null) {
        Hint("No crashes recorded.")
        return
    }
    Hint(report.lineSequence().firstOrNull().orEmpty())
    Text(
        if (expanded) report else report.lineSequence().drop(4).take(3).joinToString("\n"),
        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 4.dp),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Action(if (expanded) "Show less" else "Show all") { expanded = !expanded }
        Action("Copy") {
            context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Car Launcher crash", report))
            Toast.makeText(context, "Crash report copied", Toast.LENGTH_SHORT).show()
        }
        Action("Clear", onClear)
    }
}

/** Settings: where the car was left, with a way to open it in the map app. */
@Composable
internal fun ParkingRow(spot: ParkedSpot?, onOpen: () -> Unit, onForget: () -> Unit) {
    if (spot == null) {
        Hint("No parked spot yet. It's saved when the car comes to rest after a drive.")
        return
    }
    val ago = DateUtils.getRelativeTimeSpanString(spot.at, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
    Hint("Parked $ago at %.5f, %.5f".format(spot.lat, spot.lon))
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Action("Show in map app", onOpen)
        Action("Forget", onForget)
    }
}

/** Settings: back up to the config server now, or restore a backup (two taps, since it replaces everything). */
@Composable
internal fun BackupSection(
    serverSet: Boolean,
    deviceName: String,
    status: String?,
    onBackup: () -> Unit,
    onList: suspend () -> Result<List<BackupInfo>>,
    onRestore: (String) -> Unit,
) {
    if (!serverSet) {
        Hint("Set a config server above to back up your settings and restore them on another head unit.")
        return
    }
    val scope = rememberCoroutineScope()
    var backups by remember { mutableStateOf<List<BackupInfo>?>(null) }
    var listError by remember { mutableStateOf<String?>(null) }
    var armed by remember { mutableStateOf<String?>(null) }
    Hint("Settings back up to the server by themselves a little after each change, as \"$deviceName\". The photo background stays on this device.")
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Action("Back up now", onBackup)
        Action("Restore settings...") {
            scope.launch {
                val result = onList()
                backups = result.getOrNull()
                listError = result.exceptionOrNull()?.let { e ->
                    if (e is com.spacegoose.carlauncher.integrations.NeedsKeyException) "The server needs its token: add it below the address. It's the admin token you chose, or the one in the server's log."
                    else "Couldn't list backups: ${e.message}"
                }
            }
        }
    }
    status?.let { Hint(it) }
    listError?.let { Hint(it) }
    backups?.let { list ->
        if (list.isEmpty()) Hint("No backups on the server yet.")
        Column {
            list.forEach { b ->
                val saved = runCatching { java.time.Instant.parse(b.savedAt).toEpochMilli() }.getOrNull()
                val label = "${b.device.ifBlank { b.id }}" +
                    (saved?.let { ", " + DateUtils.getRelativeTimeSpanString(it, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS) } ?: "")
                Action(if (armed == b.id) "Tap again to replace this device's settings with $label" else "Restore $label") {
                    if (armed == b.id) {
                        armed = null
                        backups = null
                        onRestore(b.id)
                    } else armed = b.id
                }
            }
        }
    }
    // Disarm after a few seconds so a stray tap later can't restore.
    LaunchedEffect(armed) {
        if (armed != null) {
            kotlinx.coroutines.delay(6000)
            armed = null
        }
    }
}
