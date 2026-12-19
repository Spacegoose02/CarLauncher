package com.spacegoose.carlauncher.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import java.util.Calendar

/** "Good morning" and so on, by the hour. Pure, so it can be unit tested. */
fun greetingFor(hour: Int): String = when (hour) {
    in 5..11 -> "Good morning"
    in 12..17 -> "Good afternoon"
    in 18..22 -> "Good evening"
    else -> "Night drive"
}

/**
 * The welcome when the car starts: a ring in the accent colour sweeps round like a dial waking up, the greeting
 * rises in, and the whole thing fades to the dashboard. About two and a half seconds; a tap skips it. While
 * driving (reduced motion) it only fades.
 */
@Composable
fun WelcomeAnimation(onDone: () -> Unit) {
    val done by rememberUpdatedState(onDone)
    val accent = MaterialTheme.colorScheme.primary
    val reduced = LocalReducedMotion.current
    val sweep = remember { Animatable(0f) }
    val text = remember { Animatable(0f) }
    val fade = remember { Animatable(1f) }
    val greeting = remember { greetingFor(Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) }

    LaunchedEffect(Unit) {
        if (reduced) {
            sweep.snapTo(1f)
            text.snapTo(1f)
            delay(900)
        } else coroutineScope {
            listOf(
                async { sweep.animateTo(1f, tween(1300, easing = FastOutSlowInEasing)) },
                async {
                    delay(500)
                    text.animateTo(1f, tween(700, easing = FastOutSlowInEasing))
                },
            ).awaitAll()
            delay(500)
        }
        fade.animateTo(0f, tween(450, easing = LinearEasing))
        done()
    }

    Box(
        Modifier
            .fillMaxSize()
            .alpha(fade.value)
            .background(Color(0xFF05070B))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { done() },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(220.dp)) {
                    val stroke = 10.dp.toPx()
                    val inset = stroke / 2 + 18.dp.toPx()
                    val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
                    val topLeft = Offset(inset, inset)
                    // A soft glow behind the dial.
                    drawCircle(
                        Brush.radialGradient(listOf(accent.copy(alpha = 0.35f * sweep.value), Color.Transparent)),
                        radius = size.minDimension / 2,
                    )
                    drawArc(Color.White.copy(alpha = 0.08f), 135f, 270f, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
                    drawArc(accent, 135f, 270f * sweep.value, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
                    // The needle's tip rides the end of the arc.
                    val angle = Math.toRadians(135.0 + 270.0 * sweep.value)
                    val r = arcSize.width / 2
                    val tip = Offset(center.x + (r * kotlin.math.cos(angle)).toFloat(), center.y + (r * kotlin.math.sin(angle)).toFloat())
                    drawCircle(Color.White, stroke * 0.7f, tip)
                }
                Text(
                    "CAR",
                    color = Color.White.copy(alpha = text.value),
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.displaySmall.copy(fontFamily = LocalDisplayFont.current),
                    modifier = Modifier.scale(0.9f + 0.1f * text.value),
                )
            }
            Text(
                greeting,
                color = Color.White,
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier
                    .padding(top = 20.dp)
                    .alpha(text.value)
                    .padding(top = (16 * (1f - text.value)).dp),
            )
        }
    }
}
