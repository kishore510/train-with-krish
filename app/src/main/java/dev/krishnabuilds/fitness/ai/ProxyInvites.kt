package dev.krishnabuilds.fitness.ai

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI

/** A link like `https://fitness-ai-proxy.you.workers.dev/join/AB2C-D3EF-GH4J`: the proxy and the code. */
data class InviteLink(val baseUrl: String, val code: String) {
    companion object {
        private val LINK = Regex("""(https://[A-Za-z0-9.-]+(?::\d+)?)/join/([A-Za-z0-9]{4}-?[A-Za-z0-9]{4}-?[A-Za-z0-9]{4})""")
        private val CODE = Regex("""^\s*([A-Za-z0-9]{4}-?[A-Za-z0-9]{4}-?[A-Za-z0-9]{4})\s*$""")

        /** Finds an invite anywhere in [text] (a pasted chat message is fine). A bare code
         *  works when this phone already knows the proxy ([knownUrl]). */
        fun parse(text: String, knownUrl: String? = null): InviteLink? {
            LINK.find(text)?.let { return InviteLink(it.groupValues[1], it.groupValues[2].uppercase()) }
            val code = CODE.find(text)?.groupValues?.get(1) ?: return null
            return knownUrl?.takeIf { it.startsWith("https://") }?.let { InviteLink(it.trimEnd('/'), code.uppercase()) }
        }
    }
}

@Serializable
data class PendingInvite(val id: String, val label: String, val createdAt: Long, val expiresAt: Long)

@Serializable
data class Member(val id: String, val label: String, val joinedAt: Long)

@Serializable
data class InviteList(val invites: List<PendingInvite> = emptyList(), val members: List<Member> = emptyList())

@Serializable
data class NewInvite(val code: String, val id: String, val link: String, val expiresAt: Long)

class InviteNotFound : AiException("This invite has been used or has expired. Ask for a new one.")

/**
 * The proxy's invite endpoints (worker/src/invites.ts). Joining needs only this phone's
 * token; managing invites needs a phone listed in the Worker's ADMIN_TOKEN_HASHES.
 */
class ProxyInviteClient(
    private val credentials: suspend () -> AiCredentials?,
    private val io: CoroutineDispatcher,
) {
    private val json = Json { ignoreUnknownKeys = true }

    /** Uses up the invite and adds this phone to the proxy's members. */
    suspend fun redeem(code: String) {
        call("POST", "/v1/redeem", """{"code":${json.encodeToString(String.serializer(), code)}}""")
    }

    /** Whether this phone may make invites. */
    suspend fun isAdmin(): Boolean =
        runCatching { json.parseToJsonElement(call("GET", "/v1/ping")).jsonObject["admin"]?.jsonPrimitive?.boolean }.getOrNull() ?: false

    suspend fun list(): InviteList = json.decodeFromString(InviteList.serializer(), call("GET", "/v1/admin/invites"))

    suspend fun create(label: String): NewInvite =
        json.decodeFromString(NewInvite.serializer(), call("POST", "/v1/admin/invites", """{"label":${json.encodeToString(String.serializer(), label)}}"""))

    suspend fun cancel(id: String) {
        call("DELETE", "/v1/admin/invites/$id")
    }

    suspend fun remove(id: String) {
        call("DELETE", "/v1/admin/members/$id")
    }

    private suspend fun call(method: String, path: String, body: String? = null): String {
        val creds = credentials() as? AiCredentials.Proxy ?: throw AiException.NotConfigured()
        return withContext(io) {
            val url = runCatching { URI(creds.baseUrl.trimEnd('/') + path).toURL() }.getOrNull()
                ?.takeIf { it.protocol == "https" } ?: throw AiException.Server("The proxy URL isn't valid.")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("Authorization", "Bearer ${creds.token}")
                setRequestProperty("Accept", "application/json")
            }
            try {
                if (body != null) {
                    conn.doOutput = true
                    conn.setRequestProperty("Content-Type", "application/json")
                    conn.outputStream.use { it.write(body.toByteArray()) }
                }
                val status = conn.responseCode
                if (status == HttpURLConnection.HTTP_OK) return@withContext conn.inputStream.bufferedReader().use { it.readText() }
                val text = runCatching { conn.errorStream?.bufferedReader()?.use { it.readText() } }.getOrNull().orEmpty()
                val message = runCatching {
                    json.parseToJsonElement(text).jsonObject["error"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
                }.getOrNull()
                throw when (status) {
                    401 -> AiException.Unauthorized()
                    403 -> AiException.Server("Only the proxy's owner can manage invites.")
                    404 -> if (path == "/v1/redeem") InviteNotFound() else AiException.Server("This proxy doesn't know invites yet. Its owner needs to update it.")
                    429 -> AiException.RateLimited(conn.getHeaderField("Retry-After")?.toLongOrNull() ?: 3600)
                    else -> AiException.Server(message ?: "The proxy returned HTTP $status.")
                }
            } catch (e: IOException) {
                throw AiException.Network(e)
            } finally {
                conn.disconnect()
            }
        }
    }
}
