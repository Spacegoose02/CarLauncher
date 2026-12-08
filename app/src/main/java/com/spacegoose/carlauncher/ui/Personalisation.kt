package com.spacegoose.carlauncher.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.spacegoose.carlauncher.R
import com.spacegoose.carlauncher.settings.BackgroundStyle
import com.spacegoose.carlauncher.settings.DisplayFont
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The typeface for the big numbers; null is the theme's own. */
val LocalDisplayFont = staticCompositionLocalOf<FontFamily?> { null }

// Orbitron and Exo 2 are variable fonts: each weight here is drawn from the one file.
private val Orbitron = FontFamily(
    Font(R.font.orbitron, FontWeight.Normal),
    Font(R.font.orbitron, FontWeight.Medium),
    Font(R.font.orbitron, FontWeight.SemiBold),
)
private val Exo = FontFamily(
    Font(R.font.exo2, FontWeight.ExtraLight),
    Font(R.font.exo2, FontWeight.Light),
    Font(R.font.exo2, FontWeight.Normal),
    Font(R.font.exo2, FontWeight.Medium),
)
private val Rajdhani = FontFamily(
    Font(R.font.rajdhani_light, FontWeight.Light),
    Font(R.font.rajdhani_medium, FontWeight.Medium),
)

val DisplayFont.family: FontFamily?
    get() = when (this) {
        DisplayFont.STANDARD -> null
        DisplayFont.ORBITRON -> Orbitron
        DisplayFont.EXO -> Exo
        DisplayFont.RAJDHANI -> Rajdhani
    }

private const val DriftMs = 60_000

/**
 * The wallpaper behind the cards (under the music glow). The moving ones drift slowly and are drawn without
 * recomposing; with reduced motion (driving) they hold still. A dark wash keeps the cards readable.
 */
@Composable
fun WallpaperLayer(style: BackgroundStyle, photo: ImageBitmap?, accent: Color, modifier: Modifier = Modifier) {
    val background = MaterialTheme.colorScheme.background
    val dark = background.luminance() < 0.2f
    val wash = background.copy(alpha = if (dark) 0.55f else 0.45f)
    val still = LocalReducedMotion.current || LocalLightEffects.current
    when (style) {
        BackgroundStyle.PLAIN -> Unit
        BackgroundStyle.DEVICE -> Box(modifier.fillMaxSize().background(wash))
        BackgroundStyle.PHOTO -> Box(modifier.fillMaxSize().background(background)) {
            if (photo != null) Image(photo, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Box(Modifier.fillMaxSize().background(wash))
        }
        BackgroundStyle.AURORA, BackgroundStyle.SUNSET -> {
            val colors = if (style == BackgroundStyle.AURORA) {
                listOf(accent, shiftHue(accent, 70f), shiftHue(accent, -60f))
            } else {
                listOf(Color(0xFFFF7A45), Color(0xFFE0407B), Color(0xFF4B3A9E))
            }
            val phase: State<Float> = if (still) {
                remember { mutableFloatStateOf(0.15f) }
            } else {
                rememberInfiniteTransition(label = "wallpaper").animateFloat(
                    0f, 1f, infiniteRepeatable(tween(DriftMs, easing = LinearEasing), RepeatMode.Restart), label = "drift",
                )
            }
            val glow = if (dark) 0.42f else 0.5f
            Box(
                modifier
                    .fillMaxSize()
                    .background(background)
                    .drawBehind {
                        val t = phase.value * 2 * PI
                        colors.forEachIndexed { i, c ->
                            // Each blob circles its own corner of the screen at its own pace.
                            val a = t * (1 + i * 0.5) + i * 2.1
                            val center = Offset(
                                size.width * (0.2f + 0.6f * (i / 2f) + 0.12f * cos(a).toFloat()),
                                size.height * (if (i == 1) 0.8f else 0.25f) + size.height * 0.12f * sin(a).toFloat(),
                            )
                            drawRect(
                                Brush.radialGradient(
                                    listOf(c.copy(alpha = glow), Color.Transparent),
                                    center = center,
                                    radius = size.maxDimension * 0.55f,
                                ),
                            )
                        }
                        drawRect(wash.copy(alpha = wash.alpha * 0.6f))
                    },
            )
        }
    }
}

private fun shiftHue(c: Color, degrees: Float): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.RGBToHSV((c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt(), hsv)
    hsv[0] = (hsv[0] + degrees + 360f) % 360f
    return Color(android.graphics.Color.HSVToColor(hsv))
}
