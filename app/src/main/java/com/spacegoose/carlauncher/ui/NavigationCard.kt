package com.spacegoose.carlauncher.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.spacegoose.carlauncher.notifications.NavInstruction

/**
 * The next turn from Google Maps, Waze or another navigation app: a big arrow, the distance to it, the
 * instruction and the arrival estimate. While navigating it takes the place of the clock card (or whichever
 * card the dashboard gives it). Tapping it brings the navigation app forward.
 */
@Composable
fun NavigationCard(nav: NavInstruction, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val accent = MaterialTheme.colorScheme.primary
    DashCard(modifier.clickable(onClick = onOpen), glow = accent) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val arrowSize = minOf(maxHeight * 0.8f, maxWidth * 0.34f)
            val textWidth = maxWidth - arrowSize - 16.dp
            val distance = fitText(textWidth, maxHeight, chars = 7, heightFraction = 0.3f, max = 64.dp)
            val step = fitText(textWidth, maxHeight, chars = 16, heightFraction = 0.17f, max = 30.dp)
            val small = fitText(textWidth, maxHeight, chars = 24, heightFraction = 0.12f, max = 18.dp)
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(arrowSize).clip(RoundedCornerShape(20.dp)).background(accent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    val arrow = nav.arrow
                    if (arrow != null) {
                        // Arrows come in each app's own colours; tinting them keeps them crisp on any theme.
                        Image(
                            arrow.asImageBitmap(),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(accent),
                            modifier = Modifier.size(arrowSize * 0.72f),
                        )
                    } else {
                        Icon(Icons.Filled.Navigation, null, tint = accent, modifier = Modifier.size(arrowSize * 0.55f))
                    }
                }
                Spacer(Modifier.width(16.dp))
                // A new instruction fades in, so a change of turn catches the eye without jumping.
                AnimatedContent(
                    nav,
                    transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(200)) },
                    contentKey = { it.instruction + it.distance },
                    label = "nav step",
                ) { n ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
                        if (n.distance != null) {
                            Text(
                                n.distance,
                                fontSize = distance,
                                lineHeight = distance,
                                fontWeight = FontWeight.Bold,
                                fontFamily = LocalDisplayFont.current,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                            )
                        }
                        Text(
                            n.instruction,
                            fontSize = step,
                            lineHeight = step * 1.15f,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            n.eta ?: n.appLabel,
                            fontSize = small,
                            lineHeight = small * 1.15f,
                            color = accent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
