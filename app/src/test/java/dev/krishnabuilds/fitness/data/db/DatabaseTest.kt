package dev.krishnabuilds.fitness.data.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import dev.krishnabuilds.fitness.domain.diet.Allergen
import dev.krishnabuilds.fitness.domain.diet.DietRules
import dev.krishnabuilds.fitness.domain.diet.DietType
import dev.krishnabuilds.fitness.domain.diet.FoodGroup
import dev.krishnabuilds.fitness.domain.profile.ActivityLevel
import dev.krishnabuilds.fitness.domain.profile.BodyArea
import dev.krishnabuilds.fitness.domain.profile.Equipment
import dev.krishnabuilds.fitness.domain.profile.Goal
import dev.krishnabuilds.fitness.domain.profile.Sex
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
class DatabaseTest {
    private lateinit var db: AppDatabase

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After fun tearDown() = db.close()

    private fun profile(name: String) = Profile(
        name = name, avatarEmoji = "🙂", colorIndex = 0, birthYear = 1990, sex = Sex.FEMALE, heightCm = 160.0, weightKg = 58.0,
        goal = Goal.LOSE_FAT, activityLevel = ActivityLevel.LIGHT, equipment = setOf(Equipment.DUMBBELLS, Equipment.YOGA_MAT),
        workoutDaysPerWeek = 4, workoutMinutes = 40, limitations = setOf(BodyArea.KNEE), healthNotes = "",
        diet = DietRules(DietType.VEGETARIAN, setOf(FoodGroup.EGG), listOf("capsicum"), setOf(Allergen.PEANUT), maxCookMinutes = 20, mealsPerDay = 5),
        waterTargetMlOverride = 0, createdAt = Instant.ofEpochMilli(1000),
    )

    @Test fun `structured diet rules survive a round trip`() = runTest {
        val id = db.profileDao().upsert(profile("A"))
        val loaded = db.profileDao().get(id)!!
        assertThat(loaded.diet).isEqualTo(profile("A").diet)
        assertThat(loaded.equipment).containsExactly(Equipment.DUMBBELLS, Equipment.YOGA_MAT)
        assertThat(loaded.limitations).containsExactly(BodyArea.KNEE)
    }

    @Test fun `water totals are per profile and per day`() = runTest {
        val a = db.profileDao().upsert(profile("A"))
        val b = db.profileDao().upsert(profile("B"))
        val today = LocalDate.of(2026, 11, 28)
        val dao = db.waterDao()
        dao.insert(WaterLog(profileId = a, amountMl = 250, loggedAt = Instant.EPOCH, day = today))
        dao.insert(WaterLog(profileId = a, amountMl = 500, loggedAt = Instant.EPOCH, day = today))
        dao.insert(WaterLog(profileId = a, amountMl = 250, loggedAt = Instant.EPOCH, day = today.minusDays(1)))
        dao.insert(WaterLog(profileId = b, amountMl = 250, loggedAt = Instant.EPOCH, day = today))
        assertThat(dao.observeTotal(a, today).first()).isEqualTo(750)
        assertThat(dao.observeTotal(b, today).first()).isEqualTo(250)
        assertThat(dao.observeActiveDays(a, today.minusDays(7)).first()).containsExactly(today, today.minusDays(1))
    }

    @Test fun `deleting a profile deletes its logs`() = runTest {
        val p = profile("A")
        val id = db.profileDao().upsert(p)
        db.waterDao().insert(WaterLog(profileId = id, amountMl = 250, loggedAt = Instant.EPOCH, day = LocalDate.of(2026, 1, 1)))
        db.profileDao().delete(p.copy(id = id))
        assertThat(db.waterDao().observeTotal(id, LocalDate.of(2026, 1, 1)).first()).isEqualTo(0)
    }

    @Test fun `journal saves keep the chosen day and the profile follows the latest weight`() = runTest {
        val id = db.profileDao().upsert(profile("A"))
        val clock = java.time.Clock.fixed(Instant.parse("2026-11-29T08:00:00Z"), java.time.ZoneOffset.UTC)
        val repo = dev.krishnabuilds.fitness.data.repo.JournalRepository(db.journalDao(), db.waterDao(), db.profileDao(), clock)
        val today = LocalDate.of(2026, 11, 29)
        val older = JournalEntry(profileId = id, day = today.minusDays(5), loggedAt = Instant.EPOCH, weightKg = 57.0)
        repo.save(older)
        assertThat(db.profileDao().get(id)!!.weightKg).isEqualTo(57.0)
        val newerId = repo.save(JournalEntry(profileId = id, day = today, loggedAt = Instant.EPOCH, weightKg = 56.4, mood = 4))
        assertThat(db.profileDao().get(id)!!.weightKg).isEqualTo(56.4)
        // Backfilling an earlier day doesn't overwrite the latest weight.
        repo.save(JournalEntry(profileId = id, day = today.minusDays(2), loggedAt = Instant.EPOCH, weightKg = 59.0))
        assertThat(db.profileDao().get(id)!!.weightKg).isEqualTo(56.4)
        assertThat(repo.entriesSince(id, today.minusDays(30)).first().map { it.day })
            .containsExactly(today, today.minusDays(2), today.minusDays(5)).inOrder()
        // Deleting the newest falls back to the one before it.
        repo.delete(db.journalDao().get(newerId)!!)
        assertThat(db.profileDao().get(id)!!.weightKg).isEqualTo(59.0)
        assertThat(repo.weights(id).first().map { it.kg }).containsExactly(57.0, 59.0).inOrder()
    }

    @Test fun `water totals come back per day`() = runTest {
        val id = db.profileDao().upsert(profile("A"))
        val d = LocalDate.of(2026, 11, 2)
        listOf(d to 250, d to 500, d.plusDays(1) to 250, d.plusDays(9) to 250).forEach { (day, ml) ->
            db.waterDao().insert(WaterLog(profileId = id, amountMl = ml, loggedAt = Instant.EPOCH, day = day))
        }
        assertThat(db.waterDao().observeDailyTotals(id, d, d.plusDays(6)).first().associate { it.day to it.totalMl })
            .containsExactly(d, 750, d.plusDays(1), 250)
    }
}
