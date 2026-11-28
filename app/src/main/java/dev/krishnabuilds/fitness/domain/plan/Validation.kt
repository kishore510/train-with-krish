package dev.krishnabuilds.fitness.domain.plan

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.SerialKind
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.encoding.CompositeDecoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

/** One reason a generated plan was rejected. [path] points into the JSON
 *  (e.g. `days[2].meals[1].ingredients[0]`) so a retry prompt can be specific. */
data class Violation(val path: String, val message: String) {
    override fun toString(): String = if (path.isEmpty()) message else "$path: $message"
}

sealed interface Validated<out T> {
    data class Valid<T>(val value: T) : Validated<T>
    data class Invalid(val violations: List<Violation>) : Validated<Nothing> {
        init { require(violations.isNotEmpty()) }

        /** Text appended to a retry prompt: every violation, one per line. */
        fun retryFeedback(): String = buildString {
            appendLine("Your previous answer was rejected. Fix every problem below and return the full JSON again:")
            violations.take(MAX_FEEDBACK_LINES).forEach { appendLine("- $it") }
            if (violations.size > MAX_FEEDBACK_LINES) appendLine("- …and ${violations.size - MAX_FEEDBACK_LINES} more of the same kind")
        }
    }

    companion object {
        const val MAX_FEEDBACK_LINES = 30
    }
}

/** Strict JSON parsing: unknown keys, wrong types, missing required fields and
 *  unknown enum values are all errors, never silently ignored or defaulted. */
object PlanJson {
    val strict: Json = Json {
        ignoreUnknownKeys = false
        isLenient = false
        coerceInputValues = false
        explicitNulls = false
        allowTrailingComma = false
    }

    fun <T> parse(serializer: KSerializer<T>, text: String): Validated<T> {
        val json = extractJsonObject(text)
            ?: return Validated.Invalid(listOf(Violation("", "Response was not a JSON object")))
        return try {
            val element = strict.parseToJsonElement(json)
            val typeErrors = mutableListOf<Violation>()
            typeCheck(element, serializer.descriptor, "", typeErrors)
            if (typeErrors.isNotEmpty()) return Validated.Invalid(typeErrors)
            Validated.Valid(strict.decodeFromJsonElement(serializer, element))
        } catch (e: SerializationException) {
            Validated.Invalid(listOf(Violation("", "JSON does not match the schema: ${e.message?.lineSequence()?.firstOrNull()}")))
        } catch (e: IllegalArgumentException) {
            Validated.Invalid(listOf(Violation("", "JSON does not match the schema: ${e.message?.lineSequence()?.firstOrNull()}")))
        }
    }

    /**
     * kotlinx.serialization happily reads "450" as the number 450 and 1 as "1". A
     * schema-shaped answer must use real JSON types, so check them before decoding.
     */
    private fun typeCheck(e: JsonElement, d: SerialDescriptor, path: String, out: MutableList<Violation>) {
        if (e is JsonNull) return // nullability itself is enforced by the decoder
        val where = path.ifEmpty { "root" }
        when (d.kind) {
            PrimitiveKind.STRING, SerialKind.ENUM ->
                if (e !is JsonPrimitive || !e.isString) out += Violation(path, "$where must be a string")
            PrimitiveKind.BOOLEAN ->
                if (e !is JsonPrimitive || e.isString || e.booleanOrNull == null) out += Violation(path, "$where must be true or false")
            is PrimitiveKind ->
                if (e !is JsonPrimitive || e.isString || e.doubleOrNull == null) out += Violation(path, "$where must be a number")
            StructureKind.LIST ->
                if (e !is JsonArray) out += Violation(path, "$where must be an array")
                else e.forEachIndexed { i, item -> typeCheck(item, d.getElementDescriptor(0), "$path[$i]", out) }
            StructureKind.CLASS, StructureKind.OBJECT ->
                if (e !is JsonObject) out += Violation(path, "$where must be an object")
                else e.forEach { (key, value) ->
                    val i = d.getElementIndex(key)
                    if (i != CompositeDecoder.UNKNOWN_NAME) {
                        typeCheck(value, d.getElementDescriptor(i), if (path.isEmpty()) key else "$path.$key", out)
                    }
                }
            else -> Unit
        }
    }

    /** Tolerates a model wrapping its JSON in a ```json fence or a sentence. */
    internal fun extractJsonObject(text: String): String? {
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        return if (start >= 0 && end > start) text.substring(start, end + 1) else null
    }
}

/** Small helper so validators read as a list of rules. */
internal class ViolationCollector {
    val violations = mutableListOf<Violation>()

    fun check(condition: Boolean, path: String, message: () -> String) {
        if (!condition) violations += Violation(path, message())
    }

    fun <T> result(value: T): Validated<T> =
        if (violations.isEmpty()) Validated.Valid(value) else Validated.Invalid(violations.toList())
}
