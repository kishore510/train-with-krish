package dev.krishnabuilds.fitness.data.repo

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import dev.krishnabuilds.fitness.data.db.AppDatabase
import dev.krishnabuilds.fitness.data.db.Profile
import dev.krishnabuilds.fitness.domain.cycle.Cycles
import dev.krishnabuilds.fitness.domain.cycle.Flow
import dev.krishnabuilds.fitness.domain.cycle.Symptom
import dev.krishnabuilds.fitness.domain.diet.DietRules
import dev.krishnabuilds.fitness.domain.profile.ActivityLevel
import dev.krishnabuilds.fitness.domain.profile.Goal
import dev.krishnabuilds.fitness.domain.profile.Sex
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
class CycleRepositoryTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: CycleRepository
    private val today = LocalDate.of(2026, 11, 29)

    @Before fun setUp() = runTest {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java).allowMainThreadQueries().build()
        db.profileDao().upsert(
            Profile(
                id = 1, name = "A", avatarEmoji = "🌸", colorIndex = 0, birthYear = 1991, sex = Sex.FEMALE, heightCm = 160.0, weightKg = 58.0,
                goal = Goal.MAINTAIN, activityLevel = ActivityLevel.LIGHT, equipment = emptySet(), workoutDaysPerWeek = 3, workoutMinutes = 30,
                limitations = emptySet(), healthNotes = "", diet = DietRules(), waterTargetMlOverride = 0, createdAt = Instant.EPOCH, cycleTracking = true,
            ),
        )
        repo = CycleRepository(db.cycleDao(), Clock.fixed(Instant.parse("2026-11-29T08:00:00Z"), ZoneOffset.UTC))
    }

    @After fun tearDown() = db.close()

    @Test fun `past periods logged in one go give a real average`() = runTest {
        repo.logPeriod(1, today.minusDays(58), 5, today)
        repo.logPeriod(1, today.minusDays(29), 4, today)
        val status = Cycles.status(repo.logs(1).first().map { it.toDay() }, today)
        assertThat(status.periods.map { it.days }).containsExactly(5, 4).inOrder()
        assertThat(status.cycleLengths).containsExactly(29)
        assertThat(status.cycleDay).isEqualTo(30)
    }

    @Test fun `a period running into today stops at today, and keeps what was already logged`() = runTest {
        repo.set(1, today.minusDays(1), Flow.HEAVY, setOf(Symptom.CRAMPS))
        repo.logPeriod(1, today.minusDays(2), 5, today)
        val logs = repo.logs(1).first()
        assertThat(logs.map { it.day }).containsExactly(today.minusDays(2), today.minusDays(1), today).inOrder()
        val kept = logs.first { it.day == today.minusDays(1) }
        assertThat(kept.flow).isEqualTo(Flow.HEAVY)
        assertThat(kept.symptoms).containsExactly(Symptom.CRAMPS)
    }
}
