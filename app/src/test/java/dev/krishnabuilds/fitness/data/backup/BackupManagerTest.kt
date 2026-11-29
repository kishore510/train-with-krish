package dev.krishnabuilds.fitness.data.backup

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import dev.krishnabuilds.fitness.data.db.AppDatabase
import dev.krishnabuilds.fitness.data.db.JournalEntry
import dev.krishnabuilds.fitness.data.db.Profile
import dev.krishnabuilds.fitness.data.photos.PhotoStore
import dev.krishnabuilds.fitness.domain.diet.DietRules
import dev.krishnabuilds.fitness.domain.profile.ActivityLevel
import dev.krishnabuilds.fitness.domain.profile.Goal
import dev.krishnabuilds.fitness.domain.profile.Sex
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
class BackupManagerTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val clock = Clock.fixed(Instant.parse("2026-11-29T08:00:00Z"), ZoneOffset.UTC)
    private val prefsFile = File(context.filesDir, "test-settings.preferences_pb")
    private val dataStore = PreferenceDataStoreFactory.create { prefsFile }
    private lateinit var db: AppDatabase

    private fun open() = Room.databaseBuilder(context, AppDatabase::class.java, AppDatabase.NAME)
        .addMigrations(*AppDatabase.MIGRATIONS).allowMainThreadQueries().build()

    private val profile = Profile(
        name = "A", avatarEmoji = "🙂", colorIndex = 0, birthYear = 1990, sex = Sex.FEMALE, heightCm = 160.0, weightKg = 58.0,
        goal = Goal.MAINTAIN, activityLevel = ActivityLevel.LIGHT, equipment = emptySet(), workoutDaysPerWeek = 3, workoutMinutes = 30,
        limitations = emptySet(), healthNotes = "", diet = DietRules(), waterTargetMlOverride = 0, createdAt = Instant.EPOCH, kcalAdjustment = -100,
    )

    @Before fun setUp() {
        context.deleteDatabase(AppDatabase.NAME)
        File(context.filesDir, PhotoStore.DIR).deleteRecursively()
        db = open()
    }

    @After fun tearDown() {
        runCatching { db.close() }
    }

    @Test fun `export then restore brings back rows, photos and settings, but never the AI token`() = runBlocking {
        val id = db.profileDao().upsert(profile)
        db.journalDao().insert(JournalEntry(profileId = id, day = LocalDate.of(2026, 11, 28), loggedAt = Instant.EPOCH, weightKg = 58.2, note = "ok"))
        File(context.filesDir, "${PhotoStore.DIR}/abc-123.jpg").apply { parentFile!!.mkdirs(); writeBytes(byteArrayOf(1, 2, 3)) }
        dataStore.edit {
            it[stringPreferencesKey("theme_mode")] = "DARK"
            it[stringPreferencesKey("ai_token_encrypted")] = "secret-a"
        }

        val out = ByteArrayOutputStream()
        val manifest = BackupManager(context, db, dataStore, clock).export(out)
        assertThat(manifest.profiles).isEqualTo(1)
        assertThat(manifest.photos).isEqualTo(1)
        assertThat(manifest.dbVersion).isEqualTo(AppDatabase.VERSION)
        assertThat(String(out.toByteArray(), Charsets.ISO_8859_1)).doesNotContain("secret-a")

        // Change everything after the backup.
        db.profileDao().delete(db.profileDao().get(id)!!)
        File(context.filesDir, "${PhotoStore.DIR}/abc-123.jpg").delete()
        File(context.filesDir, "${PhotoStore.DIR}/later.jpg").writeBytes(byteArrayOf(9))
        dataStore.edit {
            it[stringPreferencesKey("theme_mode")] = "LIGHT"
            it[stringPreferencesKey("ai_token_encrypted")] = "secret-b"
        }

        val manager = BackupManager(context, db, dataStore, clock)
        val staged = manager.stage(ByteArrayInputStream(out.toByteArray()))
        manager.restore(staged)

        db = open()
        val restored = db.profileDao().get(id)!!
        assertThat(restored.name).isEqualTo("A")
        assertThat(restored.kcalAdjustment).isEqualTo(-100)
        assertThat(db.journalDao().latestWeight(id)).isEqualTo(58.2)
        assertThat(File(context.filesDir, PhotoStore.DIR).list()!!.toList()).containsExactly("abc-123.jpg")
        val prefs = dataStore.data.first()
        assertThat(prefs[stringPreferencesKey("theme_mode")]).isEqualTo("DARK")
        assertThat(prefs[stringPreferencesKey("ai_token_encrypted")]).isEqualTo("secret-b") // this phone's token stays
    }

    private fun zip(vararg entries: Pair<String, ByteArray>): ByteArray = ByteArrayOutputStream().also { bytes ->
        ZipOutputStream(bytes).use { z -> entries.forEach { (n, b) -> z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() } }
    }.toByteArray()

    private fun stageFails(data: ByteArray): String {
        val manager = BackupManager(context, db, dataStore, clock)
        return assertThrows(BackupException::class.java) { runBlocking { manager.stage(ByteArrayInputStream(data)) } }.message!!
    }

    @Test fun `a path outside the backup is refused before anything is written`() {
        assertThat(stageFails(zip("../../databases/fitness.db" to byteArrayOf(1)))).contains("isn't a backup")
        assertThat(File(context.filesDir, "../databases/x").exists()).isFalse()
    }

    @Test fun `a backup from a newer app version is refused`() {
        val manifest = """{"format":1,"dbVersion":${AppDatabase.VERSION + 1},"createdAt":0,"profiles":1,"photos":0}"""
        assertThat(stageFails(zip("manifest.json" to manifest.toByteArray(), "fitness.db" to byteArrayOf(1)))).contains("newer version")
    }

    @Test fun `a damaged database is refused and nothing changes`() = runBlocking {
        val id = db.profileDao().upsert(profile)
        val manifest = """{"format":1,"dbVersion":${AppDatabase.VERSION},"createdAt":0,"profiles":1,"photos":0}"""
        assertThat(stageFails(zip("manifest.json" to manifest.toByteArray(), "fitness.db" to "not a database".toByteArray()))).contains("damaged")
        assertThat(db.profileDao().get(id)).isNotNull()
    }

    @Test fun `a file that isn't a zip is refused`() {
        assertThat(stageFails("hello".toByteArray())).contains("isn't a backup")
    }
}
