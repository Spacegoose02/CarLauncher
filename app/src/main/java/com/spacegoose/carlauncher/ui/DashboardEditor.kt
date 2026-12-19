package com.spacegoose.carlauncher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.UnfoldLess
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.spacegoose.carlauncher.layout.CardPos
import com.spacegoose.carlauncher.layout.DashboardLayout
import com.spacegoose.carlauncher.layout.LayoutEditor
import com.spacegoose.carlauncher.layout.MoveDirection
import com.spacegoose.carlauncher.layout.WidgetType

/** How a module is named while editing. */
val WidgetType.label: String
    get() = when (this) {
        WidgetType.CLOCK -> "Clock"
        WidgetType.SPEEDOMETER -> "Speed"
        WidgetType.MEDIA -> "Music"
        WidgetType.WAVELENGTH_WIDGET -> "Wavelength widget"
        WidgetType.MAP -> "Map"
        WidgetType.WEATHER -> "Weather"
        WidgetType.SPORTS -> "Scores"
        WidgetType.PHONE -> "Phone"
        WidgetType.CAR_DATA -> "Car data"
        WidgetType.TRIP -> "Trip"
        WidgetType.MAINTENANCE -> "Maintenance"
        WidgetType.MY_CAR -> "My car"
        WidgetType.PLAYER -> "Tall player"
        WidgetType.GAUGE -> "Dial speedometer"
    }

private val EditButton = 40.dp

/**
 * Drawn over a card while editing: it blocks the card's own buttons and offers move, taller, shorter and remove.
 * Swiping still reaches the pager underneath, so other pages can be edited too.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditCardOverlay(
    type: WidgetType,
    pos: CardPos,
    layout: DashboardLayout,
    onEdit: ((DashboardLayout) -> DashboardLayout) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .background(Color.Black.copy(alpha = 0.55f), CardShape)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(8.dp)) {
            Text(
                type.label,
                color = Color.White,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(bottom = 6.dp),
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                MoveButton(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Move left", layout, pos, MoveDirection.LEFT, onEdit)
                MoveButton(Icons.Filled.KeyboardArrowUp, "Move up", layout, pos, MoveDirection.UP, onEdit)
                MoveButton(Icons.Filled.KeyboardArrowDown, "Move down", layout, pos, MoveDirection.DOWN, onEdit)
                MoveButton(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Move right", layout, pos, MoveDirection.RIGHT, onEdit)
                EditIcon(Icons.Filled.UnfoldMore, "Taller") { onEdit { LayoutEditor.resizeRow(it, pos, taller = true) } }
                EditIcon(Icons.Filled.UnfoldLess, "Shorter") { onEdit { LayoutEditor.resizeRow(it, pos, taller = false) } }
                EditIcon(Icons.Filled.Close, "Remove ${type.label}", danger = true) { onEdit { LayoutEditor.remove(it, pos) } }
            }
        }
    }
}

@Composable
private fun MoveButton(
    icon: ImageVector,
    description: String,
    layout: DashboardLayout,
    pos: CardPos,
    dir: MoveDirection,
    onEdit: ((DashboardLayout) -> DashboardLayout) -> Unit,
) {
    EditIcon(icon, description, enabled = LayoutEditor.canMove(layout, pos, dir)) { onEdit { LayoutEditor.move(it, pos, dir) } }
}

@Composable
private fun EditIcon(
    icon: ImageVector,
    description: String,
    enabled: Boolean = true,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    FilledTonalIconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(EditButton)) {
        Icon(icon, description, tint = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSecondaryContainer)
    }
}

/** Under each card column while editing: narrower, add a card, wider. */
@Composable
fun EditColumnFooter(
    layout: DashboardLayout,
    page: Int,
    slot: Int,
    onEdit: ((DashboardLayout) -> DashboardLayout) -> Unit,
    modifier: Modifier = Modifier,
) {
    var picking by remember { mutableStateOf(false) }
    val addable = LayoutEditor.addable(layout, page)
    Row(
        modifier.fillMaxWidth().height(EditButton),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EditIcon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Narrower column") {
            onEdit { LayoutEditor.resizeColumn(it, slot, wider = false) }
        }
        Box(Modifier.weight(1f)) {
            FilledTonalButton(onClick = { picking = true }, enabled = addable.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.Add, null, Modifier.size(18.dp))
                Text("Add card", maxLines = 1, modifier = Modifier.padding(start = 6.dp))
            }
            DropdownMenu(expanded = picking, onDismissRequest = { picking = false }) {
                addable.forEach { type ->
                    DropdownMenuItem(
                        text = { Text(type.label) },
                        onClick = {
                            picking = false
                            onEdit { LayoutEditor.add(it, page, slot, type) }
                        },
                    )
                }
            }
        }
        EditIcon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Wider column") {
            onEdit { LayoutEditor.resizeColumn(it, slot, wider = true) }
        }
    }
}

/** Takes the dock's place while editing. */
@Composable
fun EditBar(
    layout: DashboardLayout,
    page: Int,
    onAddPage: () -> Unit,
    onDeletePage: () -> Unit,
    onReset: () -> Unit,
    onCancel: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(modifier, shape = androidx.compose.foundation.shape.RoundedCornerShape(28.dp), color = glassSurface(), border = glassEdge()) {
        Row(
            Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text("Editing page ${page + 1} of ${layout.pageCount}", fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text(
                    "Swipe the cards sideways for other pages",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            OutlinedButton(onClick = onAddPage, enabled = layout.slots.isNotEmpty() && layout.pageCount < LayoutEditor.MAX_PAGES) {
                Text("Add page", maxLines = 1)
            }
            if (page > 0) OutlinedButton(onClick = onDeletePage) { Text("Delete page", maxLines = 1) }
            TextButton(onClick = onReset) { Text("Reset", maxLines = 1) }
            TextButton(onClick = onCancel) { Text("Cancel", maxLines = 1) }
            Button(onClick = onDone) { Text("Done", maxLines = 1) }
        }
    }
}

/** A card that won't show until it's set up (the Wavelength widget, car data), so it can still be placed. */
@Composable
fun NotSetUpCard(type: WidgetType, modifier: Modifier = Modifier) {
    DashCard(modifier) {
        Text(
            "${type.label}\nShows once it's set up in Settings",
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.Center).padding(12.dp),
        )
    }
}
