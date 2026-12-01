package dev.krishnabuilds.fitness.ui.profiles

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.krishnabuilds.fitness.data.db.Profile
import dev.krishnabuilds.fitness.data.repo.ProfileRepository
import dev.krishnabuilds.fitness.domain.diet.Cuisine
import dev.krishnabuilds.fitness.domain.diet.CuisineSuggestions
import dev.krishnabuilds.fitness.domain.diet.DietRules
import dev.krishnabuilds.fitness.domain.diet.DietType
import dev.krishnabuilds.fitness.domain.nutrition.NutritionTargets
import dev.krishnabuilds.fitness.domain.nutrition.Targets
import dev.krishnabuilds.fitness.domain.profile.ActivityLevel
import dev.krishnabuilds.fitness.domain.profile.Equipment
import dev.krishnabuilds.fitness.domain.profile.Ethnicity
import dev.krishnabuilds.fitness.domain.profile.Goal
import dev.krishnabuilds.fitness.domain.profile.Sex
import dev.krishnabuilds.fitness.ui.nav.ProfileEditRoute
import dev.krishnabuilds.fitness.ui.theme.AccentCount
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject

/** Text-field values are kept as strings while typing and parsed on save. */
data class NumberFields(
    val birthYear: String = "",
    val heightCm: String = "",
    val weightKg: String = "",
    val proteinG: String = "",
    val waterMl: String = "",
)

