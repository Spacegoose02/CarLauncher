package com.spacegoose.carlauncher.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.spacegoose.carlauncher.extras.Extras
import com.spacegoose.carlauncher.update.Release
import com.spacegoose.carlauncher.update.UpdateState

/**
 * What the extras put over the dashboard: the welcome when the car starts, and a quiet "update available" note
 * (only when parked; it never pops up mid-drive).
 */
@Composable
fun BoxScope.ExtrasOverlay(moving: Boolean) {
    val context = LocalContext.current
    val extras = remember { Extras.get(context) }
    val welcome by extras.welcome.collectAsStateWithLifecycle()
    val update by extras.updates.state.collectAsStateWithLifecycle()

    // An update to offer: found by the daily check, not one the person put off.
    val available = (update as? UpdateState.Available)?.release
    var offer by remember { mutableStateOf<Release?>(null) }
    LaunchedEffect(available) { offer = available?.takeIf { extras.updates.shouldOffer(it) } }
    var detailsOpen by remember { mutableStateOf(false) }
    // Keep the panel open through downloading and installing, for the progress.
    val inProgress = when (update) {
        is UpdateState.Downloading, is UpdateState.Verifying, is UpdateState.Installing, is UpdateState.Failed -> true
        else -> false
    }
    val release = offer ?: (update as? UpdateState.Downloading)?.release ?: (update as? UpdateState.Verifying)?.release
        ?: (update as? UpdateState.Installing)?.release ?: (update as? UpdateState.Failed)?.release

    AnimatedVisibility(
        visible = offer != null && !moving && !detailsOpen && !welcome,
        enter = fadeIn(tween(300)) + slideInVertically(tween(300)) { -it },
        exit = fadeOut(tween(200)) + slideOutVertically(tween(200)) { -it },
        modifier = Modifier.align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.safeDrawing).padding(top = 12.dp),
    ) {
        Surface(shape = CardShape, color = MaterialTheme.colorScheme.surfaceVariant, shadowElevation = 8.dp) {
            Row(
                Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(Icons.Filled.SystemUpdate, null, tint = MaterialTheme.colorScheme.primary)
                Text("Car Launcher ${offer?.version} is out", style = MaterialTheme.typography.titleMedium)
                FilledTonalButton(onClick = { detailsOpen = true }, modifier = Modifier.heightIn(min = TouchTarget - 12.dp)) {
                    Text("See what's new")
                }
                TextButton(
                    onClick = { offer?.let(extras.updates::later); offer = null },
                    modifier = Modifier.heightIn(min = TouchTarget - 12.dp),
                ) { Text("Later") }
            }
        }
    }

    if (detailsOpen && release != null && !moving) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.5f))
                .clickable(remember { MutableInteractionSource() }, null) {
                    // Not mid-download: a stray tap shouldn't hide the progress.
                    if (!inProgress || update is UpdateState.Failed) detailsOpen = false
                },
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                shape = CardShape,
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .padding(24.dp)
                    // Taps on the panel stay on the panel.
                    .clickable(remember { MutableInteractionSource() }, null) {},
            ) {
                Box(Modifier.padding(24.dp).verticalScroll(rememberScrollState())) {
                    ReleaseDetails(
                        release = release,
                        updater = extras.updates,
                        state = update,
                        onLater = {
                            extras.updates.later(release)
                            offer = null
                            detailsOpen = false
                        },
                    )
                }
            }
        }
    }

    if (welcome) WelcomeAnimation(onDone = extras::welcomeDone)
}
