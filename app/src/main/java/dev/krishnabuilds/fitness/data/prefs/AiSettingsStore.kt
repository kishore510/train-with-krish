package dev.krishnabuilds.fitness.data.prefs

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.krishnabuilds.fitness.BuildConfig
import dev.krishnabuilds.fitness.ai.AiCredentials
import dev.krishnabuilds.fitness.ai.AiException
import dev.krishnabuilds.fitness.ai.AiModel
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/** How plans reach Claude. */
enum class AiMode { PROXY, OWN_KEY }

/** What Settings → AI shows. The token and the key never leave [AiSettingsStore]. */
data class AiConfig(
    val mode: AiMode = AiMode.PROXY,
    val proxyUrl: String = "",
    /** SHA-256 hex of the token: safe to show and to paste into USER_TOKEN_HASHES. */
    val tokenHash: String? = null,
    /** The last 4 characters of the saved API key, to recognise it; null when none. */
    val keyHint: String? = null,
    val model: AiModel = AiModel.DEFAULT,
) {
    val hasToken: Boolean get() = tokenHash != null
    val hasKey: Boolean get() = keyHint != null
    val ready: Boolean get() = when (mode) {
        AiMode.PROXY -> hasToken && proxyUrl.startsWith("https://")
        AiMode.OWN_KEY -> hasKey
    }
}

/** Encrypts small secrets at rest. The real one uses a key in the Android Keystore,
 *  which never leaves the phone's secure hardware. */
interface TokenCipher {
    fun encrypt(plain: String): String
    fun decrypt(stored: String): String?
}

class KeystoreTokenCipher @Inject constructor() : TokenCipher {
    private fun key(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).apply {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
        }.generateKey()
    }

    override fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key()) }
        val out = cipher.iv + cipher.doFinal(plain.toByteArray())
        return Base64.encodeToString(out, Base64.NO_WRAP)
    }

    override fun decrypt(stored: String): String? = runCatching {
        val bytes = Base64.decode(stored, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, IV_BYTES))
        }
        String(cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES))
    }.getOrNull()

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "ai_proxy_token"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
    }
}

