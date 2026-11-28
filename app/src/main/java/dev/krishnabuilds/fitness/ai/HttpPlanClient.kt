package dev.krishnabuilds.fitness.ai

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI

/** Where the proxy is and this phone's token. */
data class AiCredentials(val baseUrl: String, val token: String)

/**
 * Plain [HttpURLConnection]: no extra library for two endpoints. Reads the event
 * stream line by line so a long week plan never times out, and so progress can be
 * shown while it's written.
 */
class HttpPlanClient(
    private val credentials: suspend () -> AiCredentials?,
    private val io: CoroutineDispatcher,
) : PlanClient {

    private val json = Json { encodeDefaults = true }

    override suspend fun complete(endpoint: Endpoint, request: PlanRequest, onText: (String) -> Unit): String {
        val creds = credentials() ?: throw AiException.NotConfigured()
        return withContext(io) {
            val conn = open(creds, endpoint.path, "POST")
            try {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
                conn.setRequestProperty("Accept", "text/event-stream")
                conn.outputStream.use { it.write(json.encodeToString(PlanRequest.serializer(), request).toByteArray()) }
                checkStatus(conn)
                val parser = SseParser(onText)
                conn.inputStream.bufferedReader().useLines { lines ->
                    for (line in lines) {
                        currentCoroutineContext().ensureActive()
                        parser.feed(line)
                    }
                }
                parser.finish()
            } catch (e: IOException) {
                throw AiException.Network(e)
            } finally {
                conn.disconnect()
            }
        }
    }

    override suspend fun ping() {
        val creds = credentials() ?: throw AiException.NotConfigured()
        withContext(io) {
            val conn = open(creds, "/v1/ping", "GET")
            try {
                checkStatus(conn)
            } catch (e: IOException) {
                throw AiException.Network(e)
            } finally {
                conn.disconnect()
            }
        }
    }

    private fun open(creds: AiCredentials, path: String, method: String): HttpURLConnection {
        val url = try {
            URI(creds.baseUrl.trimEnd('/') + path).toURL()
        } catch (e: Exception) {
            throw AiException.Server("The proxy URL isn't valid. Check Profiles → AI.")
        }
        if (url.protocol != "https") throw AiException.Server("The proxy URL must start with https://")
        return (url.openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = CONNECT_TIMEOUT_MS
            // The model can think for a while before the first text; the stream sends
            // pings meanwhile, so this only fires on a dead connection.
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("Authorization", "Bearer ${creds.token}")
        }
    }

    private fun checkStatus(conn: HttpURLConnection) {
        val status = conn.responseCode
        if (status == HttpURLConnection.HTTP_OK) return
        val body = runCatching { conn.errorStream?.bufferedReader()?.use { it.readText() } }.getOrNull().orEmpty()
        val message = runCatching {
            json.parseToJsonElement(body).jsonObject["error"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
        }.getOrNull()
        throw when (status) {
            401 -> AiException.Unauthorized()
            429 -> AiException.RateLimited(conn.getHeaderField("Retry-After")?.toLongOrNull() ?: 3600)
            else -> AiException.Server(message ?: "The AI proxy returned HTTP $status.")
        }
    }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 15_000
        const val READ_TIMEOUT_MS = 180_000
    }
}
