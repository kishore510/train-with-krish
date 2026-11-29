package dev.krishnabuilds.fitness.ai

import kotlinx.serialization.Serializable

/** Proxy endpoints. The proxy picks the model and the JSON schema for each; in
 *  own-key mode the phone does the same ([DirectApi], [ApiSchemas]). */
enum class Endpoint(val path: String) {
    MEAL_PLAN("/v1/plan/meals"),
    MEAL_ITEM("/v1/plan/meal-item"),
    NUTRITIONIST_SECTIONS("/v1/plan/nutritionist-sections"),
    NUTRITIONIST_DISHES("/v1/plan/nutritionist-dishes"),
    NUTRITIONIST_IMPORT("/v1/plan/nutritionist-import"),
    WORKOUT_PLAN("/v1/plan/workout"),
    WORKOUT_ITEM("/v1/plan/workout-item"),
    CHECK_IN("/v1/checkin"),
}

@Serializable
data class ChatMessage(val role: String, val content: String) {
    companion object {
        fun user(text: String) = ChatMessage("user", text)
        fun assistant(text: String) = ChatMessage("assistant", text)
    }
}

/** The body the proxy expects (see worker/src/request.ts). */
@Serializable
data class PlanRequest(val system: String, val messages: List<ChatMessage>)

/** Talks to the proxy. Implementations stream the answer and pass each text chunk to
 *  [onText] as it arrives, then return the whole text. */
interface PlanClient {
    suspend fun complete(endpoint: Endpoint, request: PlanRequest, onText: (String) -> Unit = {}): String

    /** Checks the URL and token without using any of the plan quota. */
    suspend fun ping()
}

/** Every way a call can fail, each with a message fit to show to the person. */
sealed class AiException(message: String) : Exception(message) {
    class NotConfigured : AiException("Set up AI first: Settings → AI.")
    class Unauthorized : AiException("The proxy didn't accept this phone's token. Check that its hash is in USER_TOKEN_HASHES.")
    class BadKey : AiException("Anthropic didn't accept this API key. Check it in Settings → AI.")
    class RateLimited(val retryAfterSec: Long) : AiException("Plan limit reached. Try again in ${(retryAfterSec + 59) / 60} min.")
    /** Your own key hit its account's rate limit. */
    class ApiBusy(val retryAfterSec: Long) : AiException("Your API key's rate limit was reached. Try again in ${(retryAfterSec + 59) / 60} min.")
    class Network(cause: Throwable? = null, direct: Boolean = false) :
        AiException(if (direct) "No connection to the Claude API. Check your internet and try again." else "No connection to the AI proxy. Check your internet and try again.") {
        init { if (cause != null) initCause(cause) }
    }
    class Server(message: String) : AiException(message)
    class Refused : AiException("Claude declined this request. Try different wording or settings.")
    class Truncated : AiException("The answer was cut off before it finished. Try again.")
}
