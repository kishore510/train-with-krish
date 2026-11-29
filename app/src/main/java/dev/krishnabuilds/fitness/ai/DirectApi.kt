package dev.krishnabuilds.fitness.ai

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * Models a person with their own key can choose. The first is the default: plans are
 * checked in code and retried, so a cheaper model costs a retry now and then, not a bad
 * plan. [weekCost] is a rough price for a week of meals (about 20k output tokens).
 */
enum class AiModel(val id: String, val label: String, val blurb: String, val weekCost: String, val serverFallback: Boolean) {
    HAIKU("claude-haiku-5-5", "Claude Haiku 5.5", "Fast and very cheap. Recommended.", "about 1¢ a week's plan", serverFallback = false),
    SONNET("claude-sonnet-5-5", "Claude Sonnet 5.5", "More varied dishes and sessions.", "about 20¢ a week's plan", serverFallback = true),
    OPUS("claude-opus-5-5", "Claude Opus 5.5", "The most thorough plans.", "about 40¢ a week's plan", serverFallback = true),
    ;

    companion object {
        val DEFAULT = HAIKU
        fun fromId(id: String?): AiModel = entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}

/**
 * What the Worker adds to each request (worker/src/index.ts), done on the phone for
 * "own key" mode: the output cap and the JSON Schema per endpoint. Keep the two in
 * step; [DirectApiTest] checks the caps match the Worker's.
 */
object DirectApi {
    const val BASE_URL = "https://api.anthropic.com"
    const val VERSION = "2026-10-21"
    /** Server-side fallback when a safety classifier declines (same as the Worker). */
    const val FALLBACK_BETA = "server-side-fallback-2026-07-01"
    const val EFFORT = "medium"

    fun maxTokens(endpoint: Endpoint): Int = when (endpoint) {
        Endpoint.MEAL_PLAN -> 64_000
        Endpoint.MEAL_ITEM -> 16_000
        Endpoint.NUTRITIONIST_SECTIONS -> 16_000
        Endpoint.NUTRITIONIST_DISHES -> 32_000
        Endpoint.NUTRITIONIST_IMPORT -> 32_000
        Endpoint.WORKOUT_PLAN -> 32_000
        Endpoint.WORKOUT_ITEM -> 16_000
        Endpoint.CHECK_IN -> 8_000
    }

    /** The Messages API body: the same as the Worker sends upstream. */
    fun body(endpoint: Endpoint, request: PlanRequest, model: AiModel, schema: JsonObject): JsonObject = buildJsonObject {
        put("model", model.id)
        put("max_tokens", maxTokens(endpoint))
        put("system", request.system)
        put("messages", JsonArray(request.messages.map { m -> buildJsonObject { put("role", m.role); put("content", m.content) } }))
        put("stream", true)
        put("output_config", buildJsonObject {
            put("effort", EFFORT)
            put("format", buildJsonObject { put("type", "json_schema"); put("schema", schema) })
        })
        // Opus and Sonnet can hand a declined request to another model; Haiku can't.
        if (model.serverFallback) put("fallbacks", "default")
    }
}

/**
 * The JSON Schemas per endpoint, built from the bundled schema files exactly as
 * worker/src/schemas.ts builds them. [read] returns an asset's text by its path
 * under assets/ (e.g. "schemas/meal_plan.v1.json").
 */
class ApiSchemas(private val read: (String) -> String, private val exerciseIds: () -> List<String>) {

    private val json = Json { ignoreUnknownKeys = true }
    private val cache = mutableMapOf<Endpoint, JsonObject>()

    @Synchronized
    fun forEndpoint(endpoint: Endpoint): JsonObject = cache.getOrPut(endpoint) { build(endpoint) }

    private fun file(name: String): JsonObject = json.parseToJsonElement(read("schemas/$name")).jsonObject

    private fun build(endpoint: Endpoint): JsonObject = when (endpoint) {
        Endpoint.MEAL_PLAN -> forModel(file("meal_plan.v1.json"))
        Endpoint.MEAL_ITEM -> file("meal_plan.v1.json").getValue("\$defs").jsonObject.getValue("meal").jsonObject
        Endpoint.NUTRITIONIST_SECTIONS -> forModel(file("nutritionist_sections.v1.json"))
        Endpoint.NUTRITIONIST_DISHES -> forModel(file("nutritionist_dishes.v1.json"))
        Endpoint.NUTRITIONIST_IMPORT -> forModel(file("nutritionist_import.v1.json"))
        Endpoint.WORKOUT_PLAN -> {
            val plan = file("workout_plan.v1.json")
            JsonObject(forModel(plan) + ("\$defs" to workoutDefs(plan)))
        }
        Endpoint.WORKOUT_ITEM -> {
            val defs = workoutDefs(file("workout_plan.v1.json"))
            JsonObject(defs.getValue("session").jsonObject + ("\$defs" to JsonObject(mapOf("item" to defs.getValue("item")))))
        }
        Endpoint.CHECK_IN -> forModel(file("checkin.v1.json"))
    }

    /** The workout definitions, with exerciseId limited to the library's ids so the
     *  model can't invent a move. */
    private fun workoutDefs(plan: JsonObject): JsonObject {
        val defs = plan.getValue("\$defs").jsonObject
        val item = defs.getValue("item").jsonObject
        val props = item.getValue("properties").jsonObject
        val idSchema = buildJsonObject {
            put("type", "string")
            put("enum", JsonArray(exerciseIds().map(::JsonPrimitive)))
        }
        val newItem = JsonObject(item + ("properties" to JsonObject(props + ("exerciseId" to idSchema))))
        return JsonObject(defs + ("item" to newItem))
    }

    companion object {
        /** Drops annotation keys structured outputs doesn't need (as forModel in the Worker). */
        fun forModel(schema: JsonObject): JsonObject = JsonObject(schema.filterKeys { it != "\$schema" && it != "\$id" && it != "title" })

        /** The enum on a workout schema's exerciseId, for tests. */
        fun exerciseIdEnum(schema: JsonObject): List<String> {
            val defs: JsonElement = schema.getValue("\$defs")
            return defs.jsonObject.getValue("item").jsonObject.getValue("properties").jsonObject
                .getValue("exerciseId").jsonObject.getValue("enum").jsonArray.map { it.jsonPrimitive.content }
        }
    }
}
