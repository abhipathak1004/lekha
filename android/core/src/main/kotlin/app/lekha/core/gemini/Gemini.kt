package app.lekha.core.gemini

import org.json.JSONException
import org.json.JSONObject

/** Why a request for notes did not produce any. */
enum class GeminiFailure {
    BAD_KEY,
    BAD_REQUEST,
    UNKNOWN_MODEL,
    RATE_LIMITED,
    SERVER,
    NETWORK,
    NO_TEXT
}

sealed interface GeminiResult {
    data class Success(val text: String) : GeminiResult

    /** [detail] is Google's own message, for showing to the user. Never log it. */
    data class Failure(val reason: GeminiFailure, val detail: String = "") : GeminiResult
}

/**
 * The Gemini Interactions API, the one request this app makes over the network.
 *
 * `store` is always false: the API otherwise keeps requests and responses on
 * Google's side.
 */
object Gemini {
    const val ENDPOINT = "https://generativelanguage.googleapis.com/v1beta/interactions"
    const val KEY_HEADER = "x-goog-api-key"
    const val DEFAULT_MODEL = "gemini-3.5-flash-lite"

    private val MODEL_NAME = Regex("[A-Za-z0-9._-]{1,100}")

    fun isValidModel(name: String): Boolean = MODEL_NAME.matches(name)

    fun requestBody(model: String, prompt: String): String = JSONObject()
        .put("model", model)
        .put("input", prompt)
        .put("store", false)
        .toString()

    fun parseResponse(status: Int, body: String): GeminiResult {
        val json = try {
            JSONObject(body)
        } catch (_: JSONException) {
            null
        }
        if (status !in 200..299) {
            val detail = json?.optJSONObject("error")?.optString("message").orEmpty()
            return GeminiResult.Failure(reason(status, detail), detail)
        }
        val text = json?.let(::outputText).orEmpty().trim()
        return if (text.isEmpty()) GeminiResult.Failure(GeminiFailure.NO_TEXT) else GeminiResult.Success(text)
    }

    private fun reason(status: Int, detail: String) = when {
        status == 401 || status == 403 || "API key" in detail -> GeminiFailure.BAD_KEY
        status == 404 -> GeminiFailure.UNKNOWN_MODEL
        status == 429 -> GeminiFailure.RATE_LIMITED
        status >= 500 -> GeminiFailure.SERVER
        else -> GeminiFailure.BAD_REQUEST
    }

    /** The text of every `model_output` step. */
    private fun outputText(json: JSONObject): String {
        val steps = json.optJSONArray("steps") ?: return ""
        return (0 until steps.length())
            .mapNotNull { steps.optJSONObject(it) }
            .filter { it.optString("type") == "model_output" }
            .flatMap { step ->
                val content = step.optJSONArray("content") ?: return@flatMap emptyList()
                (0 until content.length())
                    .mapNotNull { content.optJSONObject(it) }
                    .filter { it.optString("type") == "text" }
                    .map { it.optString("text") }
            }
            .joinToString("")
    }
}
