package com.spacegoose.carlauncher

import com.spacegoose.carlauncher.assistant.AssistantCommand
import com.spacegoose.carlauncher.assistant.AssistantException
import com.spacegoose.carlauncher.assistant.AssistantState
import com.spacegoose.carlauncher.assistant.Brain
import com.spacegoose.carlauncher.assistant.CarAssistant
import com.spacegoose.carlauncher.assistant.CommandResult
import com.spacegoose.carlauncher.assistant.Ears
import com.spacegoose.carlauncher.assistant.Hands
import com.spacegoose.carlauncher.assistant.Heard
import com.spacegoose.carlauncher.assistant.Voice
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CarAssistantTest {
    /** What happened, in order. */
    private val log = mutableListOf<String>()
    private val hears = ArrayDeque<Heard>()
    private var onScreen = true
    private var reply: suspend (String, suspend (AssistantCommand) -> CommandResult) -> String = { _, _ -> "Done." }
    private var hands = Hands { _, _ -> CommandResult("ok") }

    private val ears = Ears { hears.removeFirstOrNull() ?: awaitCancellation() }
    private val voice = object : Voice {
        override suspend fun say(text: String) {
            log += "say: $text"
        }
        override fun stop() = Unit
    }
    private val brain = object : Brain {
        override fun prepare() = Unit
        override suspend fun ask(words: String, run: suspend (AssistantCommand) -> CommandResult): String {
            log += "ask: $words"
            return reply(words, run)
        }
        override fun forget() = Unit
    }

    private fun words(vararg said: String) = said.forEach { hears += Heard.Words(it) }

    /** Presses the mic and hands over the assistant; whatever is still going afterwards is cancelled. */
    private fun talking(block: suspend (CarAssistant) -> Unit) = runBlocking {
        val assistant = CarAssistant(this, ears, voice, brain, { c, confirm -> hands.run(c, confirm) }, { onScreen })
        assistant.talk()
        withTimeout(5_000) { block(assistant) }
        coroutineContext.cancelChildren()
    }

    private suspend fun waitFor(line: String) {
        withTimeout(5_000) { while (line !in log) yield() }
    }

    @Test
    fun speaksTheReply() {
        words("play something")
        talking { a ->
            assertEquals(AssistantState.Replying("play something", "Done."), a.state.first { it is AssistantState.Replying })
            waitFor("say: Done.")
        }
        assertEquals(listOf("ask: play something", "say: Done."), log)
    }

    @Test
    fun listensAgainAfterAQuestion() {
        reply = { words, _ -> if (words == "call Alex") "Alex Smith or Alex Jones?" else "OK." }
        words("call Alex", "Smith")
        talking { waitFor("say: OK.") }
        assertEquals(listOf("ask: call Alex", "say: Alex Smith or Alex Jones?", "ask: Smith", "say: OK."), log)
    }

    private fun confirming(vararg answers: String, tap: Boolean? = null): Boolean? {
        var confirmed: Boolean? = null
        hands = Hands { _, confirm -> CommandResult("x").also { confirmed = confirm("Call Mom?") } }
        reply = { _, run -> run(AssistantCommand.Call("Mom")); "Right." }
        words("call Mom", *answers)
        talking { a ->
            if (tap != null) {
                a.state.first { it is AssistantState.Confirming }
                a.answer(tap)
            }
            waitFor("say: Right.")
        }
        return confirmed
    }

    @Test
    fun aSpokenYesConfirms() = assertEquals(true, confirming("yes"))

    @Test
    fun aSpokenNoDoesNot() = assertEquals(false, confirming("no"))

    @Test
    fun anUnclearAnswerIsAskedAgain() {
        assertEquals(true, confirming("the red one", "yeah"))
        assertTrue("say: Sorry, yes or no?" in log)
    }

    @Test
    fun theButtonsAnswerToo() {
        assertEquals(true, confirming(tap = true))
        log.clear()
        assertEquals(false, confirming(tap = false))
    }

    @Test
    fun nothingIsConfirmedBehindAnotherApp() {
        onScreen = false
        assertEquals(false, confirming("yes"))
    }

    @Test
    fun theCallStartsAfterTheReplyIsSpoken() {
        hands = Hands { _, _ -> CommandResult("calling", afterwards = { log += "dial" }) }
        reply = { _, run -> run(AssistantCommand.Call("Mom")); "Calling Mom." }
        words("call Mom")
        talking { a ->
            waitFor("dial")
            a.state.first { it == null }
        }
        assertEquals(listOf("ask: call Mom", "say: Calling Mom.", "dial"), log)
    }

    @Test
    fun messagesAreHeardButNotShown() {
        hands = Hands { _, _ -> CommandResult("reading 1", aloud = "Alex says: the code is 1234.") }
        reply = { _, run -> run(AssistantCommand.ReadMessages); "" }
        words("read my messages")
        talking { a ->
            val shown = a.state.first { it is AssistantState.Replying } as AssistantState.Replying
            assertFalse("1234" in shown.reply)
        }
        assertTrue("say: Alex says: the code is 1234." in log)
    }

    @Test
    fun saysWhyThereIsNoAnswer() {
        reply = { _, _ -> throw AssistantException("No signal.") }
        words("hello")
        talking { a -> assertEquals(AssistantState.Problem("No signal."), a.state.first { it is AssistantState.Problem }) }
        assertTrue("say: No signal." in log)
    }

    @Test
    fun closingStopsEverything() {
        reply = { _, _ -> awaitCancellation() }
        words("hello")
        talking { a ->
            waitFor("ask: hello")
            a.close()
            assertNull(a.state.value)
        }
        assertEquals(listOf("ask: hello"), log)
    }
}
