package dev.krishnabuilds.fitness.data.prefs

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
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
)

@Singleton
class SettingsStore @Inject constructor(private val store: DataStore<Preferences>) {

    val settings: Flow<Settings> = store.data.map { p ->
        Settings(
            activeProfileId = p[ACTIVE_PROFILE],
            themeMode = p[THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.SYSTEM,
            fullScreen = p[FULL_SCREEN] ?: true,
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

    private companion object {
        val ACTIVE_PROFILE = longPreferencesKey("active_profile_id")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val FULL_SCREEN = booleanPreferencesKey("full_screen")
    }
}
