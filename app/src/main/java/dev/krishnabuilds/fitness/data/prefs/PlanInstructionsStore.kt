package dev.krishnabuilds.fitness.data.prefs

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The person's own instructions for their meal plans ("same breakfast every day: …",
 * "add a whey shake in the evening"), per profile, in their words. Every plan, day
 * and swap the AI writes for that profile follows them until they're removed.
 */
@Singleton
class PlanInstructionsStore @Inject constructor(private val store: DataStore<Preferences>) {

    fun observe(profileId: Long): Flow<List<String>> = store.data.map { decode(it[key(profileId)]) }

    suspend fun get(profileId: Long): List<String> = observe(profileId).first()

    /** Adds [text] (trimmed, capped) unless it's empty or already there. */
    suspend fun add(profileId: Long, text: String) {
        val clean = text.trim().take(MAX_CHARS)
        if (clean.isEmpty()) return
        store.edit { p ->
            val now = decode(p[key(profileId)])
            if (now.none { it.equals(clean, ignoreCase = true) }) p[key(profileId)] = encode((now + clean).takeLast(MAX_COUNT))
        }
    }

    suspend fun remove(profileId: Long, text: String) {
        store.edit { p ->
            val left = decode(p[key(profileId)]) - text
            if (left.isEmpty()) p.remove(key(profileId)) else p[key(profileId)] = encode(left)
        }
    }

    suspend fun clear(profileId: Long) {
        store.edit { it.remove(key(profileId)) }
    }

    private fun key(profileId: Long) = stringPreferencesKey("plan_instructions_$profileId")

    private fun encode(list: List<String>) = Json.encodeToString(SERIALIZER, list)

    private fun decode(raw: String?): List<String> =
        raw?.let { runCatching { Json.decodeFromString(SERIALIZER, it) }.getOrNull() } ?: emptyList()

    companion object {
        const val MAX_CHARS = 400
        const val MAX_COUNT = 12
        private val SERIALIZER = ListSerializer(String.serializer())
    }
}
