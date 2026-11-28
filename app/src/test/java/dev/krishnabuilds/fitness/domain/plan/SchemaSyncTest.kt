package dev.krishnabuilds.fitness.domain.plan

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test
import java.io.File

/** The JSON Schema files (sent to the model) and the Kotlin classes (used to parse and
 *  validate) must agree, or valid answers get rejected or invalid ones slip through. */
class SchemaSyncTest {

    private fun schema(name: String): JsonObject {
        val file = listOf("src/main/assets/schemas/$name", "app/src/main/assets/schemas/$name").map(::File).first { it.exists() }
        return Json.parseToJsonElement(file.readText()).jsonObject
    }

    private fun JsonObject.obj(vararg path: String): JsonObject = path.fold(this) { o, k -> o.getValue(k).jsonObject }
    private fun JsonObject.enumValues(): Set<String> = getValue("enum").jsonArray.map { it.jsonPrimitive.content }.toSet()
    private fun JsonObject.required(): Set<String> = (get("required") as? JsonArray)?.map { it.jsonPrimitive.content }?.toSet().orEmpty()
    private fun JsonObject.propertyNames(): Set<String> = obj("properties").keys

    @Test fun `meal schema enums match Kotlin enums`() {
        val meal = schema("meal_plan.v1.json").obj("\$defs", "meal")
        assertThat(meal.obj("properties", "slot").enumValues()).isEqualTo(MealSlot.entries.map { it.name }.toSet())
        val ingredient = meal.obj("properties", "ingredients", "items")
        assertThat(ingredient.obj("properties", "aisle").enumValues()).isEqualTo(Aisle.entries.map { it.name }.toSet())
        assertThat(ingredient.obj("properties", "unit").enumValues()).isEqualTo(setOf("g", "ml", "piece", "tbsp", "tsp", "cup"))
    }

    @Test fun `meal schema fields match the Kotlin model`() {
        val meal = schema("meal_plan.v1.json").obj("\$defs", "meal")
        val kotlinFields = Meal.serializer().descriptor.let { d -> (0 until d.elementsCount).map { d.getElementName(it) }.toSet() }
        assertThat(meal.propertyNames()).isEqualTo(kotlinFields)
        val kotlinRequired = Meal.serializer().descriptor.let { d -> (0 until d.elementsCount).filterNot { d.isElementOptional(it) }.map { d.getElementName(it) }.toSet() }
        assertThat(meal.required()).isEqualTo(kotlinRequired)
    }

    @Test fun `workout item fields match the Kotlin model`() {
        val item = schema("workout_plan.v1.json").obj("\$defs", "item")
        val d = ExerciseItem.serializer().descriptor
        assertThat(item.propertyNames()).isEqualTo((0 until d.elementsCount).map { d.getElementName(it) }.toSet())
        assertThat(item.required()).isEqualTo((0 until d.elementsCount).filterNot { d.isElementOptional(it) }.map { d.getElementName(it) }.toSet())
    }
}
