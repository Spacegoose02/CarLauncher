package com.spacegoose.carlauncher.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.material3.FilledIconButton
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.spacegoose.carlauncher.apps.AppEntry
import com.spacegoose.carlauncher.headsup.HeadsUpItem

@Composable
fun Dock(
    apps: List<AppEntry>,
    onOpenDrawer: () -> Unit,
    onOpenMap: () -> Unit,
    onOpenSettings: () -> Unit,
    onLaunch: (AppEntry) -> Unit,
    onRemove: (AppEntry) -> Unit,
    headsUp: List<HeadsUpItem> = emptyList(),
    modifier: Modifier = Modifier,
    onHeadsUpTap: (HeadsUpItem) -> Unit = {},
    /** The voice assistant ("navigate home", "call Mom"); null hides the mic. */
    onVoice: (() -> Unit)? = null,
    /** Volume, brightness, Wi-Fi, Bluetooth and hotspot. */
    onQuickControls: (() -> Unit)? = null,
    /** Long-press an empty part of the dock to edit the dashboard. */
    onLongPress: (() -> Unit)? = null,
    /** With more than one home page, dots along the top edge show which one is up. */
    pageCount: Int = 1,
    page: Int = 0,
) {
    val swipeUp = with(LocalDensity.current) { SwipeUpDistance.toPx() }
    val longPress by rememberUpdatedState(onLongPress)
    Surface(
        // Swipe up on the dock for all apps, like a phone's home bar.
        modifier
            .pointerInput(swipeUp) {
                var dragged = 0f
                detectVerticalDragGestures(
                    onDragStart = { dragged = 0f },
                    onDragEnd = { if (dragged < -swipeUp) onOpenDrawer() },
                ) { change, dy ->
                    change.consume()
                    dragged += dy
                }
            }
            .pointerInput(onLongPress != null) {
                if (onLongPress != null) detectTapGestures(onLongPress = { longPress?.invoke() })
            },
        shape = RoundedCornerShape(28.dp),
        color = glassSurface(),
        border = glassEdge(),
    ) {
        // The little bar along the top edge says "swipe up here"; with several pages it becomes page dots.
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            if (pageCount > 1) {
                Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    repeat(pageCount) { i ->
                        val current = i == page
                        Box(
                            Modifier
                                .size(width = if (current) 18.dp else 6.dp, height = 6.dp)
                                .background(
                                    if (current) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f),
                                    RoundedCornerShape(50),
                                ),
                        )
                    }
                }
            } else {
                Box(
                    Modifier
                        .padding(top = 6.dp)
                        .size(width = 44.dp, height = 4.dp)
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f), RoundedCornerShape(50)),
                )
            }
        }
        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
            // Size the icons so the whole dock fits the space it has (the dock sits under the widget
            // column next to the map box). Below 48dp the apps scroll instead of shrinking further.
            val slots = apps.size + 3 + (if (onVoice != null) 1 else 0) + (if (onQuickControls != null) 1 else 0)
            val gap = 8.dp
            val fit = (maxWidth - gap * (slots - 1)) / slots
            val size = minOf(fit, maxHeight - 16.dp, TouchTarget + 8.dp).coerceAtLeast(48.dp)
            val appsMax = maxWidth * 0.45f
            Row(
                Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(gap),
            ) {
                DockButton(Icons.Filled.Apps, "All apps", size, onOpenDrawer)
                DockButton(Icons.Filled.Navigation, "Map", size, onOpenMap)
                if (onVoice != null) {
                    // The mic stands out in the accent colour: it's the one button you can use without looking.
                    FilledIconButton(onClick = onVoice, modifier = Modifier.size(size)) {
                        Icon(Icons.Filled.Mic, "Voice assistant", Modifier.size(size * 0.5f))
                    }
                }
                // With heads-up chips showing, the apps take at most half the dock and scroll; the chips
                // get the rest.
                LazyRow(
                    if (headsUp.isEmpty()) Modifier.weight(1f) else Modifier.widthIn(max = appsMax),
                    horizontalArrangement = Arrangement.spacedBy(gap),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    items(apps, key = { it.key }) { app -> DockApp(app, size, onLaunch, onRemove) }
                }
                if (headsUp.isNotEmpty()) {
                    HeadsUpChips(headsUp, height = size, modifier = Modifier.weight(1f), onTap = onHeadsUpTap)
                }
                if (onQuickControls != null) DockButton(Icons.Filled.Tune, "Quick controls", size, onQuickControls)
                DockButton(Icons.Filled.Settings, "Launcher settings", size, onOpenSettings)
            }
        }
    }
}

@Composable
private fun DockButton(icon: ImageVector, description: String, size: Dp, onClick: () -> Unit) {
    FilledTonalIconButton(onClick = onClick, modifier = Modifier.size(size)) {
        Icon(icon, description, Modifier.size(size * 0.5f))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DockApp(app: AppEntry, size: Dp, onLaunch: (AppEntry) -> Unit, onRemove: (AppEntry) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Box {
        Image(
            app.icon,
            contentDescription = app.label,
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(16.dp))
                .combinedClickable(onClick = { onLaunch(app) }, onLongClick = { menu = true })
                .padding(4.dp),
        )
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text("Remove ${app.label} from dock") },
                onClick = {
                    menu = false
                    onRemove(app)
                },
            )
        }
    }
}

private val SwipeUpDistance = 40.dp
