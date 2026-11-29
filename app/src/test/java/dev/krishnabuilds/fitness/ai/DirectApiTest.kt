package dev.krishnabuilds.fitness.ai

import com.google.common.truth.Truth.assertThat
import dev.krishnabuilds.fitness.domain.exercise.ExerciseLibrary
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test
import java.io.File

/** Own-key mode must send what the Worker would, or the two modes drift apart. */
class DirectApiTest {

    private fun file(path: String): File = listOf(path, "app/$path", "../$path").map(::File).first { it.exists() }

    private val library by lazy { ExerciseLibrary.parse(file("src/main/assets/exercises.json").readText()) }

    private val schemas = ApiSchemas(
        read = { name -> file("src/main/assets/$name").readText() },
        exerciseIds = { library.all.map { it.id } },
    )

    @Test fun `output caps match the Worker's routes`() {
        val worker = file("../worker/src/index.ts").readText()
        Endpoint.entries.forEach { e ->
            val line = Regex("\"${Regex.escape(e.path)}\": \\{[^}]*maxTokens: ([0-9_]+)").find(worker)
            assertThat(line).isNotNull()
            assertThat(line!!.groupValues[1].replace("_", "").toInt()).isEqualTo(DirectApi.maxTokens(e))
        }
    }

    @Test fun `the Worker's default model is the default here, and its models are ours`() {
        val worker = file("../worker/src/index.ts").readText()
        assertThat(worker).contains("DEFAULT_MODEL = \"${AiModel.DEFAULT.id}\"")
        AiModel.entries.forEach { assertThat(worker).contains("\"${it.id}\"") }
        assertThat(file("../worker/wrangler.toml").readText()).contains("AI_MODEL = \"${AiModel.DEFAULT.id}\"")
        assertThat(AiModel.DEFAULT).isEqualTo(AiModel.HAIKU)
        assertThat(AiModel.fromId(null)).isEqualTo(AiModel.HAIKU)
        assertThat(AiModel.fromId("something-else")).isEqualTo(AiModel.HAIKU)
    }

    @Test fun `only models with a server-side fallback ask for one`() {
        val request = PlanRequest("s", listOf(ChatMessage.user("u")))
        val schema = schemas.forEndpoint(Endpoint.CHECK_IN)
        assertThat(DirectApi.body(Endpoint.CHECK_IN, request, AiModel.HAIKU, schema).keys).doesNotContain("fallbacks")
        assertThat(DirectApi.body(Endpoint.CHECK_IN, request, AiModel.OPUS, schema)["fallbacks"]!!.jsonPrimitive.content).isEqualTo("default")
    }

    @Test fun `every endpoint has a schema without annotation keys`() {
        Endpoint.entries.forEach { e ->
            val s = schemas.forEndpoint(e)
            assertThat(s.keys).containsNoneOf("\$schema", "\$id", "title")
            assertThat(s["type"]?.jsonPrimitive?.content).isEqualTo("object")
        }
    }

    @Test fun `workout schemas only allow library exercise ids`() {
        val ids = library.all.map { it.id }
        assertThat(ApiSchemas.exerciseIdEnum(schemas.forEndpoint(Endpoint.WORKOUT_PLAN))).containsExactlyElementsIn(ids)
        assertThat(ApiSchemas.exerciseIdEnum(schemas.forEndpoint(Endpoint.WORKOUT_ITEM))).containsExactlyElementsIn(ids)
    }

    @Test fun `the body asks for a streamed, schema-shaped answer with fallbacks`() {
        val request = PlanRequest("system text", listOf(ChatMessage.user("hello")))
        val body = DirectApi.body(Endpoint.CHECK_IN, request, AiModel.SONNET, schemas.forEndpoint(Endpoint.CHECK_IN))
        assertThat(body["model"]!!.jsonPrimitive.content).isEqualTo("claude-sonnet-5-5")
        assertThat(body["max_tokens"]!!.jsonPrimitive.int).isEqualTo(8_000)
        assertThat(body["stream"]!!.jsonPrimitive.boolean).isTrue()
        assertThat(body["system"]!!.jsonPrimitive.content).isEqualTo("system text")
        assertThat(body["messages"]!!.jsonArray.single().jsonObject["content"]!!.jsonPrimitive.content).isEqualTo("hello")
        assertThat(body["fallbacks"]!!.jsonPrimitive.content).isEqualTo("default")
        val format = body["output_config"]!!.jsonObject["format"]!!.jsonObject
        assertThat(format["type"]!!.jsonPrimitive.content).isEqualTo("json_schema")
        // No sampling fields: API version 2026-10-21 rejects them.
        assertThat(body.keys).containsNoneOf("temperature", "top_p", "top_k")
    }
}
