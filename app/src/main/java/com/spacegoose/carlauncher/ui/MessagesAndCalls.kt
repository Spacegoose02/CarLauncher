package com.spacegoose.carlauncher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spacegoose.carlauncher.notifications.IncomingCall
import com.spacegoose.carlauncher.notifications.IncomingMessage
import com.spacegoose.carlauncher.notifications.Messages

/**
 * A message opened from its chip: who it's from, the text, a big "Read aloud" button and one-tap replies.
 * In driving mode the text itself is hidden, so the only way to take it in is to listen.
 */
@Composable
fun MessagePanel(
    message: IncomingMessage,
    driving: Boolean,
    onReadAloud: () -> Unit,
    onReply: (String) -> Unit,
    onDismiss: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.55f))
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClose),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            Modifier
                .widthIn(max = 720.dp)
                .fillMaxWidth(0.9f)
                .padding(16.dp)
                .clickable(remember { MutableInteractionSource() }, indication = null) {},
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(Modifier.padding(24.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(message.appLabel.uppercase(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        Text(message.sender, style = MaterialTheme.typography.headlineMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    FilledTonalIconButton(onClick = onClose, modifier = Modifier.size(TouchTarget)) {
                        Icon(Icons.Filled.Close, "Close", Modifier.size(TouchTarget * 0.45f))
                    }
                }
                if (driving) {
                    Text(
                        "Text is hidden while driving. Tap Read aloud to hear it.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(message.text, style = MaterialTheme.typography.titleMedium)
                }
                Button(onClick = onReadAloud, modifier = Modifier.fillMaxWidth().heightIn(min = TouchTarget)) {
                    Icon(Icons.AutoMirrored.Filled.VolumeUp, null)
                    Spacer(Modifier.size(10.dp))
                    Text("Read aloud", fontSize = 20.sp)
                }
                if (message.canReply) {
                    Text("Quick reply", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Messages.QUICK_REPLIES.chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            pair.forEach { reply ->
                                FilledTonalButton(
                                    onClick = { onReply(reply) },
                                    modifier = Modifier.weight(1f).heightIn(min = TouchTarget),
                                ) { Text(reply, maxLines = 2, textAlign = TextAlign.Center) }
                            }
                        }
                    }
                }
                FilledTonalButton(onClick = onDismiss, modifier = Modifier.heightIn(min = TouchTarget - 8.dp)) {
                    Text("Dismiss")
                }
            }
        }
    }
}

/** A ringing call: the caller's name huge, and answer and decline buttons big enough to hit without looking. */
@Composable
fun IncomingCallScreen(call: IncomingCall, onAnswer: () -> Unit, onDecline: () -> Unit, modifier: Modifier = Modifier) {
    val button = (TouchTarget * 1.6f)
    Box(
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.96f))
            .clickable(remember { MutableInteractionSource() }, indication = null) {},
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("INCOMING CALL", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Text(
                call.caller,
                fontSize = 48.sp,
                lineHeight = 52.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
            Text(call.appLabel, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(24.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(72.dp)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    FilledIconButton(
                        onClick = onDecline,
                        modifier = Modifier.size(button),
                        shape = CircleShape,
                        colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color(0xFFE53935), contentColor = Color.White),
                    ) { Icon(Icons.Filled.CallEnd, "Decline", Modifier.size(button * 0.45f)) }
                    Text("Decline", style = MaterialTheme.typography.titleMedium)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    FilledIconButton(
                        onClick = onAnswer,
                        modifier = Modifier.size(button),
                        shape = CircleShape,
                        colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color(0xFF43A047), contentColor = Color.White),
                    ) { Icon(Icons.Filled.Call, "Answer", Modifier.size(button * 0.45f)) }
                    Text("Answer", style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}
