package com.spacegoose.carlauncher.assistant

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Turns speech into words with the device's own speech recognition (Google's on most head units), pausing the music
 * meanwhile so the microphone hears the driver. Call on the main thread.
 */
class SpeechInput(context: Context) : Ears {
    private val app = context.applicationContext
    private val handler = Handler(Looper.getMainLooper())
    private val audio = app.getSystemService(AudioManager::class.java)
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build(),
        )
        .build()

    /** False on head units with no speech recognition installed. */
    fun available(): Boolean = SpeechRecognizer.isRecognitionAvailable(app)

    override suspend fun listen(onPartial: (String) -> Unit): Heard {
        if (!available()) return Heard.Failed(NO_RECOGNITION)
        audio?.requestAudioFocus(focus)
        try {
            // Some recognisers never report back at all.
            return withTimeoutOrNull(GIVE_UP_MS) { recognise(onPartial) } ?: Heard.Failed("Speech recognition didn't answer. Try again.")
        } finally {
            audio?.abandonAudioFocusRequest(focus)
        }
    }

    private suspend fun recognise(onPartial: (String) -> Unit): Heard = suspendCancellableCoroutine { waiting ->
        val recognizer = SpeechRecognizer.createSpeechRecognizer(app)
        fun finish(heard: Heard) {
            if (!waiting.isActive) return
            // Not from inside its own callback.
            handler.post { recognizer.destroy() }
            waiting.resume(heard)
        }
        waiting.invokeOnCancellation {
            handler.post {
                recognizer.cancel()
                recognizer.destroy()
            }
        }
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: Bundle?) = finish(best(results)?.let { Heard.Words(it) } ?: Heard.Nothing)
            override fun onPartialResults(partialResults: Bundle?) {
                if (waiting.isActive) best(partialResults)?.let(onPartial)
            }
            override fun onError(error: Int) = finish(meaning(error))
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
        recognizer.startListening(
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, app.packageName),
        )
    }

    private fun best(results: Bundle?): String? =
        results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }

    private fun meaning(error: Int): Heard = when (error) {
        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> Heard.Nothing
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER ->
            Heard.Failed("Speech recognition needs a signal. Try again in a moment.")
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> Heard.Failed("The microphone isn't allowed for the launcher or its speech recognition app.")
        SpeechRecognizer.ERROR_AUDIO -> Heard.Failed("The microphone didn't work. Another app may be using it.")
        else -> Heard.Failed("Speech recognition didn't work. Try again.")
    }

    companion object {
        const val NO_RECOGNITION = "This device has no speech recognition. Installing the Google app usually adds it."
        private const val GIVE_UP_MS = 30_000L
    }
}
