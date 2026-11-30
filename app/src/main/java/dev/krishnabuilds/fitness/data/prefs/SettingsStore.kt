package dev.krishnabuilds.fitness.data.prefs

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import dev.krishnabuilds.fitness.domain.reminders.QuietHours
import dev.krishnabuilds.fitness.domain.units.BodyUnits
import dev.krishnabuilds.fitness.domain.units.HeightUnit
import dev.krishnabuilds.fitness.domain.units.LengthUnit
import dev.krishnabuilds.fitness.domain.units.WeightUnit
import dev.krishnabuilds.fitness.domain.reminders.minuteOfDay
import dev.krishnabuilds.fitness.domain.reminders.minuteToTime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

enum class ThemeMode(val label: String) { SYSTEM("System"), LIGHT("Light"), DARK("Dark") }

data class Settings(
    val activeProfileId: Long? = null,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    /** Hide Android's navigation bar; swipe up from the bottom edge to show it briefly. */
    val fullScreen: Boolean = true,
    /** For this phone, so it applies to both profiles' reminders. */
    val quietHours: QuietHours = QuietHours(),
    /** The workout player reads moves, rests and countdowns out loud. */
    val voiceCoach: Boolean = false,
    /** Updates dismissed from the bell on Today, as "<profileId>|<key>". */
    val dismissedUpdates: Set<String> = emptySet(),
    /** Guides opened (or put aside from Today), as "<profileId>|<guideId>". */
    val readGuides: Set<String> = emptySet(),
    /** The first-run welcome tour was finished or skipped on this phone. */
    val onboardingDone: Boolean = false,
    /** Units for weight, tape measurements and height. Stored values stay metric. */
    val units: BodyUnits = BodyUnits(),
    /**
     * Show actual weight and tape numbers. Off by default: cards and charts then show
     * only what was gained or lost, for privacy when the phone is being looked at.
     */
    val showBodyNumbers: Boolean = false,
    /** The one profile that shows this phone's steps from Health Connect; null when none does. */
    val stepsProfileId: Long? = null,
)

@Singleton
class SettingsStore @Inject constructor(private val store: DataStore<Preferences>) {

    val settings: Flow<Settings> = store.data.map { p ->
        Settings(
            activeProfileId = p[ACTIVE_PROFILE],
            themeMode = p[THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.SYSTEM,
            fullScreen = p[FULL_SCREEN] ?: true,
            voiceCoach = p[VOICE_COACH] ?: false,
            dismissedUpdates = p[DISMISSED_UPDATES] ?: emptySet(),
            readGuides = p[READ_GUIDES] ?: emptySet(),
            onboardingDone = p[ONBOARDING_DONE] ?: false,
            units = BodyUnits(
                weight = p[WEIGHT_UNIT]?.let { runCatching { WeightUnit.valueOf(it) }.getOrNull() } ?: WeightUnit.KG,
                length = p[LENGTH_UNIT]?.let { runCatching { LengthUnit.valueOf(it) }.getOrNull() } ?: LengthUnit.CM,
                height = p[HEIGHT_UNIT]?.let { runCatching { HeightUnit.valueOf(it) }.getOrNull() } ?: HeightUnit.CM,
            ),
            showBodyNumbers = p[SHOW_BODY_NUMBERS] ?: false,
            stepsProfileId = p[STEPS_PROFILE],
            quietHours = QuietHours().let { d ->
                QuietHours(
                    enabled = p[QUIET_ON] ?: d.enabled,
                    start = p[QUIET_START]?.let(::minuteToTime) ?: d.start,
                    end = p[QUIET_END]?.let(::minuteToTime) ?: d.end,
                )
            },
        )
    }

    suspend fun setActiveProfile(id: Long?) {
        store.edit { if (id == null) it.remove(ACTIVE_PROFILE) else it[ACTIVE_PROFILE] = id }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        store.edit { it[THEME_MODE] = mode.name }
    }

    suspend fun setFullScreen(enabled: Boolean) {
        store.edit { it[FULL_SCREEN] = enabled }
    }

    suspend fun setOnboardingDone(done: Boolean) {
        store.edit { it[ONBOARDING_DONE] = done }
    }

    suspend fun setUnits(units: BodyUnits) {
        store.edit {
            it[WEIGHT_UNIT] = units.weight.name
            it[LENGTH_UNIT] = units.length.name
            it[HEIGHT_UNIT] = units.height.name
        }
    }

    suspend fun setShowBodyNumbers(show: Boolean) {
        store.edit { it[SHOW_BODY_NUMBERS] = show }
    }

    suspend fun setStepsProfile(id: Long?) {
        store.edit { if (id == null) it.remove(STEPS_PROFILE) else it[STEPS_PROFILE] = id }
    }

    suspend fun setVoiceCoach(enabled: Boolean) {
        store.edit { it[VOICE_COACH] = enabled }
    }

    /**
     * Hides one update for one profile. Keys of that profile that are no longer live are
     * dropped at the same time, so the set never grows past what's on screen.
     */
    suspend fun dismissUpdate(profileId: Long, key: String, liveKeys: Set<String>) {
        val prefix = "$profileId|"
        store.edit { p ->
            val kept = (p[DISMISSED_UPDATES] ?: emptySet()).filter { !it.startsWith(prefix) || it.removePrefix(prefix) in liveKeys }
            p[DISMISSED_UPDATES] = (kept + (prefix + key)).toSet()
        }
    }

    suspend fun markGuideRead(profileId: Long, guideId: String) {
        store.edit { it[READ_GUIDES] = (it[READ_GUIDES] ?: emptySet()) + "$profileId|$guideId" }
    }

    suspend fun setQuietHours(q: QuietHours) {
        store.edit {
            it[QUIET_ON] = q.enabled
            it[QUIET_START] = q.start.minuteOfDay()
            it[QUIET_END] = q.end.minuteOfDay()
        }
    }

    private companion object {
        val ACTIVE_PROFILE = longPreferencesKey("active_profile_id")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val FULL_SCREEN = booleanPreferencesKey("full_screen")
        val VOICE_COACH = booleanPreferencesKey("voice_coach")
        val QUIET_ON = booleanPreferencesKey("quiet_hours_on")
        val QUIET_START = intPreferencesKey("quiet_hours_start")
        val QUIET_END = intPreferencesKey("quiet_hours_end")
        val DISMISSED_UPDATES = stringSetPreferencesKey("dismissed_updates")
        val READ_GUIDES = stringSetPreferencesKey("read_guides")
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        val WEIGHT_UNIT = stringPreferencesKey("weight_unit")
        val LENGTH_UNIT = stringPreferencesKey("length_unit")
        val HEIGHT_UNIT = stringPreferencesKey("height_unit")
        val SHOW_BODY_NUMBERS = booleanPreferencesKey("show_body_numbers")
        val STEPS_PROFILE = longPreferencesKey("steps_profile_id")
    }
}
