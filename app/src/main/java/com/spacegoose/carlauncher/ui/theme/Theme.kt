package com.spacegoose.carlauncher.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.spacegoose.carlauncher.config.ServerConfig
import com.spacegoose.carlauncher.config.ThemeDefinition
import com.spacegoose.carlauncher.settings.LauncherSettings
import com.spacegoose.carlauncher.settings.ThemeMode

/** Text sized for a glance from the driver's seat. */
private val CarTypography = Typography().let { t ->
    t.copy(
        displayLarge = t.displayLarge.copy(fontSize = 88.sp, fontWeight = FontWeight.Light),
        displayMedium = t.displayMedium.copy(fontSize = 64.sp, fontWeight = FontWeight.Light),
        headlineMedium = t.headlineMedium.copy(fontSize = 30.sp, fontWeight = FontWeight.Medium),
        titleLarge = t.titleLarge.copy(fontSize = 26.sp, fontWeight = FontWeight.SemiBold),
        titleMedium = t.titleMedium.copy(fontSize = 21.sp),
        bodyLarge = t.bodyLarge.copy(fontSize = 19.sp),
        bodyMedium = t.bodyMedium.copy(fontSize = 17.sp),
        labelLarge = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Medium),
    )
}

/**
 * [serverTheme], when given, is a theme from the config server and replaces the built-in colours.
 * [isNight] is whether the sun is down where the car is, for [ThemeMode.AUTO_SUN].
 */
@Composable
fun CarLauncherTheme(
    settings: LauncherSettings,
    serverTheme: ThemeDefinition? = null,
    isNight: Boolean = false,
    content: @Composable () -> Unit,
) {
    if (serverTheme != null) {
        MaterialTheme(colorScheme = serverTheme.colorScheme(), typography = CarTypography) { WithThemeText(content) }
        return
    }
    val dark = when (settings.themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.AUTO_SUN -> isNight
    }
    val accent = Color(settings.accent.argb)
    val scheme = if (dark && settings.themeMode == ThemeMode.AUTO_SUN) {
        // After sunset: near-black and dimmer text, so the screen doesn't dazzle on a dark road.
        darkColorScheme(
            primary = accent,
            onPrimary = Color.Black,
            secondary = accent,
            background = Color(0xFF000000),
            onBackground = Color(0xFFC9CED6),
            surface = Color(0xFF0C0F14),
            onSurface = Color(0xFFC9CED6),
            surfaceVariant = Color(0xFF161B23),
            onSurfaceVariant = Color(0xFF8A92A0),
        )
    } else if (dark) {
        darkColorScheme(
            primary = accent,
            onPrimary = Color.Black,
            secondary = accent,
            background = Color(0xFF0B0E14),
            onBackground = Color(0xFFECEFF4),
            surface = Color(0xFF151A23),
            onSurface = Color(0xFFECEFF4),
            surfaceVariant = Color(0xFF1F2632),
            onSurfaceVariant = Color(0xFFA9B1C0),
        )
    } else {
        lightColorScheme(
            primary = accent,
            onPrimary = Color.Black,
            secondary = accent,
            background = Color(0xFFEFF2F7),
            onBackground = Color(0xFF12161D),
            surface = Color.White,
            onSurface = Color(0xFF12161D),
            surfaceVariant = Color(0xFFE2E7EF),
            onSurfaceVariant = Color(0xFF4A5363),
        )
    }
    MaterialTheme(colorScheme = scheme, typography = CarTypography) { WithThemeText(content) }
}

/**
 * Text without its own colour follows the theme. Cards draw on a see-through surface, which Material can't match to an
 * "on" colour, so without this their plain text (song titles, contact names) fell back to black.
 */
@Composable
private fun WithThemeText(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground, content = content)
}

/**
 * Swaps the theme's accent for [accent] (the album art's colour) and eases between them, so buttons, switches and
 * highlights across the launcher take on the song's colour. Null keeps the theme's own accent.
 */
@Composable
fun MusicAccentTheme(accent: Color?, content: @Composable () -> Unit) {
    val base = MaterialTheme.colorScheme
    val primary by animateColorAsState(accent ?: base.primary, tween(900), label = "music accent")
    val scheme = remember(base, primary) { base.copy(primary = primary, secondary = primary) }
    MaterialTheme(colorScheme = scheme, typography = MaterialTheme.typography, content = content)
}

private fun ThemeDefinition.colorScheme() = with(colors) {
    fun c(hex: String) = Color(ServerConfig.parseColor(hex) ?: 0xFFFF00FF)
    val accent = c(this.accent)
    if (dark) {
        darkColorScheme(
            primary = accent, onPrimary = c(onAccent), secondary = accent, onSecondary = c(onAccent),
            background = c(background), onBackground = c(text),
            surface = c(surface), onSurface = c(text),
            surfaceVariant = c(surfaceVariant), onSurfaceVariant = c(textSecondary),
            surfaceContainer = c(surface), surfaceContainerHigh = c(surfaceVariant), surfaceContainerHighest = c(surfaceVariant),
            secondaryContainer = c(surfaceVariant), onSecondaryContainer = c(text),
            outline = c(textSecondary),
        )
    } else {
        lightColorScheme(
            primary = accent, onPrimary = c(onAccent), secondary = accent, onSecondary = c(onAccent),
            background = c(background), onBackground = c(text),
            surface = c(surface), onSurface = c(text),
            surfaceVariant = c(surfaceVariant), onSurfaceVariant = c(textSecondary),
            surfaceContainer = c(surface), surfaceContainerHigh = c(surfaceVariant), surfaceContainerHighest = c(surfaceVariant),
            secondaryContainer = c(surfaceVariant), onSecondaryContainer = c(text),
            outline = c(textSecondary),
        )
    }
}
