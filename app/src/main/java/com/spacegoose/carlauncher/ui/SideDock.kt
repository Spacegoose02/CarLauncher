package com.spacegoose.carlauncher.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.spacegoose.carlauncher.apps.AppEntry

/**
 * The dock as a column down the left edge (the Wide layout): every button gets its name under it, so it reads
 * without knowing the icons. The map, voice and all apps stay put at the top and bottom; the apps between scroll
 * when there are more than fit.
 */
@Composable
fun SideDock(
    apps: List<AppEntry>,
    onOpenDrawer: () -> Unit,
    onOpenMap: () -> Unit,
    onLaunch: (AppEntry) -> Unit,
    onRemove: (AppEntry) -> Unit,
    modifier: Modifier = Modifier,
    onVoice: (() -> Unit)? = null,
    onLongPress: (() -> Unit)? = null,
    /** With more than one home page, dots at the bottom show which one is up. */
    pageCount: Int = 1,
    page: Int = 0,
) {
    val longPress by rememberUpdatedState(onLongPress)
    Surface(
        modifier.pointerInput(onLongPress != null) {
            if (onLongPress != null) detectTapGestures(onLongPress = { longPress?.invoke() })
        },
        shape = RoundedCornerShape(28.dp),
        color = glassSurface(),
        border = glassEdge(),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(vertical = 12.dp, horizontal = 6.dp)) {
            val size = (maxWidth - 24.dp).coerceIn(44.dp, TouchTarget)
            val label = with(LocalDensity.current) { (size * 0.22f).coerceIn(11.dp, 16.dp).toSp() }
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                SideButton(Icons.Filled.Navigation, "Map", size, label, onOpenMap)
                if (onVoice != null) SideButton(Icons.Filled.Mic, "Voice", size, label, onVoice, accent = true)
                LazyColumn(
                    Modifier.weight(1f).fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                ) {
                    items(apps, key = { it.key }) { app -> SideApp(app, size, label, onLaunch, onRemove) }
                }
                if (pageCount > 1) {
                    Text("${page + 1} / $pageCount", fontSize = label, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                SideButton(Icons.Filled.Apps, "Apps", size, label, onOpenDrawer)
            }
        }
    }
}

@Composable
private fun SideButton(
    icon: ImageVector,
    name: String,
    size: Dp,
    label: androidx.compose.ui.unit.TextUnit,
    onClick: () -> Unit,
    accent: Boolean = false,
) {
    Column(Modifier.padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (accent) {
            FilledIconButton(onClick = onClick, modifier = Modifier.size(size), shape = CircleShape) {
                Icon(icon, name, Modifier.size(size * 0.5f))
            }
        } else {
            FilledTonalIconButton(onClick = onClick, modifier = Modifier.size(size), shape = CircleShape) {
                Icon(icon, name, Modifier.size(size * 0.5f))
            }
        }
        Text(name, fontSize = label, maxLines = 1, color = MaterialTheme.colorScheme.onSurface)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SideApp(
    app: AppEntry,
    size: Dp,
    label: androidx.compose.ui.unit.TextUnit,
    onLaunch: (AppEntry) -> Unit,
    onRemove: (AppEntry) -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Box {
        Column(
            Modifier
                .clip(RoundedCornerShape(16.dp))
                .combinedClickable(onClick = { onLaunch(app) }, onLongClick = { menu = true })
                .padding(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Image(app.icon, contentDescription = null, modifier = Modifier.size(size))
            Text(
                app.label,
                fontSize = label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.size(width = size + 16.dp, height = with(LocalDensity.current) { label.toDp() * 1.4f }),
            )
        }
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
