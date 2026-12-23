package com.spacegoose.carlauncher.notifications

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Reads messages out loud with the device's text-to-speech voice, ducking the music while it talks.
 * The engine starts on first use, so there's no cost until a message is read.
 */
class Speaker(context: Context) {
    private val appContext = context.applicationContext
    private var tts: TextToSpeech? = null
    private var ready = false
    private var pending: String? = null
    private var failed = false

    /** Told once when nothing is left to say, however that came about. */
    private var whenQuiet: (() -> Unit)? = null

    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    // Holding this focus is what makes Android (or the music app) turn the music down.
    private val audio = appContext.getSystemService(AudioManager::class.java)
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(attributes)
        .build()
    private val talking = SpeechTracker()
    private val handler = Handler(Looper.getMainLooper())
    private val release = Runnable {
        talking.clear()
        audio?.abandonAudioFocusRequest(focus)
        val told = whenQuiet
        whenQuiet = null
        told?.invoke()
    }

    fun speak(text: String) = speak(text, TextToSpeech.QUEUE_FLUSH)

    /** Speaks after whatever is being said now, rather than cutting it off: for car alerts. */
    fun say(text: String) = speak(text, TextToSpeech.QUEUE_ADD)

    /**
     * Speaks and comes back once it has all been said, or straight away when this device can't speak. Cancelling
     * stops the voice. Call on the main thread.
     */
    suspend fun speakAndWait(text: String) {
        if (failed || text.isBlank()) return
        withTimeoutOrNull(RELEASE_AFTER_MS + text.length * RELEASE_PER_CHAR_MS) {
            suspendCancellableCoroutine { waiting ->
                val told = { if (waiting.isActive) waiting.resume(Unit) }
                whenQuiet = told
                waiting.invokeOnCancellation {
                    handler.post {
                        // Not when something newer is being said already.
                        if (whenQuiet === told) {
                            whenQuiet = null
                            stop()
                        }
                    }
                }
                speak(text)
            }
        }
    }

    private fun speak(text: String, mode: Int) {
        val engine = tts
        if (engine != null && ready) {
            utter(engine, text, mode)
            return
        }
        pending = if (mode == TextToSpeech.QUEUE_ADD && pending != null) "$pending $text" else text
        if (engine == null) {
            tts = TextToSpeech(appContext) { status ->
                ready = status == TextToSpeech.SUCCESS
                if (ready) {
                    tts?.setAudioAttributes(attributes)
                    tts?.setOnUtteranceProgressListener(progress)
                    pending?.let { text -> tts?.let { utter(it, text, TextToSpeech.QUEUE_FLUSH) } }
                } else {
                    failed = true
                    handler.post(release)
                }
                pending = null
            }
        }
    }

    private fun utter(engine: TextToSpeech, text: String, mode: Int) {
        val id = talking.begin()
        audio?.requestAudioFocus(focus)
        // In case the engine dies without reporting back: never leave the music turned down.
        handler.removeCallbacks(release)
        handler.postDelayed(release, RELEASE_AFTER_MS + text.length * RELEASE_PER_CHAR_MS)
        if (engine.speak(text, mode, null, id) != TextToSpeech.SUCCESS) finished(id)
    }

    private val progress = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) = Unit
        override fun onDone(utteranceId: String?) = finished(utteranceId)
        override fun onStop(utteranceId: String?, interrupted: Boolean) = finished(utteranceId)
        override fun onError(utteranceId: String?, errorCode: Int) = finished(utteranceId)

        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) = finished(utteranceId)
    }

    /** Comes in on the speech engine's thread. */
    private fun finished(id: String?) {
        handler.post {
            if (talking.end(id)) {
                handler.removeCallbacks(release)
                release.run()
            }
        }
    }

    fun stop() {
        pending = null
        tts?.stop()
        handler.removeCallbacks(release)
        release.run()
    }

    private companion object {
        const val RELEASE_AFTER_MS = 20_000L
        const val RELEASE_PER_CHAR_MS = 150L
    }
}
