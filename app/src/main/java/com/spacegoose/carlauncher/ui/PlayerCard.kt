package com.spacegoose.carlauncher.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.spacegoose.carlauncher.media.NowPlaying
import kotlin.math.cos
import kotlin.math.sin

/**
 * The tall player of the Wide and Cockpit layouts: round album art with the song's progress as a ring around
 * it (a dot rides the end of the ring), the song, the time, and big controls. Placed in a wide, short spot it
 * lays out side by side instead.
 */
@Composable
fun PlayerCard(
    nowPlaying: NowPlaying?,
    wavelengthInstalled: Boolean,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onOpenApp: () -> Unit,
    onOpenNowPlaying: () -> Unit,
    artTint: Color?,
    modifier: Modifier = Modifier,
) {
    val accent by animateColorAsState(artTint ?: MaterialTheme.colorScheme.primary, tween(600), label = "player accent")
    val playing = nowPlaying?.isPlaying == true
    val position = rememberSongPosition(nowPlaying)
    val fraction = nowPlaying?.takeIf { it.durationMs > 0 }?.let { (position.toFloat() / it.durationMs).coerceIn(0f, 1f) } ?: 0f

    DashCard(modifier, glow = if (nowPlaying != null) accent else Color.Unspecified) {
        BoxWithConstraints(Modifier.fillMaxSize().swipeToSkip(nowPlaying != null, onNext, onPrevious)) {
            val tall = maxHeight >= maxWidth * 0.9f
            val small = fitText(maxWidth, maxHeight, chars = 18, heightFraction = 0.04f, max = 16.dp)
            val title = fitText(if (tall) maxWidth else maxWidth * 0.55f, maxHeight, chars = 16, heightFraction = if (tall) 0.06f else 0.14f, max = 30.dp)
            val sub = fitText(if (tall) maxWidth else maxWidth * 0.55f, maxHeight, chars = 20, heightFraction = if (tall) 0.045f else 0.1f, max = 22.dp)
            val ring = if (tall) minOf(maxWidth * 0.86f, maxHeight * 0.5f) else minOf(maxHeight, maxWidth * 0.42f)
            val control = if (tall) minOf(maxWidth / 4.2f, maxHeight * 0.13f, LocalCarSizes.current.mediaControlMax)
            else minOf(maxHeight * 0.3f, maxWidth * 0.12f, LocalCarSizes.current.mediaControlMax)

            @Composable
            fun Header() = Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("NOW PLAYING", fontSize = small, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                Text(
                    (nowPlaying?.appLabel ?: if (wavelengthInstalled) "Wavelength" else "Media").uppercase(),
                    fontSize = small, fontWeight = FontWeight.Bold, color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }

            @Composable
            fun Song(align: TextAlign) {
                Text(
                    nowPlaying?.title ?: "Nothing playing",
                    fontSize = title, lineHeight = title * 1.15f, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = align,
                    modifier = Modifier.fillMaxWidth().then(
                        if (LocalReducedMotion.current) Modifier else Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                    ),
                )
                Text(
                    nowPlaying?.artist?.ifBlank { null } ?: if (nowPlaying == null) "Start music in any app" else "",
                    fontSize = sub, lineHeight = sub * 1.15f, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = align, modifier = Modifier.fillMaxWidth(),
                )
                if (nowPlaying != null && nowPlaying.durationMs > 0) {
                    Text(
                        "${clock(position)}  /  ${clock(nowPlaying.durationMs)}",
                        fontSize = sub, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = align,
                        style = LocalTextStyle.current.copy(fontFeatureSettings = TabularFigures),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            @Composable
            fun Controls() = Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledTonalIconButton(onClick = onPrevious, enabled = nowPlaying != null, modifier = Modifier.size(control), shape = CircleShape) {
                    Icon(Icons.Filled.SkipPrevious, "Previous", Modifier.size(control * 0.55f))
                }
                FilledIconButton(
                    onClick = { if (nowPlaying == null) onOpenApp() else onPlayPause() },
                    modifier = Modifier.size(control * 1.3f),
                    shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = accent, contentColor = Color.Black),
                ) {
                    Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (playing) "Pause" else "Play", Modifier.size(control * 0.7f))
                }
                FilledTonalIconButton(onClick = onNext, enabled = nowPlaying != null, modifier = Modifier.size(control), shape = CircleShape) {
                    Icon(Icons.Filled.SkipNext, "Next", Modifier.size(control * 0.55f))
                }
            }

            val art = @Composable {
                RingArt(nowPlaying, fraction, accent, ring, onClick = if (nowPlaying != null) onOpenNowPlaying else onOpenApp)
            }
            if (tall) {
                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceBetween) {
                    Header()
                    art()
                    Column(horizontalAlignment = Alignment.CenterHorizontally) { Song(TextAlign.Center) }
                    Controls()
                }
            } else {
                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    art()
                    Column(
                        Modifier.weight(1f).padding(start = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
                    ) {
                        Header()
                        Song(TextAlign.Start)
                        Controls()
                    }
                }
            }
        }
    }
}

/** Round album art inside a ring that fills as the song plays. */
@Composable
private fun RingArt(nowPlaying: NowPlaying?, fraction: Float, accent: Color, size: Dp, onClick: () -> Unit) {
    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = this.size.minDimension * 0.022f
            val d = this.size.minDimension - stroke * 3
            val topLeft = Offset((this.size.width - d) / 2, (this.size.height - d) / 2)
            drawArc(track, 0f, 360f, false, topLeft, Size(d, d), style = Stroke(stroke))
            if (fraction > 0f) {
                drawArc(accent, -90f, 360f * fraction, false, topLeft, Size(d, d), style = Stroke(stroke, cap = StrokeCap.Round))
                val angle = Math.toRadians((-90f + 360f * fraction).toDouble())
                val r = d / 2
                drawCircle(accent, stroke * 1.4f, Offset(center.x + r * cos(angle).toFloat(), center.y + r * sin(angle).toFloat()))
            }
        }
        val inner = size * 0.84f
        Box(
            Modifier
                .size(inner)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(accent, accent.copy(alpha = 0.55f))))
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Crossfade(nowPlaying?.art, animationSpec = tween(600), label = "ring art") { art ->
                if (art != null) {
                    Image(art.asImageBitmap(), "Album art, opens the full-screen player", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                } else {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.MusicNote, "Open the music app", Modifier.size(inner * 0.4f), tint = Color.White)
                    }
                }
            }
        }
    }
}

/** 68000 -> "1:08". */
internal fun clock(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}
