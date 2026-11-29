package dev.krishnabuilds.fitness.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import dev.krishnabuilds.fitness.ai.MealPlanInput
import dev.krishnabuilds.fitness.domain.diet.DietRules
import dev.krishnabuilds.fitness.domain.diet.checker
import dev.krishnabuilds.fitness.domain.plan.MealRules
import dev.krishnabuilds.fitness.domain.plan.mealPreferences
import dev.krishnabuilds.fitness.domain.nutrition.NutritionTargets
import dev.krishnabuilds.fitness.domain.nutrition.Targets
import dev.krishnabuilds.fitness.domain.profile.ActivityLevel
import dev.krishnabuilds.fitness.domain.profile.BodyArea
import dev.krishnabuilds.fitness.domain.profile.Equipment
import dev.krishnabuilds.fitness.domain.profile.Ethnicity
import dev.krishnabuilds.fitness.domain.profile.Goal
import dev.krishnabuilds.fitness.domain.profile.Sex
import java.time.Instant
import java.time.LocalDate

@Entity(tableName = "profiles")
data class Profile(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val avatarEmoji: String,
    /** Index into the theme's profile accents, so each person's screens look distinct. */
    val colorIndex: Int,
    val birthYear: Int,
    val sex: Sex,
    val heightCm: Double,
    val weightKg: Double,
    val goal: Goal,
    val activityLevel: ActivityLevel,
    val equipment: Set<Equipment>,
    val workoutDaysPerWeek: Int,
    val workoutMinutes: Int,
    val limitations: Set<BodyArea>,
    /** Injuries or medical conditions in the person's own words. Anything here makes
     *  plans conservative and shows a "check with a professional" note. */
    val healthNotes: String,
    val diet: DietRules,
    /** 0 means "use the default from body weight". */
    val waterTargetMlOverride: Int,
    val createdAt: Instant,
    /** The weekly check-ins' running change to the calorie target, in kcal a day. */
    @ColumnInfo(defaultValue = "0") val kcalAdjustment: Int = 0,
    /** Optional family background; null is "prefer not to say". Used for BMI and waist cut-offs. */
    val ethnicity: Ethnicity? = null,
    /** Cycle tracking, opt-in and only offered for female profiles. */
    @ColumnInfo(defaultValue = "0") val cycleTracking: Boolean = false,
) {
    fun age(today: LocalDate): Int = today.year - birthYear

    /** Tracking is on and still applies (switching sex to male hides it without deleting logs). */
    val tracksCycle: Boolean get() = cycleTracking && sex == Sex.FEMALE

    val needsCaution: Boolean get() = limitations.isNotEmpty() || healthNotes.isNotBlank()

    /** What the meal prompts and the validator need, for plans made on [today]. */
    fun mealPlanInput(today: LocalDate): MealPlanInput {
        val t = targets(today)
        val rules = MealRules(diet.checker(), diet.mealsPerDay, diet.maxCookMinutes, t.kcal, t.proteinG, preferences = diet.mealPreferences())
        return MealPlanInput(rules, diet, t.carbsG, t.fatG, healthNotes)
    }

    fun targets(today: LocalDate): Targets {
        val t = NutritionTargets.compute(sex, weightKg, heightCm, age(today), activityLevel, goal, diet.proteinTargetG, kcalAdjustment)
        return if (waterTargetMlOverride > 0) t.copy(waterMl = waterTargetMlOverride) else t
    }
}

@Entity(
    tableName = "water_logs",
    foreignKeys = [ForeignKey(entity = Profile::class, parentColumns = ["id"], childColumns = ["profileId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("profileId", "day")],
)
data class WaterLog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val profileId: Long,
    val amountMl: Int,
    val loggedAt: Instant,
    val day: LocalDate,
)

@Entity(
    tableName = "journal_entries",
    foreignKeys = [ForeignKey(entity = Profile::class, parentColumns = ["id"], childColumns = ["profileId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("profileId", "day")],
)
data class JournalEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val profileId: Long,
    val day: LocalDate,
    val loggedAt: Instant,
    /** 1–5, null when not recorded in this entry. */
    val mood: Int? = null,
    val energy: Int? = null,
    val sleepHours: Double? = null,
    val weightKg: Double? = null,
    val note: String = "",
)
