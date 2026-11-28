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

/** What Settings → AI shows. The token itself never leaves [AiSettingsStore]. */
data class AiConfig(
    val proxyUrl: String = "",
    /** SHA-256 hex of the token: safe to show and to paste into USER_TOKEN_HASHES. */
    val tokenHash: String? = null,
) {
    val hasToken: Boolean get() = tokenHash != null
    val ready: Boolean get() = hasToken && proxyUrl.startsWith("https://")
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
            proxyUrl = p[PROXY_URL]?.takeIf { it.isNotBlank() } ?: BuildConfig.AI_PROXY_URL,
            tokenHash = p[TOKEN_HASH].takeIf { p[TOKEN] != null },
        )
    }

    suspend fun credentials(): AiCredentials? {
        val p = store.data.first()
        val url = p[PROXY_URL]?.takeIf { it.isNotBlank() } ?: BuildConfig.AI_PROXY_URL
        val token = p[TOKEN]?.let(cipher::decrypt) ?: return null
        return if (url.isBlank()) null else AiCredentials(url, token)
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
