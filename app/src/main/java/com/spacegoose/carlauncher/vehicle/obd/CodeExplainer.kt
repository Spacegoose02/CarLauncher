package com.spacegoose.carlauncher.vehicle.obd

import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.errors.AnthropicIoException
import com.anthropic.errors.AnthropicServiceException
import com.anthropic.errors.PermissionDeniedException
import com.anthropic.errors.RateLimitException
import com.anthropic.errors.UnauthorizedException
import com.anthropic.models.beta.AnthropicBeta
import com.anthropic.models.beta.messages.BetaOutputConfig
import com.anthropic.models.beta.messages.BetaStopReason
import com.anthropic.models.beta.messages.MessageCreateParams
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** One code's explanation: on its way, done, or why it failed. */
sealed class Explanation {
    data object Loading : Explanation()
    data class Done(val text: String) : Explanation()
    data class Failed(val reason: String) : Explanation()
}

/**
 * Explains a trouble code in plain words with Claude, using the person's own API key (so nothing goes anywhere
 * unless they set one up). Only the code, its generic description, the car's name and whether the check engine
 * light is on are sent. Answers are kept for the session, by code.
 */
class CodeExplainer {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _explanations = MutableStateFlow<Map<String, Explanation>>(emptyMap())
    val explanations: StateFlow<Map<String, Explanation>> = _explanations.asStateFlow()

    fun explain(apiKey: String, code: TroubleCode, carName: String, checkEngineOn: Boolean) {
        if (apiKey.isBlank()) return
        val current = _explanations.value[code.code]
        if (current is Explanation.Loading || current is Explanation.Done) return
        _explanations.update { it + (code.code to Explanation.Loading) }
        scope.launch {
            val result = try {
                Explanation.Done(ask(apiKey.trim(), prompt(code, carName, checkEngineOn)))
            } catch (e: UnauthorizedException) {
                Explanation.Failed("The API key was turned down. Check it in settings.")
            } catch (e: PermissionDeniedException) {
                Explanation.Failed("This API key isn't allowed to use Claude.")
            } catch (e: RateLimitException) {
                Explanation.Failed("Too many requests right now. Try again in a minute.")
            } catch (e: AnthropicServiceException) {
                Explanation.Failed("Claude couldn't answer (error ${e.statusCode()}). Try again later.")
            } catch (e: AnthropicIoException) {
                Explanation.Failed("No connection. Try again when there's signal.")
            } catch (e: RefusedException) {
                Explanation.Failed("Claude didn't answer this one.")
            } catch (e: Exception) {
                Explanation.Failed(e.message ?: "Something went wrong.")
            }
            _explanations.update { it + (code.code to result) }
        }
    }

    /** Lets a failed explanation be asked for again. */
    fun forget(code: String) = _explanations.update { it - code }

    private class RefusedException : Exception()

    private fun ask(apiKey: String, prompt: String): String {
        val client = AnthropicOkHttpClient.builder().apiKey(apiKey).build()
        try {
            val params = MessageCreateParams.builder()
                .model(MODEL)
                .maxTokens(MAX_TOKENS)
                // A short, practical answer: low effort is plenty and keeps it quick and cheap.
                .outputConfig(BetaOutputConfig.builder().effort(BetaOutputConfig.Effort.LOW).build())
                // If the request is declined, let the API retry it on a fallback model by itself.
                .addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01)
                .fallbacksDefault()
                .system(SYSTEM)
                .addUserMessage(prompt)
                .build()
            val message = client.beta().messages().create(params)
            if (message.stopReason().orElse(null) == BetaStopReason.REFUSAL) throw RefusedException()
            val text = message.content().mapNotNull { block -> block.text().orElse(null)?.text() }.joinToString("\n").trim()
            if (text.isEmpty()) throw RefusedException()
            return text
        } finally {
            client.close()
        }
    }

    companion object {
        const val MODEL = "claude-opus-5-5"
        private const val MAX_TOKENS = 2_000L

        private const val SYSTEM =
            "You explain car engine trouble codes (OBD-II DTCs) to a driver reading a car's dashboard screen. " +
                "Write plain words, no jargon, no markdown, under 120 words, in three short parts: what the code " +
                "means for this car, the most common causes from most to least likely, and how urgent it is " +
                "(safe to drive, get it checked soon, or stop driving). Manufacturer-specific codes mean different " +
                "things on each make: if you aren't sure what this one means on this car, say so rather than guess."

        /** What is sent about the code. Pure, so it can be unit tested. */
        fun prompt(code: TroubleCode, carName: String, checkEngineOn: Boolean): String = buildString {
            append("Code: ").append(code.code).append('\n')
            append("Generic description: ").append(code.info.summary).append('\n')
            append("Reported as: ").append(code.kinds.sortedBy { it.ordinal }.joinToString(", ") { it.label.lowercase() }).append('\n')
            append("Check engine light: ").append(if (checkEngineOn) "on" else "off").append('\n')
            append("Car: ").append(carName.trim().ifEmpty { "not given" })
        }
    }
}
