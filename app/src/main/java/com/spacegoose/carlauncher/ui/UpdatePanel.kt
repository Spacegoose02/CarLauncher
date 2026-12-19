package com.spacegoose.carlauncher.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.spacegoose.carlauncher.update.Release
import com.spacegoose.carlauncher.update.Releases
import com.spacegoose.carlauncher.update.UpdateState
import com.spacegoose.carlauncher.update.Updater

/** What's new in [release], with a QR code to read the full notes on a phone, and the install button. */
@Composable
fun ReleaseDetails(
    release: Release,
    updater: Updater,
    state: UpdateState,
    onLater: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        Column(Modifier.weight(1f)) {
            Text(release.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text(
                "You have ${updater.installedVersion}.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val notes = Releases.plainNotes(release.notes)
            if (notes.isNotBlank()) {
                Text(notes, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
            }
            UpdateProgress(state)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 8.dp)) {
                val working = state is UpdateState.Downloading || state is UpdateState.Verifying
                when {
                    release.apk == null -> Text(
                        "This release has no APK attached.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                    !updater.canInstall() -> FilledTonalButton(
                        onClick = updater::openInstallPermission,
                        modifier = Modifier.heightIn(min = TouchTarget - 8.dp),
                    ) { Text("Allow updates (install apps)") }
                    else -> FilledTonalButton(
                        onClick = { if (!working) updater.install(release) },
                        modifier = Modifier.heightIn(min = TouchTarget - 8.dp),
                    ) { Text(if (working) "Updating..." else "Update now") }
                }
                if (onLater != null && !working) {
                    TextButton(onClick = onLater, modifier = Modifier.heightIn(min = TouchTarget - 8.dp)) { Text("Later") }
                }
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.widthIn(max = 180.dp)) {
            QrCode(release.pageUrl, 150.dp)
            Text(
                "Scan for the full notes",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

@Composable
private fun UpdateProgress(state: UpdateState) {
    when (state) {
        is UpdateState.Downloading -> {
            Text(
                "Downloading ${(state.fraction * 100).toInt()}%",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 10.dp),
            )
            LinearProgressIndicator(progress = { state.fraction }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
        }
        is UpdateState.Verifying -> Text(
            "Checking the download's signature...",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = 10.dp),
        )
        is UpdateState.Installing -> Text(
            "Confirm on Android's install screen. The launcher restarts on the new version.",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = 10.dp),
        )
        is UpdateState.Failed -> Text(
            state.message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(top = 10.dp),
        )
        else -> Unit
    }
}
