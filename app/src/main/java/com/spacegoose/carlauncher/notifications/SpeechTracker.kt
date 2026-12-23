package com.spacegoose.carlauncher.notifications

/**
 * Which utterances the voice still has to finish, so the music is turned back up after the last one and not
 * between two. Safe to call from any thread, since the speech engine reports back on its own.
 */
class SpeechTracker {
    private val waiting = mutableSetOf<String>()
    private var count = 0L

    /** A new utterance's id. */
    @Synchronized fun begin(): String = "speech-${count++}".also { waiting += it }

    /** [id] finished, failed or was cut off. True when nothing is left to say. */
    @Synchronized fun end(id: String?): Boolean = waiting.remove(id) && waiting.isEmpty()

    @Synchronized fun clear() = waiting.clear()
}
