package com.spacegoose.carlauncher.ui

import android.media.AudioManager
import android.media.MediaPlayer
import android.widget.VideoView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import com.spacegoose.carlauncher.extras.Extras
import com.spacegoose.carlauncher.extras.VideoFile

/**
 * Videos in the map box, from a folder on the tablet, an SD card or a USB stick (picked in settings). They stop
 * and the picture goes away whenever the car is moving, and come back where they were once it's parked.
 */
@Composable
fun VideoPane(moving: Boolean, onOpenMap: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val extras = remember { Extras.get(context) }
    val s by extras.state.collectAsStateWithLifecycle()
    var videos by remember { mutableStateOf<List<VideoFile>?>(null) }
    LaunchedEffect(s.videoFolder) { videos = extras.videos.list(s.videoFolder) }
    var index by rememberSaveable { mutableIntStateOf(0) }
    var wantPlaying by rememberSaveable { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var controlsShown by remember { mutableStateOf(true) }
    var touches by remember { mutableIntStateOf(0) }
    LaunchedEffect(touches, wantPlaying) {
        controlsShown = true
        if (wantPlaying) {
            delay(4_000)
            controlsShown = false
        }
    }
    val list = videos.orEmpty()
    val current = list.getOrNull(index.coerceIn(0, (list.size - 1).coerceAtLeast(0)))

    Surface(modifier, shape = CardShape, color = Color.Black) {
        Box(Modifier.fillMaxSize().clickable { touches++ }, contentAlignment = Alignment.Center) {
            when {
                s.videoFolder.isBlank() -> Message("Pick a folder of videos in Settings, under Videos in the map box.", onOpenMap)
                videos == null -> Message("Looking for videos...", onOpenMap)
                list.isEmpty() -> Message("No videos found in ${s.videoFolderName.ifBlank { "the folder" }}. Is the USB stick in?", onOpenMap)
                moving -> Message("Videos pause while the car is moving.", onOpenMap)
                current != null -> {
                    Player(
                        video = current,
                        play = wantPlaying,
                        sound = s.videoSound,
                        onEnded = { index = (index + 1) % list.size },
                        onError = { error = "Can't play ${current.name}." },
                        modifier = Modifier.fillMaxSize(),
                    )
                    error?.let { Text(it, color = Color.White, modifier = Modifier.align(Alignment.TopCenter).padding(16.dp)) }
                    if (controlsShown || !wantPlaying) {
                        Controls(
                            title = current.name.substringBeforeLast('.'),
                            playing = wantPlaying,
                            sound = s.videoSound,
                            onPrevious = { error = null; index = (index - 1 + list.size) % list.size; touches++ },
                            onPlayPause = { wantPlaying = !wantPlaying; touches++ },
                            onNext = { error = null; index = (index + 1) % list.size; touches++ },
                            onSound = { extras.update { it.copy(videoSound = !it.videoSound) }; touches++ },
                            onOpenMap = onOpenMap,
                            modifier = Modifier.align(Alignment.BottomCenter),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Player(
    video: VideoFile,
    play: Boolean,
    sound: Boolean,
    onEnded: () -> Unit,
    onError: () -> Unit,
    modifier: Modifier,
) {
    val ended by rememberUpdatedState(onEnded)
    val failed by rememberUpdatedState(onError)
    val wantSound by rememberUpdatedState(sound)
    val player = remember { arrayOfNulls<MediaPlayer>(1) }
    Box(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        AndroidView(
            factory = { ctx ->
                VideoView(ctx).apply {
                    setOnPreparedListener { mp ->
                        player[0] = mp
                        val v = if (wantSound) 1f else 0f
                        mp.setVolume(v, v)
                    }
                    setOnCompletionListener { ended() }
                    setOnErrorListener { _, _, _ ->
                        failed()
                        true
                    }
                }
            },
            update = { view ->
                // Without sound, don't take audio focus, so the music keeps playing.
                view.setAudioFocusRequest(if (sound) AudioManager.AUDIOFOCUS_GAIN else AudioManager.AUDIOFOCUS_NONE)
                player[0]?.let { mp -> runCatching { val v = if (sound) 1f else 0f; mp.setVolume(v, v) } }
                if (view.tag != video.uri) {
                    view.tag = video.uri
                    player[0] = null
                    view.setVideoURI(video.uri)
                }
                if (play && !view.isPlaying) view.start() else if (!play && view.isPlaying) view.pause()
            },
            onRelease = { view -> view.stopPlayback() },
        )
    }
}

@Composable
private fun Controls(
    title: String,
    playing: Boolean,
    sound: Boolean,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onSound: () -> Unit,
    onOpenMap: () -> Unit,
    modifier: Modifier,
) {
    Column(
        modifier
            .fillMaxWidth()
            .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp))
            .padding(12.dp),
    ) {
        Text(title, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
            CtlButton(Icons.Filled.SkipPrevious, "Previous video", onPrevious)
            CtlButton(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (playing) "Pause" else "Play", onPlayPause)
            CtlButton(Icons.Filled.SkipNext, "Next video", onNext)
            CtlButton(if (sound) Icons.Filled.VolumeUp else Icons.Filled.VolumeOff, if (sound) "Mute" else "Sound on", onSound)
            Box(Modifier.weight(1f))
            CtlButton(Icons.Filled.Map, "Open the map", onOpenMap)
        }
    }
}

@Composable
private fun CtlButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    FilledTonalIconButton(onClick = onClick, modifier = Modifier.size(TouchTarget)) {
        Icon(icon, label, Modifier.size(32.dp))
    }
}

@Composable
private fun Message(text: String, onOpenMap: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
        Text(text, color = Color.White, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
        Box(Modifier.padding(top = 16.dp)) { CtlButton(Icons.Filled.Map, "Open the map", onOpenMap) }
    }
}
