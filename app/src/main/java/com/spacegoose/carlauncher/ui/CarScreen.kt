package com.spacegoose.carlauncher.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** The car screen's tabs. */
enum class CarTab(val label: String) {
    LIVE("Live data"),
    CODES("Engine codes"),
    MAINTENANCE("Maintenance"),
}

/**
 * Everything about the car in one full-screen view: live graphs, trouble codes and the maintenance schedule,
 * switched with chips along the top. [tabs] leaves out the ones that need an OBD-II adapter when there is none.
 */
@Composable
fun CarScreen(
    tab: CarTab,
    tabs: List<CarTab>,
    carName: String,
    onTab: (CarTab) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (CarTab) -> Unit,
) {
    Surface(
        modifier
            .fillMaxSize()
            // Swallow taps so nothing behind the screen reacts.
            .clickable(remember { MutableInteractionSource() }, indication = null) {},
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    carName.ifBlank { "My car" },
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 360.dp),
                )
                Spacer(Modifier.width(20.dp))
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    tabs.forEach { t ->
                        FilterChip(
                            selected = t == tab,
                            onClick = { onTab(t) },
                            label = { Text(t.label, style = MaterialTheme.typography.titleMedium) },
                            modifier = Modifier.heightIn(min = TouchTarget - 12.dp),
                        )
                    }
                }
                FilledTonalIconButton(onClick = onClose, modifier = Modifier.size(TouchTarget)) {
                    Icon(Icons.Filled.Close, "Close")
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth().let { if (tab == CarTab.CODES) it else it.padding(20.dp) }) {
                content(tab)
            }
        }
    }
}
