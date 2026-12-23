package com.spacegoose.carlauncher

import com.spacegoose.carlauncher.assistant.AssistantCommand
import com.spacegoose.carlauncher.assistant.AssistantException
import com.spacegoose.carlauncher.assistant.AssistantTools
import com.spacegoose.carlauncher.assistant.ClaudeConversation
import com.spacegoose.carlauncher.assistant.CommandResult
import com.spacegoose.carlauncher.assistant.MusicAction
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/** The conversation against a stand-in for the Claude API: what is sent, and what is done with the answers. */
class ClaudeConversationTest {
    private val requests = CopyOnWriteArrayList<JsonObject>()
    private val answers = ArrayDeque<Pair<Int, String>>()
    private val server = ServerSocket(0, 5, InetAddress.getLoopbackAddress())
    private val conversation = ClaudeConversation("http://127.0.0.1:${server.localPort}")

    init {
        thread(isDaemon = true) {
            while (!server.isClosed) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                socket.use {
                    val input = it.getInputStream().buffered()
                    var length = 0
                    while (true) {
                        val line = input.line()
                        if (line.isEmpty()) break
                        if (line.startsWith("content-length:", ignoreCase = true)) length = line.substringAfter(':').trim().toInt()
                    }
                    val body = ByteArray(length)
                    var read = 0
                    while (read < length) read += input.read(body, read, length - read)
                    requests += Json.parseToJsonElement(String(body)).jsonObject
                    val (code, text) = answers.removeFirst()
                    val bytes = text.toByteArray()
                    it.getOutputStream().apply {
                        write("HTTP/1.1 $code X\r\ncontent-type: application/json\r\ncontent-length: ${bytes.size}\r\nconnection: close\r\n\r\n".toByteArray())
                        write(bytes)
                        flush()
                    }
                }
            }
        }
    }

    private fun InputStream.line(): String = buildString {
        while (true) {
            val c = read()
            if (c < 0 || c == '\n'.code) break
            if (c != '\r'.code) append(c.toChar())
        }
    }

    @After
    fun tearDown() = server.close()

    private fun answer(stop: String, vararg content: String) {
        answers += 200 to """{"id":"msg_1","type":"message","role":"assistant","model":"claude-opus-5-6","content":[${content.joinToString(",")}],""" +
            """"stop_reason":"$stop","stop_sequence":null,"usage":{"input_tokens":1,"output_tokens":1}}"""
    }

    private fun text(t: String) = """{"type":"text","text":"$t"}"""
    private fun use(id: String, tool: String, input: String) = """{"type":"tool_use","id":"$id","name":"$tool","input":$input}"""
    private val thinking = """{"type":"thinking","thinking":"","signature":"sig"}"""

    private fun ask(words: String, run: suspend (AssistantCommand) -> CommandResult = { CommandResult("ok") }) =
        runBlocking { conversation.ask("key", words, "Moving: no", run) }

    private fun messages(request: Int): JsonArray = requests[request].getValue("messages").jsonArray

    @Test
    fun takesMeHomeAndPlaysSomething() {
        answer("tool_use", thinking, use("t1", "navigate", """{"destination":"home"}"""), use("t2", "control_music", """{"action":"play"}"""))
        answer("end_turn", text("Heading home with some music."))
        val ran = mutableListOf<AssistantCommand>()
        val reply = ask("take me home and play something") {
            ran += it
            CommandResult("did ${ran.size}")
        }

        assertEquals("Heading home with some music.", reply)
        // The music starts before directions can put another app in front.
        assertEquals(listOf(AssistantCommand.Music(MusicAction.PLAY), AssistantCommand.Navigate("home", null)), ran)

        val first = requests[0]
        assertEquals(ClaudeConversation.MODEL, first.getValue("model").jsonPrimitive.content)
        assertEquals("low", first.getValue("output_config").jsonObject.getValue("effort").jsonPrimitive.content)
        assertEquals(AssistantTools.ALL.map { it.name }, first.getValue("tools").jsonArray.map { it.jsonObject.getValue("name").jsonPrimitive.content })
        assertTrue("Moving: no" in messages(0)[0].toString())

        // Claude's turn goes back whole, thinking included, then both results in one message, in the order asked.
        val second = messages(1)
        assertEquals(3, second.size)
        assertEquals(listOf("thinking", "tool_use", "tool_use"), second[1].jsonObject.getValue("content").jsonArray.map { it.jsonObject.getValue("type").jsonPrimitive.content })
        val results = second[2].jsonObject.getValue("content").jsonArray.map { it.jsonObject }
        assertEquals(listOf("t1", "t2"), results.map { it.getValue("tool_use_id").jsonPrimitive.content })
        assertTrue("did 2" in results[0].toString())
    }

    @Test
    fun remembersWhatWasSaidButNotFailedTurns() {
        answer("end_turn", text("One."))
        answer("refusal")
        answer("end_turn", text("Three."))
        ask("first")
        assertThrows(AssistantException::class.java) { ask("second") }
        assertEquals("Three.", ask("third"))
        val last = messages(2)
        assertEquals(3, last.size)
        assertEquals(messages(1)[0], last[0])
        assertTrue("third" in last[2].toString())
    }

    @Test
    fun tellsClaudeAboutBadCallsAndFailures() {
        answer("tool_use", use("t1", "set_volume", """{"percent":"loud"}"""), use("t2", "open_app", """{"name":"Spotify"}"""))
        answer("end_turn", text("Sorry."))
        ask("louder") { throw IllegalStateException("boom") }
        val results = messages(1)[2].jsonObject.getValue("content").jsonArray.map { it.jsonObject }
        assertTrue(results.all { it.getValue("is_error").jsonPrimitive.content == "true" })
        assertTrue("boom" in results[1].toString())
    }

    @Test
    fun saysWhenTheKeyIsWrong() {
        answers += 401 to """{"type":"error","error":{"type":"authentication_error","message":"invalid x-api-key"}}"""
        val e = assertThrows(AssistantException::class.java) { ask("hello") }
        assertTrue(e.message!!.contains("API key"))
    }
}
