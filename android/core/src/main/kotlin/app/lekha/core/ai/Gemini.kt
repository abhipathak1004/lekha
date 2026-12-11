package app.lekha.core.ai

import org.json.JSONObject

/**
 * The Gemini Interactions API.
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

    fun parseResponse(status: Int, body: String): AiResult {
        val json = jsonOrNull(body)
        if (status !in 200..299) {
            val detail = json?.optJSONObject("error")?.optString("message").orEmpty()
            return AiResult.Failure(failureFor(status, detail), detail)
        }
        val text = json?.let(::outputText).orEmpty().trim()
        return if (text.isEmpty()) AiResult.Failure(AiFailure.NO_TEXT) else AiResult.Success(text)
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
