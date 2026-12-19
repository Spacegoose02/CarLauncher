package com.spacegoose.carlauncher.notifications

import android.content.Context
import android.media.AudioAttributes
import android.speech.tts.TextToSpeech

/**
 * Reads messages out loud with the device's text-to-speech voice, ducking the music while it talks.
 * The engine starts on first use, so there's no cost until a message is read.
 */
class Speaker(context: Context) {
    private val appContext = context.applicationContext
    private var tts: TextToSpeech? = null
    private var ready = false
    private var pending: String? = null

    fun speak(text: String) = speak(text, TextToSpeech.QUEUE_FLUSH)

    /** Speaks after whatever is being said now, rather than cutting it off: for car alerts. */
    fun say(text: String) = speak(text, TextToSpeech.QUEUE_ADD)

    private fun speak(text: String, mode: Int) {
        val engine = tts
        if (engine != null && ready) {
            engine.speak(text, mode, null, "msg")
            return
        }
        pending = if (mode == TextToSpeech.QUEUE_ADD && pending != null) "$pending $text" else text
        if (engine == null) {
            tts = TextToSpeech(appContext) { status ->
                ready = status == TextToSpeech.SUCCESS
                if (ready) {
                    tts?.setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    pending?.let { tts?.speak(it, TextToSpeech.QUEUE_FLUSH, null, "msg") }
                }
                pending = null
            }
        }
    }

    fun stop() {
        tts?.stop()
    }
}
