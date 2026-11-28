package dev.krishnabuilds.fitness.data.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import dev.krishnabuilds.fitness.data.repo.ExerciseLibraryProvider
import dev.krishnabuilds.fitness.data.repo.WorkoutRepository
import dev.krishnabuilds.fitness.domain.diet.DietRules
import dev.krishnabuilds.fitness.domain.exercise.ExerciseKind
import dev.krishnabuilds.fitness.domain.plan.PlanFixtures
import dev.krishnabuilds.fitness.domain.profile.ActivityLevel
import dev.krishnabuilds.fitness.domain.profile.Goal
import dev.krishnabuilds.fitness.domain.profile.Sex
import dev.krishnabuilds.fitness.domain.workout.SessionCompressor
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
class WorkoutDaoTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: WorkoutRepository
    private var profileId = 0L
    private val start = LocalDate.of(2026, 11, 30)
    private val block = (0L until 7).map { start.plusDays(it) }

    @Before fun setUp() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = WorkoutRepository(db.workoutDao(), ExerciseLibraryProvider(context), Clock.fixed(Instant.parse("2026-11-30T08:00:00Z"), ZoneOffset.UTC))
        profileId = db.profileDao().upsert(
            Profile(
                name = "A", avatarEmoji = "🙂", colorIndex = 0, birthYear = 1990, sex = Sex.MALE, heightCm = 175.0, weightKg = 75.0,
                goal = Goal.MAINTAIN, activityLevel = ActivityLevel.LIGHT, equipment = emptySet(), workoutDaysPerWeek = 3, workoutMinutes = 30,
                limitations = emptySet(), healthNotes = "", diet = DietRules(), waterTargetMlOverride = 0, createdAt = Instant.EPOCH,
            ),
        )
    }

    @After fun tearDown() = db.close()

    private fun sessions(vararg offsets: Long) = offsets.map { start.plusDays(it) }.associateWith { PlanFixtures.session(it.toString()) }

    private fun log(sessionId: Long, day: LocalDate, ex: String, reps: Int, kg: Double?) = SetLog(
        profileId = profileId, sessionId = sessionId, day = day, exerciseId = ex, block = ExerciseKind.MAIN, itemIndex = 0, setIndex = 0,
        reps = reps, weightKg = kg, doneAt = Instant.EPOCH,
    )

    @Test fun `a week saves its training days and rest days have no row`() = runTest {
        repo.savePlan(profileId, block, sessions(0, 2, 4))
        val rows = repo.sessionsBetween(profileId, block.first(), block.last()).first()
        assertThat(rows.map { it.day }).containsExactly(start, start.plusDays(2), start.plusDays(4)).inOrder()
        assertThat(rows.first().main).isEqualTo(PlanFixtures.session(start.toString()).main)
        assertThat(repo.sessionOn(profileId, start.plusDays(1)).first()).isNull()
        assertThat(repo.plansFrom(profileId, start).first().single().dates).isEqualTo(block)
    }

    @Test fun `re-planning replaces sessions but logged sets survive`() = runTest {
        repo.savePlan(profileId, block, sessions(0, 2, 4))
        val first = repo.sessionOnNow(profileId, start)!!
        repo.logSet(log(first.id, start, "db_goblet_squat", 10, 12.0))
        repo.savePlan(profileId, block, sessions(1, 3, 5))
        assertThat(repo.sessionOnNow(profileId, start)).isNull()
        assertThat(repo.plansFrom(profileId, start).first()).hasSize(1)
        assertThat(repo.sets(first.id).first()).hasSize(1)
        assertThat(repo.lastWeights(profileId, listOf("db_goblet_squat", "pushup"))).containsExactly("db_goblet_squat", 12.0)
        assertThat(repo.history(profileId, start).single()).startsWith("db_goblet_squat on 2026-11-30: 1 set, best 10 reps at 12 kg")
    }

    @Test fun `an adjusted day can go back to the plan`() = runTest {
        repo.savePlan(profileId, block, sessions(0))
        val row = repo.sessionOnNow(profileId, start)!!
        val long = row.toSession().copy(main = row.main.map { it.copy(sets = 6, restSec = 120) })
        repo.adjust(row, long, "Longer")
        val short = repo.sessionNow(row.id)!!
        repo.adjust(short, SessionCompressor.fit(short.toSession(), 15), "15-minute version")
        val adjusted = repo.sessionNow(row.id)!!
        assertThat(adjusted.adjusted).isEqualTo("15-minute version")
        repo.backToPlan(adjusted)
        val back = repo.sessionNow(row.id)!!
        assertThat(back.adjusted).isNull()
        assertThat(back.original).isNull()
        assertThat(back.main).isEqualTo(row.main) // the first plan, not the intermediate change
    }

    @Test fun `start, finish and reopen`() = runTest {
        repo.savePlan(profileId, block, sessions(0))
        val id = repo.sessionOnNow(profileId, start)!!.id
        repo.start(id)
        repo.finish(id, " Felt strong ")
        assertThat(repo.sessionNow(id)!!.done).isTrue()
        assertThat(repo.sessionNow(id)!!.note).isEqualTo("Felt strong")
        repo.reopen(id)
        assertThat(repo.sessionNow(id)!!.done).isFalse()
        assertThat(repo.sessionNow(id)!!.started).isTrue()
    }
}
