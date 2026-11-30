package dev.krishnabuilds.fitness.data.repo

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import dev.krishnabuilds.fitness.data.db.AppDatabase
import dev.krishnabuilds.fitness.data.db.BodyMeasurement
import dev.krishnabuilds.fitness.data.db.Measure
import dev.krishnabuilds.fitness.data.db.Profile
import dev.krishnabuilds.fitness.domain.diet.DietRules
import dev.krishnabuilds.fitness.domain.health.Level
import dev.krishnabuilds.fitness.domain.profile.ActivityLevel
import dev.krishnabuilds.fitness.domain.profile.Ethnicity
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
class BodyRepositoryTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: BodyRepository
    private val today = LocalDate.of(2026, 11, 29)
    private val profile = Profile(
        id = 1, name = "A", avatarEmoji = "🙂", colorIndex = 0, birthYear = 1989, sex = Sex.MALE, heightCm = 175.0, weightKg = 73.5,
        goal = Goal.MAINTAIN, activityLevel = ActivityLevel.LIGHT, equipment = emptySet(), workoutDaysPerWeek = 3, workoutMinutes = 40,
        limitations = emptySet(), healthNotes = "", diet = DietRules(), waterTargetMlOverride = 0, createdAt = Instant.EPOCH,
        ethnicity = Ethnicity.ASIAN_INDIAN,
    )

    @Before fun setUp() = runTest {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java).allowMainThreadQueries().build()
        db.profileDao().upsert(profile)
        repo = BodyRepository(db.bodyMeasurementDao(), Clock.fixed(Instant.parse("2026-11-29T08:00:00Z"), ZoneOffset.UTC))
    }

    @After fun tearDown() = db.close()

    private fun m(day: LocalDate, waist: Double? = null, hip: Double? = null, id: Long = 0) =
        BodyMeasurement(id = id, profileId = 1, day = day, loggedAt = Instant.EPOCH, waistCm = waist, hipCm = hip)

    @Test fun `a second save on the same day replaces the first`() = runTest {
        repo.save(m(today, waist = 90.0))
        repo.save(m(today, waist = 89.0, hip = 99.0))
        val all = repo.measurements(1).first()
        assertThat(all).hasSize(1)
        assertThat(all.single().waistCm).isEqualTo(89.0)
    }

    @Test fun `an emptied entry deletes the day`() = runTest {
        repo.save(m(today, waist = 90.0))
        val saved = repo.measurements(1).first().single()
        repo.save(saved.copy(waistCm = null))
        assertThat(repo.measurements(1).first()).isEmpty()
    }

    @Test fun `moving an entry onto a day that has one replaces it`() = runTest {
        repo.save(m(today, waist = 90.0))
        repo.save(m(today.minusDays(1), waist = 91.0))
        val yesterday = repo.measurements(1).first().first { it.day == today.minusDays(1) }
        repo.save(yesterday.copy(day = today))
        val all = repo.measurements(1).first()
        assertThat(all.map { it.day to it.waistCm }).containsExactly(today to 91.0)
    }

    @Test fun `latest takes each measure from its newest reading, and stale ones don't feed the report`() = runTest {
        repo.save(m(today.minusDays(120), waist = 95.0, hip = 100.0))
        repo.save(m(today.minusDays(3), waist = 88.0))
        val all = repo.measurements(1).first()
        val latest = BodyRepository.latest(all)
        assertThat(latest[Measure.WAIST]).isEqualTo(today.minusDays(3) to 88.0)
        assertThat(latest[Measure.HIP]).isEqualTo(today.minusDays(120) to 100.0)
        val report = BodyRepository.report(profile, all, today)
        assertThat(report.waistToHeight!!.level).isEqualTo(Level.INCREASED) // 88 / 175 = 0.50
        assertThat(report.waistToHip).isNull() // hips are 120 days old
    }

    @Test fun `tape gives the newest value and the change since the first reading`() = runTest {
        repo.save(m(today.minusDays(28), waist = 92.0))
        repo.save(m(today.minusDays(14), waist = 90.5, hip = 101.0))
        repo.save(m(today.minusDays(1), waist = 89.2))
        val tape = BodyRepository.tape(repo.measurements(1).first(), listOf(Measure.WAIST, Measure.CHEST, Measure.HIP))
        assertThat(tape.map { it.measure }).containsExactly(Measure.WAIST, Measure.HIP).inOrder() // chest never logged
        val waist = tape[0]
        assertThat(waist.value).isEqualTo(89.2)
        assertThat(waist.day).isEqualTo(today.minusDays(1))
        assertThat(waist.change).isEqualTo(-2.8)
        assertThat(waist.sinceDay).isEqualTo(today.minusDays(28))
        assertThat(tape[1].change).isNull() // one reading only
    }
}
