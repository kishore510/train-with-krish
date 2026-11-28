package dev.krishnabuilds.fitness.ai

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test

class SseParserTest {
    private fun feedAll(p: SseParser, vararg events: String) = events.forEach { e -> e.lines().forEach(p::feed) }

    private val thinking = """
        event: content_block_start
        data: {"type":"content_block_start","index":0,"content_block":{"type":"thinking","thinking":""}}

        event: content_block_delta
        data: {"type":"content_block_delta","index":0,"delta":{"type":"thinking_delta","thinking":"secret"}}
    """.trimIndent()

    private fun text(index: Int, vararg chunks: String) = buildString {
        appendLine("""data: {"type":"content_block_start","index":$index,"content_block":{"type":"text","text":""}}""")
        chunks.forEach { appendLine("""data: {"type":"content_block_delta","index":$index,"delta":{"type":"text_delta","text":${kotlinx.serialization.json.JsonPrimitive(it)}}}""") }
    }

    private fun stop(reason: String) = """data: {"type":"message_delta","delta":{"stop_reason":"$reason"},"usage":{"output_tokens":10}}"""

    @Test fun `keeps only text blocks and reports chunks as they arrive`() {
        val seen = mutableListOf<String>()
        val p = SseParser { seen += it }
        feedAll(p, "event: ping\ndata: {\"type\":\"ping\"}", thinking, text(1, "{\"a\":", " \"x\\\"y\"}"), stop("end_turn"))
        assertThat(p.finish()).isEqualTo("{\"a\": \"x\\\"y\"}")
        assertThat(seen).containsExactly("{\"a\":", " \"x\\\"y\"}").inOrder()
    }

    @Test fun `max tokens and refusal are errors`() {
        val cut = SseParser().also { feedAll(it, text(0, "{"), stop("max_tokens")) }
        assertThrows(AiException.Truncated::class.java) { cut.finish() }
        val refused = SseParser().also { feedAll(it, stop("refusal")) }
        assertThrows(AiException.Refused::class.java) { refused.finish() }
    }

    @Test fun `a stream that ends early is a network error`() {
        val p = SseParser().also { feedAll(it, text(0, "{\"days\":")) }
        assertThrows(AiException.Network::class.java) { p.finish() }
    }

    @Test fun `an error event stops with a friendly message`() {
        val e = assertThrows(AiException.Server::class.java) {
            SseParser().feed("""data: {"type":"error","error":{"type":"overloaded_error","message":"Overloaded"}}""")
        }
        assertThat(e.message).contains("busy")
    }
}
