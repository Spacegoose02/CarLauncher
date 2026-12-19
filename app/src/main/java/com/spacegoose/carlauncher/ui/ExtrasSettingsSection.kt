package com.spacegoose.carlauncher.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.spacegoose.carlauncher.extras.Extras
import com.spacegoose.carlauncher.extras.ScreenOrientation
import com.spacegoose.carlauncher.update.UpdateState
import kotlinx.coroutines.launch

/** Where the video player's settings go: shown in the Map section when the map box plays videos. */
@Composable
fun VideoSettingsSection() {
    val context = LocalContext.current
    val extras = remember { Extras.get(context) }
    val s by extras.state.collectAsStateWithLifecycle()
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            val old = s.videoFolder
            val name = extras.videos.remember(uri)
            if (old != uri.toString()) extras.videos.forget(old)
            extras.update { it.copy(videoFolder = uri.toString(), videoFolderName = name) }
        }
    }
    Text("Videos in the map box", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))
    Hint(
        if (s.videoFolder.isBlank()) "No folder picked yet."
        else "Playing from ${s.videoFolderName}. Videos pause, and the picture goes away, while the car is moving."
    )
    Action(if (s.videoFolder.isBlank()) "Pick a folder of videos" else "Pick another folder") { pickFolder.launch(null) }
    Hint("Pick a folder on the tablet, an SD card or a USB stick. Sub-folders one level down are included.")
    Toggle("Play the videos' sound", s.videoSound) { v -> extras.update { it.copy(videoSound = v) } }
}

/** Updates, the welcome, the screen's orientation, the satellite readout and backups to a file. */
@Composable
fun ExtrasSettingsSection() {
    val context = LocalContext.current
    val extras = remember { Extras.get(context) }
    val s by extras.state.collectAsStateWithLifecycle()
    val update by extras.updates.state.collectAsStateWithLifecycle()
    val backupStatus by extras.backup.status.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val saveFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch { extras.backup.save(uri) }
    }
    val openFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { extras.backup.restore(uri) }
    }
    var showSatellites by remember { mutableStateOf(false) }

    Section("Updates")
    Hint("This is Car Launcher ${extras.updates.installedVersion}. New versions come from the project's GitHub releases.")
    Toggle("Look for updates once a day", s.checkForUpdates) { v -> extras.update { it.copy(checkForUpdates = v) } }
    when (val u = update) {
        is UpdateState.Available -> ReleaseDetails(u.release, extras.updates, u, modifier = Modifier.padding(vertical = 8.dp))
        is UpdateState.Downloading -> ReleaseDetails(u.release, extras.updates, u, modifier = Modifier.padding(vertical = 8.dp))
        is UpdateState.Verifying -> ReleaseDetails(u.release, extras.updates, u, modifier = Modifier.padding(vertical = 8.dp))
        is UpdateState.Installing -> ReleaseDetails(u.release, extras.updates, u, modifier = Modifier.padding(vertical = 8.dp))
        is UpdateState.Failed -> {
            val r = u.release
            if (r != null) ReleaseDetails(r, extras.updates, u, modifier = Modifier.padding(vertical = 8.dp))
            else {
                Hint(u.message)
                Action("Try again", extras.updates::checkNow)
            }
        }
        is UpdateState.Checking -> Hint("Looking for updates...")
        is UpdateState.UpToDate -> {
            Hint("You have the latest version (${u.version}).")
            Action("Check again", extras.updates::checkNow)
        }
        UpdateState.Idle -> Action("Check for updates now", extras.updates::checkNow)
    }
    Hint(
        "Before installing, the launcher checks the download matches GitHub's checksum, is a newer build of this " +
            "app, and is signed with the same key as the copy you have. Android then asks you to confirm."
    )

    Section("Start-up and screen")
    Toggle("Welcome animation when the car starts", s.welcomeAnimation) { v -> extras.update { it.copy(welcomeAnimation = v) } }
    Action("Play it now") { extras.playWelcome(force = true) }
    OrientationChoice(s.orientation) { v -> extras.update { it.copy(orientation = v) } }
    Hint("Portrait puts the map box across the top and the cards below it, for tall screens like Tesla-style head units.")

    Section("GPS satellites")
    if (showSatellites) {
        GpsSatellitesReadout(extras.gnss, Modifier.padding(vertical = 8.dp))
        Hint("North is up, overhead is the middle. Filled dots are used for the position; bigger dots are stronger signals.")
        Action("Hide satellites") { showSatellites = false }
    } else {
        Hint("See how many satellites the GPS has and how strong they are, for when the speed or position seems off.")
        Action("Show satellites") { showSatellites = true }
    }

    Section("Backup to a file or USB stick")
    Hint(
        "Save every setting to a file, for example on a USB stick, and restore it on this or another head unit. " +
            "No config server needed. Restoring replaces the settings on this device."
    )
    Action("Save settings to a file") { saveFile.launch(extras.backup.suggestedName()) }
    Action("Restore settings from a file") { openFile.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }
    backupStatus?.let { Hint(it) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OrientationChoice(selected: ScreenOrientation, onSelect: (ScreenOrientation) -> Unit) {
    Column(Modifier.padding(vertical = 6.dp)) {
        Text("Screen", style = MaterialTheme.typography.bodyLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ScreenOrientation.entries.forEach { option ->
                FilterChip(
                    selected = option == selected,
                    onClick = { onSelect(option) },
                    label = { Text(option.label, style = MaterialTheme.typography.bodyLarge) },
                    modifier = Modifier.heightIn(min = TouchTarget - 12.dp),
                )
            }
        }
    }
}
