package dev.krishnabuilds.fitness.ai

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI

/** How this phone reaches Claude. */
sealed interface AiCredentials {
    /** Through the household's Worker, with this phone's token. */
    data class Proxy(val baseUrl: String, val token: String) : AiCredentials

    /** Straight to the Claude API with the person's own key. */
    data class OwnKey(val apiKey: String, val model: AiModel) : AiCredentials
}

/**
 * Plain [HttpURLConnection]: no extra library for a handful of endpoints. Reads the
 * event stream line by line so a long week plan never times out, and so progress can
 * be shown while it's written. Both modes get the same Messages API event stream back:
 * the Worker passes Anthropic's stream through untouched.
 */
class HttpPlanClient(
    private val credentials: suspend () -> AiCredentials?,
    private val io: CoroutineDispatcher,
    private val schemas: ApiSchemas? = null,
    /** Own-key mode only: guards against a runaway loop spending the person's credit.
     *  Throws [AiException.RateLimited] when the phone's own limit is used up. */
    private val limiter: suspend () -> Unit = {},
) : PlanClient {

    private val json = Json { encodeDefaults = true }

    override suspend fun complete(endpoint: Endpoint, request: PlanRequest, onText: (String) -> Unit): String {
        val creds = credentials() ?: throw AiException.NotConfigured()
        if (creds is AiCredentials.OwnKey) limiter()
        return withContext(io) {
            val (conn, body) = when (creds) {
                is AiCredentials.Proxy -> open(creds, endpoint.path, "POST") to json.encodeToString(PlanRequest.serializer(), request)
                is AiCredentials.OwnKey -> {
                    val schema = schemas?.forEndpoint(endpoint) ?: throw AiException.Server("Own-key mode isn't available in this build.")
                    open(creds, "/v1/messages", "POST") to DirectApi.body(endpoint, request, creds.model, schema).toString()
                }
            }
            try {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
                conn.setRequestProperty("Accept", "text/event-stream")
                conn.outputStream.use { it.write(body.toByteArray()) }
                checkStatus(conn, creds)
                val parser = SseParser(onText)
                conn.inputStream.bufferedReader().useLines { lines ->
                    for (line in lines) {
                        currentCoroutineContext().ensureActive()
                        parser.feed(line)
                    }
                }
                parser.finish()
            } catch (e: IOException) {
                throw AiException.Network(e, creds is AiCredentials.OwnKey)
            } finally {
                conn.disconnect()
            }
        }
    }

    override suspend fun ping() {
        val creds = credentials() ?: throw AiException.NotConfigured()
        withContext(io) {
            // Own key: reading the model's details checks the key and the model's
            // availability without spending any tokens.
            val conn = when (creds) {
                is AiCredentials.Proxy -> open(creds, "/v1/ping", "GET")
                is AiCredentials.OwnKey -> open(creds, "/v1/models/${creds.model.id}", "GET")
            }
            try {
                checkStatus(conn, creds)
            } catch (e: IOException) {
                throw AiException.Network(e, creds is AiCredentials.OwnKey)
            } finally {
                conn.disconnect()
            }
        }
    }

    private fun open(creds: AiCredentials, path: String, method: String): HttpURLConnection {
        val base = when (creds) {
            is AiCredentials.Proxy -> creds.baseUrl
            is AiCredentials.OwnKey -> DirectApi.BASE_URL
        }
        val url = try {
            URI(base.trimEnd('/') + path).toURL()
        } catch (e: Exception) {
            throw AiException.Server("The proxy URL isn't valid. Check Settings → AI.")
        }
        if (url.protocol != "https") throw AiException.Server("The proxy URL must start with https://")
        return (url.openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = CONNECT_TIMEOUT_MS
            // The model can think for a while before the first text; the stream sends
            // pings meanwhile, so this only fires on a dead connection.
            readTimeout = READ_TIMEOUT_MS
            when (creds) {
                is AiCredentials.Proxy -> setRequestProperty("Authorization", "Bearer ${creds.token}")
                is AiCredentials.OwnKey -> {
                    setRequestProperty("x-api-key", creds.apiKey)
                    setRequestProperty("anthropic-version", DirectApi.VERSION)
                    if (creds.model.serverFallback) setRequestProperty("anthropic-beta", DirectApi.FALLBACK_BETA)
                }
            }
        }
    }

    private fun checkStatus(conn: HttpURLConnection, creds: AiCredentials) {
        val status = conn.responseCode
        if (status == HttpURLConnection.HTTP_OK) return
        val body = runCatching { conn.errorStream?.bufferedReader()?.use { it.readText() } }.getOrNull().orEmpty()
        val error = runCatching { json.parseToJsonElement(body).jsonObject["error"]?.jsonObject }.getOrNull()
        val message = error?.get("message")?.jsonPrimitive?.contentOrNull
        val retryAfter = conn.getHeaderField("Retry-After")?.toLongOrNull()
        throw when (creds) {
            is AiCredentials.Proxy -> when (status) {
                401 -> AiException.Unauthorized()
                429 -> AiException.RateLimited(retryAfter ?: 3600)
                else -> AiException.Server(message ?: "The AI proxy returned HTTP $status.")
            }
            is AiCredentials.OwnKey -> ownKeyError(status, error, message, retryAfter)
        }
    }

    /** The person's own account, so the API's own message is fine to show. */
    private fun ownKeyError(status: Int, error: JsonObject?, message: String?, retryAfter: Long?): AiException {
        val type = error?.get("type")?.jsonPrimitive?.contentOrNull
        return when {
            status == 401 -> AiException.BadKey()
            status == 403 -> AiException.Server("This API key isn't allowed to use Claude. Check its workspace in the Claude Console.")
            status == 404 -> AiException.Server("This key can't use the chosen model. Pick another model in Settings → AI.")
            status == 429 -> AiException.ApiBusy(retryAfter ?: 60)
            status == 529 || type == "overloaded_error" -> AiException.Server("Claude is busy right now. Try again in a minute.")
            message != null && "credit" in message.lowercase() -> AiException.Server("Your Anthropic account is out of credit. Add credit in the Claude Console, then try again.")
            else -> AiException.Server(message?.let { "Claude API: $it" } ?: "The Claude API returned HTTP $status.")
        }
    }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 15_000
        const val READ_TIMEOUT_MS = 180_000
    }
}
