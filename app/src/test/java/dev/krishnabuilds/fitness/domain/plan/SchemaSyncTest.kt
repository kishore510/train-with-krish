package dev.krishnabuilds.fitness.domain.plan

import com.google.common.truth.Truth.assertThat
import dev.krishnabuilds.fitness.domain.checkin.CheckInAdvice
import dev.krishnabuilds.fitness.domain.checkin.Suggestion
import dev.krishnabuilds.fitness.domain.checkin.SuggestionArea
import dev.krishnabuilds.fitness.domain.nutritionist.Dish
import dev.krishnabuilds.fitness.domain.nutritionist.DishesAnswer
import dev.krishnabuilds.fitness.domain.nutritionist.ImportAnswer
import dev.krishnabuilds.fitness.domain.nutritionist.ImportGoals
import dev.krishnabuilds.fitness.domain.nutritionist.ImportItem
import dev.krishnabuilds.fitness.domain.nutritionist.ImportSection
import dev.krishnabuilds.fitness.domain.nutritionist.NutriItem
import dev.krishnabuilds.fitness.domain.nutritionist.NutriSection
import dev.krishnabuilds.fitness.domain.nutritionist.NutriSectionsAnswer
import dev.krishnabuilds.fitness.domain.nutritionist.PlanSection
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

    private fun fields(d: kotlinx.serialization.descriptors.SerialDescriptor) = (0 until d.elementsCount).map { d.getElementName(it) }.toSet()
    private fun required(d: kotlinx.serialization.descriptors.SerialDescriptor) = (0 until d.elementsCount).filterNot { d.isElementOptional(it) }.map { d.getElementName(it) }.toSet()

    private fun assertMatches(o: JsonObject, d: kotlinx.serialization.descriptors.SerialDescriptor) {
        assertThat(o.propertyNames()).isEqualTo(fields(d))
        assertThat(o.required()).isEqualTo(required(d))
    }

    @Test fun `nutritionist schemas match the Kotlin models`() {
        val sections = schema("nutritionist_sections.v1.json")
        assertMatches(sections, NutriSectionsAnswer.serializer().descriptor)
        assertMatches(sections.obj("\$defs", "section"), NutriSection.serializer().descriptor)
        assertMatches(sections.obj("\$defs", "item"), NutriItem.serializer().descriptor)

        val dishes = schema("nutritionist_dishes.v1.json")
        assertMatches(dishes, DishesAnswer.serializer().descriptor)
        assertMatches(dishes.obj("\$defs", "dish"), Dish.serializer().descriptor)

        val imp = schema("nutritionist_import.v1.json")
        assertMatches(imp, ImportAnswer.serializer().descriptor)
        assertMatches(imp.obj("\$defs", "section"), ImportSection.serializer().descriptor)
        assertMatches(imp.obj("\$defs", "item"), ImportItem.serializer().descriptor)
        assertMatches(imp.obj("\$defs", "goals"), ImportGoals.serializer().descriptor)
    }

    @Test fun `nutritionist schema enums match Kotlin enums`() {
        val sectionNames = PlanSection.entries.map { it.name }.toSet()
        for (name in listOf("nutritionist_sections.v1.json", "nutritionist_import.v1.json")) {
            val s = schema(name).obj("\$defs")
            assertThat(s.obj("section", "properties", "section").enumValues()).isEqualTo(sectionNames)
            assertThat(s.obj("item", "properties", "aisle").enumValues()).isEqualTo(Aisle.entries.map { it.name }.toSet())
            assertThat(s.obj("item", "properties", "unit").enumValues()).isEqualTo(setOf("g", "ml", "piece", "tbsp", "tsp", "cup"))
        }
        assertThat(schema("nutritionist_dishes.v1.json").obj("\$defs", "dish", "properties", "section").enumValues()).isEqualTo(sectionNames)
    }

    @Test fun `check-in schema matches the Kotlin model`() {
        val s = schema("checkin.v1.json")
        assertMatches(s, CheckInAdvice.serializer().descriptor)
        assertMatches(s.obj("\$defs", "suggestion"), Suggestion.serializer().descriptor)
        assertThat(s.obj("\$defs", "suggestion", "properties", "area").enumValues()).isEqualTo(SuggestionArea.entries.map { it.name }.toSet())
    }
}
