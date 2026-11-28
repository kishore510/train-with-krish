package dev.krishnabuilds.fitness.ai

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Reads the Messages API event stream the proxy passes through, one line at a time.
 * Only text from `text` blocks is kept: thinking blocks and any fallback markers are
 * skipped, so the result is just the JSON answer.
 */
class SseParser(private val onText: (String) -> Unit = {}) {
    private val json = Json { ignoreUnknownKeys = true }
    private val text = StringBuilder()
    private val textBlocks = mutableSetOf<Int>()

    var stopReason: String? = null
        private set

    val result: String get() = text.toString()

    fun feed(line: String) {
        if (!line.startsWith("data:")) return
        val payload = line.removePrefix("data:").trim()
        if (payload.isEmpty() || payload == "[DONE]") return
        val event = runCatching { json.parseToJsonElement(payload).jsonObject }.getOrNull() ?: return
        when (event.str("type")) {
            "content_block_start" -> {
                val index = event["index"]?.jsonPrimitive?.intOrNull ?: return
                val block = event["content_block"] as? JsonObject ?: return
                if (block.str("type") == "text") {
                    textBlocks += index
                    block.str("text")?.takeIf { it.isNotEmpty() }?.let(::append)
                }
            }
            "content_block_delta" -> {
                val index = event["index"]?.jsonPrimitive?.intOrNull ?: return
                val delta = event["delta"] as? JsonObject ?: return
                if (index in textBlocks && delta.str("type") == "text_delta") delta.str("text")?.let(::append)
            }
            "message_delta" -> (event["delta"] as? JsonObject)?.str("stop_reason")?.let { stopReason = it }
            "error" -> {
                val message = (event["error"] as? JsonObject)?.str("message") ?: "unknown error"
                val type = (event["error"] as? JsonObject)?.str("type")
                throw AiException.Server(if (type == "overloaded_error") "Claude is busy right now. Try again in a minute." else "Claude stopped with an error: $message")
            }
        }
    }

    /** Throws if the answer is unusable; otherwise returns the text. */
    fun finish(): String {
        when (stopReason) {
            "max_tokens" -> throw AiException.Truncated()
            "refusal" -> throw AiException.Refused()
            null -> throw AiException.Network() // the stream ended before the message did
        }
        return result
    }

    private fun append(chunk: String) {
        text.append(chunk)
        onText(chunk)
    }

    private fun JsonObject.str(key: String): String? = (this[key] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull
}
