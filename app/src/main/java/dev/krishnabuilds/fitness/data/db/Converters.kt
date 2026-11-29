package dev.krishnabuilds.fitness.data.db

import androidx.room.TypeConverter
import dev.krishnabuilds.fitness.domain.cycle.Symptom
import dev.krishnabuilds.fitness.domain.diet.DietRules
import dev.krishnabuilds.fitness.domain.plan.ExerciseItem
import dev.krishnabuilds.fitness.domain.plan.Ingredient
import dev.krishnabuilds.fitness.domain.profile.BodyArea
import dev.krishnabuilds.fitness.domain.profile.Equipment
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate

/** Dates are stored as epoch days so they sort and index well; instants as epoch
 *  millis; small structured values as JSON. Unknown keys are ignored when reading
 *  JSON so an older build can still open data written by a newer one. */
class Converters {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @TypeConverter fun instantToLong(v: Instant): Long = v.toEpochMilli()
    @TypeConverter fun longToInstant(v: Long): Instant = Instant.ofEpochMilli(v)

    @TypeConverter fun dateToLong(v: LocalDate): Long = v.toEpochDay()
    @TypeConverter fun longToDate(v: Long): LocalDate = LocalDate.ofEpochDay(v)

    @TypeConverter fun equipmentToJson(v: Set<Equipment>): String = json.encodeToString(v)
    @TypeConverter fun jsonToEquipment(v: String): Set<Equipment> = json.decodeFromString(v)

    @TypeConverter fun areasToJson(v: Set<BodyArea>): String = json.encodeToString(v)
    @TypeConverter fun jsonToAreas(v: String): Set<BodyArea> = json.decodeFromString(v)

    @TypeConverter fun symptomsToJson(v: Set<Symptom>): String = json.encodeToString(v)
    @TypeConverter fun jsonToSymptoms(v: String): Set<Symptom> = json.decodeFromString(v)

    @TypeConverter fun dietToJson(v: DietRules): String = json.encodeToString(v)
    @TypeConverter fun jsonToDiet(v: String): DietRules = json.decodeFromString(v)

    @TypeConverter fun ingredientsToJson(v: List<Ingredient>): String = json.encodeToString(v)
    @TypeConverter fun jsonToIngredients(v: String): List<Ingredient> = json.decodeFromString(v)

    @TypeConverter fun stringsToJson(v: List<String>): String = json.encodeToString(v)
    @TypeConverter fun jsonToStrings(v: String): List<String> = json.decodeFromString(v)

    @TypeConverter fun exerciseItemsToJson(v: List<ExerciseItem>): String = json.encodeToString(v)
    @TypeConverter fun jsonToExerciseItems(v: String): List<ExerciseItem> = json.decodeFromString(v)

    @TypeConverter fun nullableInstantToLong(v: Instant?): Long? = v?.toEpochMilli()
    @TypeConverter fun longToNullableInstant(v: Long?): Instant? = v?.let(Instant::ofEpochMilli)
}
