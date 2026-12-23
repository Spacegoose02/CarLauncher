package com.spacegoose.carlauncher.assistant

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** What the microphone picked up. */
sealed interface Heard {
    data class Words(val text: String) : Heard
    data object Nothing : Heard
    /** The device couldn't listen; [reason] is for the driver. */
    data class Failed(val reason: String) : Heard
}

fun interface Ears {
    /** Listens for one thing said, passing on the words so far as they're recognised. */
    suspend fun listen(onPartial: (String) -> Unit): Heard
}

interface Voice {
    /** Says [text] and comes back when it's been said. */
    suspend fun say(text: String)
    fun stop()
}

/** What the assistant panel shows. */
sealed interface AssistantState {
    data class Listening(val partial: String = "") : AssistantState
    data class Thinking(val heard: String) : AssistantState
    data class Confirming(val question: String) : AssistantState
    data class Replying(val heard: String, val reply: String) : AssistantState
    data class Problem(val message: String) : AssistantState
}

/** Sends words and the car's state to Claude and runs what it asks for; see [ClaudeConversation.ask]. */
interface Brain {
    /** Takes in the car's state, before the microphone pauses the music and changes it. */
    fun prepare()
    suspend fun ask(words: String, run: suspend (AssistantCommand) -> CommandResult): String
    fun forget()
}

/** Carries out a command, asking the driver first through [confirm] where it matters. */
fun interface Hands {
    suspend fun run(command: AssistantCommand, confirm: suspend (String) -> Boolean): CommandResult
}

/**
 * The mic button: listens, asks Claude, does what it says and speaks the reply, then listens again if that was a
 * question. Everything runs on the main thread in [scope].
 */
class CarAssistant(
    private val scope: CoroutineScope,
    private val ears: Ears,
    private val voice: Voice,
    private val brain: Brain,
    private val hands: Hands,
    /** Whether the dashboard is showing: Android gives no microphone to an app behind another. */
    private val onScreen: () -> Boolean,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val _state = MutableStateFlow<AssistantState?>(null)
    /** What to show, or null when the assistant is closed. */
    val state: StateFlow<AssistantState?> = _state.asStateFlow()

    private var job: Job? = null
    private var answer: CompletableDeferred<Boolean>? = null
    private var lastTalk = 0L

    /** The mic button. Pressed while the assistant is busy, it drops that and listens again. */
    fun talk() {
        job?.cancel()
        voice.stop()
        if (clock() - lastTalk > FORGET_AFTER_MS) brain.forget()
        _state.value = AssistantState.Listening()
        job = scope.launch {
            converse()
            _state.value = null
        }
    }

    /** The Yes and No buttons. */
    fun answer(yes: Boolean) {
        answer?.complete(yes)
    }

    fun close() {
        job?.cancel()
        job = null
        if (_state.value != null) voice.stop()
        _state.value = null
    }

    /** The dashboard went behind another app: the microphone is gone, but a reply on its way is still spoken. */
    fun onHidden() {
        when (_state.value) {
            is AssistantState.Listening, is AssistantState.Confirming -> close()
            else -> Unit
        }
    }

    private suspend fun converse() {
        while (true) {
            brain.prepare()
            _state.value = AssistantState.Listening()
            val heard = when (val h = ears.listen { words -> if (_state.value is AssistantState.Listening) _state.value = AssistantState.Listening(words) }) {
                is Heard.Words -> h.text
                Heard.Nothing -> return problem("I didn't hear anything. Tap the mic to try again.", aloud = false)
                is Heard.Failed -> return problem(h.reason)
            }
            _state.value = AssistantState.Thinking(heard)
            lastTalk = clock()

            val results = mutableListOf<CommandResult>()
            var failure: String? = null
            val reply = try {
                brain.ask(heard) { command -> hands.run(command) { question -> confirm(question, heard) }.also { results += it } }
            } catch (e: AssistantException) {
                failure = e.message
                ""
            }
            lastTalk = clock()
            val afterwards = results.mapNotNull { it.afterwards }
            // Messages the launcher reads itself: heard, but never put on the screen or sent to Claude.
            val aloud = results.mapNotNull { it.aloud }
            if (failure != null && afterwards.isEmpty() && aloud.isEmpty()) return problem(failure)

            val spoken = (aloud + reply).filter { it.isNotBlank() }.joinToString(" ")
            if (spoken.isNotEmpty()) {
                _state.value = AssistantState.Replying(heard, reply.ifBlank { "Reading your messages" })
                voice.say(spoken)
            }
            if (afterwards.isNotEmpty()) {
                afterwards.forEach { it() }
                return
            }
            if (!reply.trimEnd().endsWith("?") || !onScreen()) {
                if (spoken.isNotEmpty()) delay(LINGER_MS)
                return
            }
        }
    }

    private suspend fun problem(message: String, aloud: Boolean = true) {
        _state.value = AssistantState.Problem(message)
        if (aloud) voice.say(message)
        delay(PROBLEM_MS)
    }

    /** Asks [question] out loud and on screen. Only a clear yes, said or tapped, counts. */
    private suspend fun confirm(question: String, heard: String): Boolean {
        if (!onScreen()) return false
        val waiting = CompletableDeferred<Boolean>()
        answer = waiting
        _state.value = AssistantState.Confirming(question)
        try {
            return coroutineScope {
                val listening = launch {
                    voice.say(question)
                    repeat(2) { attempt ->
                        when (val h = ears.listen {}) {
                            is Heard.Words -> SpokenWords.yesOrNo(h.text)?.let {
                                waiting.complete(it)
                                return@launch
                            }
                            Heard.Nothing -> Unit
                            // The buttons still work.
                            is Heard.Failed -> return@launch
                        }
                        if (attempt == 0) voice.say("Sorry, yes or no?")
                    }
                }
                val yes = withTimeoutOrNull(CONFIRM_MS) { waiting.await() } ?: false
                listening.cancel()
                yes
            }
        } finally {
            answer = null
            if (_state.value is AssistantState.Confirming) _state.value = AssistantState.Thinking(heard)
        }
    }

    private companion object {
        /** After this long, the next thing said starts a new conversation. */
        const val FORGET_AFTER_MS = 5 * 60_000L
        const val CONFIRM_MS = 40_000L
        const val LINGER_MS = 4_000L
        const val PROBLEM_MS = 10_000L
    }
}
