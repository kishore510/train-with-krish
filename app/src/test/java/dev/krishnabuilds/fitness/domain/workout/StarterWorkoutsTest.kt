package dev.krishnabuilds.fitness.domain.workout

import com.google.common.truth.Truth.assertThat
import dev.krishnabuilds.fitness.domain.exercise.ExerciseLibrary
import dev.krishnabuilds.fitness.domain.plan.Validated
import dev.krishnabuilds.fitness.domain.plan.WorkoutPlanValidator
import dev.krishnabuilds.fitness.domain.plan.WorkoutRules
import dev.krishnabuilds.fitness.domain.profile.BodyArea
import dev.krishnabuilds.fitness.domain.profile.Equipment
import dev.krishnabuilds.fitness.domain.profile.Goal
import org.junit.Test
import java.io.File
import java.time.LocalDate

class StarterWorkoutsTest {

    private val library: ExerciseLibrary by lazy {
        val file = listOf("src/main/assets/${ExerciseLibrary.ASSET}", "app/src/main/assets/${ExerciseLibrary.ASSET}").map(::File).first { it.exists() }
        ExerciseLibrary.parse(file.readText())
    }

    private val start = LocalDate.of(2026, 11, 30)

    private fun rules(days: Int, equipment: Set<Equipment> = emptySet(), minutes: Int = 45, limits: Set<BodyArea> = emptySet()) =
        WorkoutRules(library.byId, equipment, days, minutes, limits)

    private val kits = listOf(
        emptySet(),
        setOf(Equipment.DUMBBELLS),
        setOf(Equipment.RESISTANCE_BANDS, Equipment.YOGA_MAT),
        setOf(Equipment.DUMBBELLS, Equipment.BENCH, Equipment.PULLUP_BAR),
        setOf(Equipment.FULL_GYM),
    )

    @Test fun `every day count, kit and goal gives a full week that passes the validator`() {
        for (days in 1..7) for (kit in kits) for (goal in Goal.entries) for (minutes in listOf(20, 45, 75)) {
            val dates = TrainingDays.dates(start, days)
            val week = StarterWorkouts.week(rules(days, kit, minutes), goal, dates)
            assertThat(week.keys).containsExactlyElementsIn(dates)
            week.values.forEach { s ->
                assertThat(WorkoutPlanValidator.validateSession(s, rules(days, kit, minutes))).isInstanceOf(Validated.Valid::class.java)
                assertThat(s.estimatedMinutes).isAtMost(minutes)
            }
        }
    }

    @Test fun `protected areas are respected and the plan stays gentle`() {
        val limits = setOf(BodyArea.KNEE, BodyArea.LOWER_BACK)
        val r = rules(3, setOf(Equipment.DUMBBELLS), limits = limits)
        val week = StarterWorkouts.week(r, Goal.BUILD_MUSCLE, TrainingDays.dates(start, 3))
        assertThat(week).hasSize(3)
        week.values.flatMap { it.warmup + it.main + it.cooldown }.forEach { item ->
            assertThat(library[item.exerciseId]!!.stresses intersect limits).isEmpty()
            item.targetRpe?.let { assertThat(it).isAtMost(WorkoutPlanValidator.CONSERVATIVE_MAX_RPE) }
        }
    }

    @Test fun `only owned equipment is used`() {
        val week = StarterWorkouts.week(rules(4), Goal.MAINTAIN, TrainingDays.dates(start, 4))
        week.values.flatMap { it.warmup + it.main + it.cooldown }.forEach { item ->
            assertThat(library[item.exerciseId]!!.equipment).isEmpty()
        }
    }

    @Test fun `a repeated day type uses different moves`() {
        val week = StarterWorkouts.week(rules(6, setOf(Equipment.FULL_GYM)), Goal.BUILD_MUSCLE, TrainingDays.dates(start, 6)).values.toList()
        val firstPush = week[0].main.map { it.exerciseId }
        val secondPush = week[3].main.map { it.exerciseId }
        assertThat(week[0].title).isEqualTo(week[3].title)
        assertThat(firstPush).isNotEqualTo(secondPush)
    }
}
