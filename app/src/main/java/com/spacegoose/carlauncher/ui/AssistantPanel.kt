package com.spacegoose.carlauncher.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.Button
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spacegoose.carlauncher.assistant.AssistantState

/**
 * The Claude voice assistant along the bottom of the dashboard: what it heard, what it's doing and its reply, all of
 * which is also spoken, with big Yes and No buttons when it asks before doing something.
 */
@Composable
fun AssistantPanel(
    state: AssistantState,
    onTalk: () -> Unit,
    onAnswer: (Boolean) -> Unit,
    onDeviceAssistant: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        // Swallow taps so nothing behind the panel reacts.
        modifier.fillMaxWidth().clickable(remember { MutableInteractionSource() }, indication = null) {},
        shape = CardShape,
        color = MaterialTheme.colorScheme.surface,
        border = glassEdge(),
        shadowElevation = 12.dp,
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                FilledIconButton(onClick = onTalk, modifier = Modifier.size(TouchTarget)) {
                    Icon(Icons.Filled.Mic, "Talk again", Modifier.size(TouchTarget * 0.5f))
                }
                Column(Modifier.weight(1f)) {
                    Text(title(state), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    heard(state)?.let {
                        Text(it, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                FilledTonalIconButton(onClick = onClose, modifier = Modifier.size(TouchTarget)) {
                    Icon(Icons.Filled.Close, "Close", Modifier.size(TouchTarget * 0.45f))
                }
            }
            answer(state)?.let {
                Text(
                    it,
                    fontSize = 22.sp,
                    lineHeight = 30.sp,
                    modifier = Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState()),
                )
            }
            when (state) {
                is AssistantState.Confirming -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FilledTonalButton(onClick = { onAnswer(false) }, modifier = Modifier.weight(1f).heightIn(min = TouchTarget)) {
                        Text("No", fontSize = 22.sp)
                    }
                    Button(onClick = { onAnswer(true) }, modifier = Modifier.weight(1f).heightIn(min = TouchTarget)) {
                        Text("Yes", fontSize = 22.sp)
                    }
                }
                is AssistantState.Problem -> FilledTonalButton(onClick = onDeviceAssistant, modifier = Modifier.heightIn(min = TouchTarget)) {
                    Text("Use this device's assistant", fontSize = 18.sp)
                }
                else -> Unit
            }
        }
    }
}

private fun title(s: AssistantState) = when (s) {
    is AssistantState.Listening -> "LISTENING"
    is AssistantState.Thinking -> "WORKING ON IT"
    is AssistantState.Confirming -> "SAY YES OR NO"
    is AssistantState.Replying -> "CLAUDE"
    is AssistantState.Problem -> "CLAUDE"
}

private fun heard(s: AssistantState): String? = when (s) {
    is AssistantState.Listening -> s.partial.ifEmpty { "Go ahead" }
    is AssistantState.Thinking -> s.heard
    is AssistantState.Replying -> s.heard
    is AssistantState.Confirming, is AssistantState.Problem -> null
}

private fun answer(s: AssistantState): String? = when (s) {
    is AssistantState.Confirming -> s.question
    is AssistantState.Replying -> s.reply
    is AssistantState.Problem -> s.message
    is AssistantState.Listening, is AssistantState.Thinking -> null
}