@HiltViewModel
class ProfileEditViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val repo: ProfileRepository,
    private val clock: Clock,
) : ViewModel() {

    private val id: Long = savedState.toRoute<ProfileEditRoute>().id
    val isNew: Boolean = id == 0L

    var loaded by mutableStateOf(isNew)
        private set
    var draft by mutableStateOf(defaultProfile())
        private set
    var numbers by mutableStateOf(NumberFields())
        private set
    var errors by mutableStateOf<Map<String, String>>(emptyMap())
        private set
    var canDelete by mutableStateOf(false)
        private set
    /** The goal as saved, so a new goal can drop check-in changes made for the old one. */
    private var savedGoal: Goal? = null

    init {
        viewModelScope.launch {
            if (isNew) {
                val count = repo.profiles.first().size
                draft = draft.copy(colorIndex = count % AccentCount)
                numbers = numbers.from(draft)
            } else {
                repo.get(id)?.let {
                    draft = it
                    savedGoal = it.goal
                    numbers = NumberFields().from(it)
                }
                canDelete = true
                loaded = true
            }
        }
    }

    fun update(change: (Profile) -> Profile) {
        draft = change(draft)
    }

    fun updateDiet(change: (DietRules) -> DietRules) {
        draft = draft.copy(diet = change(draft.diet))
    }

    /** Set once the person picks a diet or cuisine themselves; from then on a change of
     *  background no longer touches them. Existing profiles never get suggestions. */
    private var dietChosen by mutableStateOf(!isNew)
    private var cuisinesChosen by mutableStateOf(!isNew)

    /** Background sets the BMI cut-offs and, on a new profile, suggests the food below
     *  ([CuisineSuggestions]) until the person makes those choices themselves. */
    fun setEthnicity(ethnicity: Ethnicity?) {
        draft = draft.copy(ethnicity = ethnicity)
        updateDiet { d ->
            var next = d
            if (!cuisinesChosen) next = next.copy(cuisines = CuisineSuggestions.cuisinesFor(ethnicity))
            if (!dietChosen) next = next.withDietType(CuisineSuggestions.dietFor(ethnicity))
            next
        }
    }

    fun setDietType(type: DietType) {
        dietChosen = true
        updateDiet { it.withDietType(type) }
    }

    fun toggleCuisine(cuisine: Cuisine) {
        cuisinesChosen = true
        updateDiet { it.copy(cuisines = if (cuisine in it.cuisines) it.cuisines - cuisine else it.cuisines + cuisine) }
    }

    private fun DietRules.withDietType(type: DietType) = copy(dietType = type, exclusions = exclusions - type.implied)

    fun updateNumbers(change: (NumberFields) -> NumberFields) {
        numbers = change(numbers)
        errors = emptyMap()
    }

    /** Live preview of daily targets from what's typed so far. */
    fun previewTargets(): Targets? {
        val parsed = parse() ?: return null
        val age = LocalDate.now(clock).year - parsed.birthYear
        return NutritionTargets.compute(parsed.sex, parsed.weightKg, parsed.heightCm, age, parsed.activityLevel, parsed.goal, parsed.diet.proteinTargetG, parsed.kcalAdjustment)
    }

    /** The weekly check-ins' running change that will be saved: none once the goal changes. */
    val kcalAdjustment: Int get() = if (savedGoal != null && draft.goal != savedGoal) 0 else draft.kcalAdjustment

    fun resetAdjustment() { draft = draft.copy(kcalAdjustment = 0) }

    fun save(onSaved: () -> Unit) {
        val validation = validate()
        errors = validation
        if (validation.isNotEmpty()) return
        val profile = parse() ?: return
        viewModelScope.launch {
            repo.save(profile)
            onSaved()
        }
    }

    fun delete(onDeleted: () -> Unit) {
        viewModelScope.launch {
            repo.get(id)?.let { repo.delete(it) }
            onDeleted()
        }
    }

    private fun validate(): Map<String, String> = buildMap {
        val year = LocalDate.now(clock).year
        if (draft.name.isBlank()) put("name", "Add a name")
        numbers.birthYear.toIntOrNull().let { if (it == null || it !in (year - 100)..(year - 13)) put("birthYear", "Year between ${year - 100} and ${year - 13}") }
        numbers.heightCm.toDoubleOrNull().let { if (it == null || it !in 120.0..230.0) put("heightCm", "120–230 cm") }
        numbers.weightKg.toDoubleOrNull().let { if (it == null || it !in 30.0..250.0) put("weightKg", "30–250 kg") }
        if (numbers.proteinG.isNotBlank()) numbers.proteinG.toIntOrNull().let { if (it == null || it !in 30..300) put("proteinG", "30–300 g, or leave empty") }
        if (numbers.waterMl.isNotBlank()) numbers.waterMl.toIntOrNull().let { if (it == null || it !in 1000..6000) put("waterMl", "1000–6000 ml, or leave empty") }
    }

    private fun parse(): Profile? {
        val birthYear = numbers.birthYear.toIntOrNull() ?: return null
        val height = numbers.heightCm.toDoubleOrNull() ?: return null
        val weight = numbers.weightKg.toDoubleOrNull() ?: return null
        if (height <= 0 || weight <= 0) return null
        return draft.copy(
            name = draft.name.trim(),
            birthYear = birthYear,
            heightCm = height,
            weightKg = weight,
            diet = draft.diet.copy(proteinTargetG = numbers.proteinG.toIntOrNull()),
            waterTargetMlOverride = numbers.waterMl.toIntOrNull() ?: 0,
            healthNotes = draft.healthNotes.trim(),
            kcalAdjustment = kcalAdjustment,
        )
    }

    private fun NumberFields.from(p: Profile) = copy(
        birthYear = p.birthYear.toString(),
        heightCm = p.heightCm.trimZero(),
        weightKg = p.weightKg.trimZero(),
        proteinG = p.diet.proteinTargetG?.toString().orEmpty(),
        waterMl = p.waterTargetMlOverride.takeIf { it > 0 }?.toString().orEmpty(),
    )

    private fun Double.trimZero(): String = if (this % 1.0 == 0.0) toLong().toString() else toString()

    private fun defaultProfile() = Profile(
        name = "",
        avatarEmoji = "🙂",
        colorIndex = 0,
        birthYear = LocalDate.now(clock).year - 35,
        sex = Sex.MALE,
        heightCm = 170.0,
        weightKg = 70.0,
        goal = Goal.MAINTAIN,
        activityLevel = ActivityLevel.LIGHT,
        equipment = setOf(Equipment.YOGA_MAT),
        workoutDaysPerWeek = 3,
        workoutMinutes = 40,
        limitations = emptySet(),
        healthNotes = "",
        diet = DietRules(),
        waterTargetMlOverride = 0,
        createdAt = Instant.EPOCH,
    )
}
