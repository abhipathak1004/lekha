package app.lekha.core.ai

import org.json.JSONArray
import org.json.JSONObject

/** The Claude Messages API, called directly with the user's own key. */
object Anthropic {
    const val ENDPOINT = "https://api.anthropic.com/v1/messages"
    const val KEY_HEADER = "x-api-key"
    const val VERSION_HEADER = "anthropic-version"
    const val VERSION = "2023-06-01"
    const val DEFAULT_MODEL = "claude-haiku-5-5"

    /** Notes are short, so this is generous without risking a long wait. */
    private const val MAX_TOKENS = 8000

    fun requestBody(model: String, prompt: String): String = JSONObject()
        .put("model", model)
        .put("max_tokens", MAX_TOKENS)
        .put(
            "messages",
            JSONArray().put(JSONObject().put("role", "user").put("content", prompt))
        )
        .toString()

    fun parseResponse(status: Int, body: String): AiResult {
        val json = jsonOrNull(body)
        if (status !in 200..299) {
            val detail = json?.optJSONObject("error")?.optString("message").orEmpty()
            return AiResult.Failure(failureFor(status, detail), detail)
        }
        if (json?.optString("stop_reason") == "refusal") return AiResult.Failure(AiFailure.REFUSED)
        val blocks = json?.optJSONArray("content")
        val text = (0 until (blocks?.length() ?: 0))
            .mapNotNull { blocks?.optJSONObject(it) }
            .filter { it.optString("type") == "text" }
            .joinToString("") { it.optString("text") }
            .trim()
        return if (text.isEmpty()) AiResult.Failure(AiFailure.NO_TEXT) else AiResult.Success(text)
    }
}