@Singleton
class AiSettingsStore @Inject constructor(
    private val store: DataStore<Preferences>,
    private val cipher: TokenCipher,
) {
    val config: Flow<AiConfig> = store.data.map { p ->
        AiConfig(
            mode = p[MODE]?.let { m -> AiMode.entries.firstOrNull { it.name == m } } ?: AiMode.PROXY,
            proxyUrl = p[PROXY_URL]?.takeIf { it.isNotBlank() } ?: BuildConfig.AI_PROXY_URL,
            tokenHash = p[TOKEN_HASH].takeIf { p[TOKEN] != null },
            keyHint = p[KEY_HINT].takeIf { p[KEY] != null },
            model = AiModel.fromId(p[MODEL]),
        )
    }

    suspend fun credentials(): AiCredentials? {
        val p = store.data.first()
        return when (p[MODE]) {
            AiMode.OWN_KEY.name -> p[KEY]?.let(cipher::decrypt)?.let { AiCredentials.OwnKey(it, AiModel.fromId(p[MODEL])) }
            else -> {
                val url = p[PROXY_URL]?.takeIf { it.isNotBlank() } ?: BuildConfig.AI_PROXY_URL
                val token = p[TOKEN]?.let(cipher::decrypt) ?: return null
                if (url.isBlank()) null else AiCredentials.Proxy(url, token)
            }
        }
    }

    /** The proxy's URL and this phone's token, whatever the mode: for joining and invites. */
    suspend fun proxyCredentials(): AiCredentials.Proxy? {
        val p = store.data.first()
        val url = p[PROXY_URL]?.takeIf { it.isNotBlank() } ?: BuildConfig.AI_PROXY_URL
        val token = p[TOKEN]?.let(cipher::decrypt) ?: return null
        return if (url.isBlank()) null else AiCredentials.Proxy(url, token)
    }

    suspend fun setMode(mode: AiMode) {
        store.edit { it[MODE] = mode.name }
    }

    suspend fun setModel(model: AiModel) {
        store.edit { it[MODEL] = model.id }
    }

    /** Saves the person's own Claude API key, encrypted, and switches to own-key mode. */
    suspend fun setApiKey(key: String) {
        val clean = key.trim()
        require(KEY_PATTERN.matches(clean)) { "That doesn't look like a Claude API key. It starts with sk-ant-." }
        store.edit {
            it[KEY] = cipher.encrypt(clean)
            it[KEY_HINT] = clean.takeLast(4)
            it[MODE] = AiMode.OWN_KEY.name
        }
    }

    suspend fun clearApiKey() {
        store.edit {
            it.remove(KEY)
            it.remove(KEY_HINT)
        }
    }

    /** Own-key mode only: a fixed hourly and daily window, like the Worker's, so a bug
     *  or a stuck retry loop can't run up the person's bill. */
    val limiter: suspend () -> Unit = { takeRequest(System.currentTimeMillis()) }

    internal suspend fun takeRequest(nowMs: Long) {
        var retryAfter = 0L
        store.edit { p ->
            val hour = nowMs / HOUR_MS
            val day = nowMs / DAY_MS
            val perHour = if (p[LIMIT_HOUR] == hour) p[COUNT_HOUR] ?: 0 else 0
            val perDay = if (p[LIMIT_DAY] == day) p[COUNT_DAY] ?: 0 else 0
            retryAfter = when {
                perDay >= LIMIT_PER_DAY -> ((day + 1) * DAY_MS - nowMs) / 1000
                perHour >= LIMIT_PER_HOUR -> ((hour + 1) * HOUR_MS - nowMs) / 1000
                else -> 0
            }
            if (retryAfter == 0L) {
                p[LIMIT_HOUR] = hour
                p[COUNT_HOUR] = perHour + 1
                p[LIMIT_DAY] = day
                p[COUNT_DAY] = perDay + 1
            }
        }
        if (retryAfter > 0) throw AiException.RateLimited(retryAfter)
    }

    suspend fun setProxyUrl(url: String) {
        store.edit { it[PROXY_URL] = url.trim().trimEnd('/') }
    }

    /** Makes a fresh random token for this phone and returns its hash. */
    suspend fun createToken(): String = setToken(newToken())

    /** For moving an existing token to a new phone. Returns its hash. */
    suspend fun setToken(token: String): String {
        val clean = token.trim()
        require(TOKEN_PATTERN.matches(clean)) { "A token is 32–128 letters, digits, - or _." }
        val hash = sha256Hex(clean)
        store.edit {
            it[TOKEN] = cipher.encrypt(clean)
            it[TOKEN_HASH] = hash
        }
        return hash
    }

    suspend fun clearToken() {
        store.edit {
            it.remove(TOKEN)
            it.remove(TOKEN_HASH)
        }
    }

    companion object {
        private val PROXY_URL = stringPreferencesKey("ai_proxy_url")
        private val TOKEN = stringPreferencesKey("ai_token_encrypted")
        private val TOKEN_HASH = stringPreferencesKey("ai_token_sha256")
        private val MODE = stringPreferencesKey("ai_mode")
        private val KEY = stringPreferencesKey("ai_api_key_encrypted")
        private val KEY_HINT = stringPreferencesKey("ai_api_key_hint")
        private val MODEL = stringPreferencesKey("ai_model")
        private val LIMIT_HOUR = longPreferencesKey("ai_limit_hour")
        private val COUNT_HOUR = intPreferencesKey("ai_limit_hour_count")
        private val LIMIT_DAY = longPreferencesKey("ai_limit_day")
        private val COUNT_DAY = intPreferencesKey("ai_limit_day_count")

        /** Same as the Worker's defaults (worker/wrangler.toml). */
        const val LIMIT_PER_HOUR = 30
        const val LIMIT_PER_DAY = 150
        private const val HOUR_MS = 3_600_000L
        private const val DAY_MS = 86_400_000L

        /** Claude API keys look like sk-ant-api03-…; checked loosely so a new format still fits. */
        val KEY_PATTERN = Regex("^sk-ant-[A-Za-z0-9_-]{20,200}$")

        /** Same rule as the Worker (worker/src/auth.ts). */
        val TOKEN_PATTERN = Regex("^[A-Za-z0-9_-]{32,128}$")

        /** 32 random bytes, URL-safe base64 without padding: 43 characters. */
        fun newToken(random: SecureRandom = SecureRandom()): String {
            val bytes = ByteArray(32).also(random::nextBytes)
            return java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        }

        fun sha256Hex(text: String): String =
            MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
    }
}
