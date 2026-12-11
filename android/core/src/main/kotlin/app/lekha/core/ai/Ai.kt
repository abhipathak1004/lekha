package app.lekha.core.ai

import org.json.JSONException
import org.json.JSONObject

/** Why a request for notes did not produce any. */
enum class AiFailure {
    BAD_KEY,
    BAD_REQUEST,
    UNKNOWN_MODEL,
    RATE_LIMITED,
    SERVER,
    NETWORK,
    NO_TEXT,
    REFUSED,
    BAD_ADDRESS
}

sealed interface AiResult {
    data class Success(val text: String) : AiResult

    /** [detail] is the service's own message, for showing to the user. Never log it. */
    data class Failure(val reason: AiFailure, val detail: String = "") : AiResult
}

internal fun jsonOrNull(body: String): JSONObject? = try {
    JSONObject(body)
} catch (_: JSONException) {
    null
}

/** Map an HTTP error to a reason, the same way for every provider. */
internal fun failureFor(status: Int, detail: String): AiFailure = when {
    status == 401 || status == 403 || "API key" in detail -> AiFailure.BAD_KEY
    status == 404 -> AiFailure.UNKNOWN_MODEL
    status == 429 -> AiFailure.RATE_LIMITED
    status >= 500 -> AiFailure.SERVER
    else -> AiFailure.BAD_REQUEST
}
