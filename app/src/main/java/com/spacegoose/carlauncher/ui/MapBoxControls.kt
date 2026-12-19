package com.spacegoose.carlauncher.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.PhoneIphone
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.spacegoose.carlauncher.apps.AppEntry
import com.spacegoose.carlauncher.projection.ProjectionKind

/** One phone projection button: what it is called, and the app it opens (null when none is installed). */
data class ProjectionButton(val kind: ProjectionKind, val appLabel: String?)

/**
 * What sits over the map box: a tray down the left edge that folds away to a small tab (Android Auto and
 * CarPlay, then the map shortcuts), and in the top corner the buttons that make the map fill the dashboard and
 * swap the map with the other app picked for the box.
 */
@Composable
fun BoxScope.MapBoxControls(
    trayOpen: Boolean,
    onTrayOpen: (Boolean) -> Unit,
    projection: List<ProjectionButton>,
    onProjection: (ProjectionKind) -> Unit,
    shortcuts: List<AppEntry>,
    onShortcut: (AppEntry) -> Unit,
    mapOnly: Boolean,
    onMapOnly: (Boolean) -> Unit,
    /** "Show Spotify" or "Show the map"; null when no other app is picked for the box. */
    swapLabel: String?,
    onSwap: () -> Unit,
) {
    val hasTray = projection.isNotEmpty() || shortcuts.isNotEmpty()
    if (hasTray) {
        Row(Modifier.align(Alignment.TopStart).padding(12.dp), verticalAlignment = Alignment.Top) {
            AnimatedVisibility(
                visible = trayOpen,
                enter = fadeIn(tween(200)) + expandHorizontally(tween(250)),
                exit = fadeOut(tween(150)) + shrinkHorizontally(tween(200)),
            ) {
                Surface(shape = RoundedCornerShape(24.dp), color = glassSurface(), border = glassEdge()) {
                    Column(
                        Modifier.padding(8.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        projection.forEachIndexed { i, p ->
                            ProjectionTile(p, primary = i == 0) { onProjection(p.kind) }
                        }
                        shortcuts.chunked(2).forEach { pair ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                pair.forEach { app ->
                                    Image(
                                        app.icon,
                                        contentDescription = app.label,
                                        modifier = Modifier
                                            .size(TouchTarget)
                                            .clip(RoundedCornerShape(16.dp))
                                            .clickable { onShortcut(app) }
                                            .padding(4.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            FilledTonalIconButton(
                onClick = { onTrayOpen(!trayOpen) },
                modifier = Modifier.padding(start = 6.dp).size(TouchTarget * 0.75f),
            ) {
                Icon(
                    if (trayOpen) Icons.AutoMirrored.Filled.KeyboardArrowLeft else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    if (trayOpen) "Fold the shortcuts away" else "Show the shortcuts",
                )
            }
        }
    }
    Row(
        Modifier.align(Alignment.TopEnd).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (swapLabel != null) {
            FilledTonalButton(onClick = onSwap, modifier = Modifier.heightIn(min = TouchTarget * 0.85f)) {
                Icon(Icons.Filled.SwapHoriz, null, Modifier.padding(end = 8.dp))
                Text(swapLabel, maxLines = 1)
            }
        }
        FilledTonalIconButton(onClick = { onMapOnly(!mapOnly) }, modifier = Modifier.size(TouchTarget * 0.85f)) {
            Icon(
                if (mapOnly) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                if (mapOnly) "Show the cards again" else "Map only",
                Modifier.size(TouchTarget * 0.45f),
            )
        }
    }
}

@Composable
private fun ProjectionTile(button: ProjectionButton, primary: Boolean, onClick: () -> Unit) {
    val icon: ImageVector = when (button.kind) {
        ProjectionKind.ANDROID_AUTO -> Icons.Filled.DirectionsCar
        ProjectionKind.CARPLAY -> Icons.Filled.PhoneIphone
    }
    val bg = if (primary) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
    val fg = if (primary) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = bg,
        contentColor = fg,
        modifier = Modifier.widthIn(min = 180.dp, max = 240.dp),
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(icon, null, Modifier.size(TouchTarget * 0.5f))
            Column {
                Text(button.kind.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text(
                    button.appLabel?.let { "Opens $it" } ?: "Tap to get an app",
                    style = MaterialTheme.typography.bodySmall,
                    color = fg.copy(alpha = 0.8f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
