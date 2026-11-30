package com.spacegoose.carlauncher.notifications

import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Bundle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * What the notification listener has picked up, for the dashboard to show. The listener runs as its own
 * service, so this is a process-wide holder rather than something the view model owns.
 */
object NotificationHub {
    private val _navigation = MutableStateFlow<NavInstruction?>(null)
    /** The current turn-by-turn instruction, or null when nothing is navigating. */
    val navigation: StateFlow<NavInstruction?> = _navigation.asStateFlow()

    /** The notification key [navigation] came from, so its removal clears it. */
    @Volatile internal var navigationKey: String? = null

    internal fun setNavigation(key: String, value: NavInstruction) {
        navigationKey = key
        _navigation.value = value
    }

    internal fun clearNavigation(key: String?) {
        if (key == null || key == navigationKey) {
            navigationKey = null
            _navigation.value = null
        }
    }

    // ---- Messages ----

    private val _messages = MutableStateFlow<List<IncomingMessage>>(emptyList())
    /** Messages from messaging apps that are still in the notification shade. */
    val messages: StateFlow<List<IncomingMessage>> = _messages.asStateFlow()

    /** The inline-reply button of each message's notification, by notification key. */
    private val replies = java.util.concurrent.ConcurrentHashMap<String, Pair<PendingIntent, RemoteInput>>()

    internal fun putMessage(message: IncomingMessage, reply: Pair<PendingIntent, RemoteInput>?) {
        if (reply != null) replies[message.key] = reply else replies.remove(message.key)
        _messages.value = _messages.value.filter { it.key != message.key } + message
    }

    internal fun removeMessage(key: String) {
        replies.remove(key)
        if (_messages.value.any { it.key == key }) _messages.value = _messages.value.filter { it.key != key }
    }

    /** Hides a message chip in the launcher; the notification itself stays on the phone. */
    fun dismissMessage(key: String) = removeMessage(key)

    /** Sends [text] through the app's own reply button. False when the app has none or refused it. */
    fun reply(context: Context, key: String, text: String): Boolean {
        val (intent, input) = replies[key] ?: return false
        val fill = Intent()
        RemoteInput.addResultsToIntent(arrayOf(input), fill, Bundle().apply { putCharSequence(input.resultKey, text) })
        return try {
            intent.send(context, 0, fill)
            removeMessage(key)
            true
        } catch (e: PendingIntent.CanceledException) {
            false
        }
    }

    // ---- Calls ----

    private val _call = MutableStateFlow<IncomingCall?>(null)
    /** A ringing call, or null. */
    val call: StateFlow<IncomingCall?> = _call.asStateFlow()

    private var answerIntent: PendingIntent? = null
    private var declineIntent: PendingIntent? = null

    internal fun setCall(call: IncomingCall, answer: PendingIntent?, decline: PendingIntent?) {
        answerIntent = answer
        declineIntent = decline
        _call.value = call
    }

    internal fun clearCall(key: String?) {
        if (key == null || _call.value?.key == key) {
            _call.value = null
            answerIntent = null
            declineIntent = null
        }
    }

    fun answerCall(): Boolean = fire(answerIntent)

    fun declineCall(): Boolean = fire(declineIntent).also { if (it) clearCall(null) }

    private fun fire(intent: PendingIntent?): Boolean = try {
        intent?.send()
        intent != null
    } catch (e: PendingIntent.CanceledException) {
        false
    }
}
