package app.lekha.core.ai

import java.net.URI
import java.net.URISyntaxException
import org.json.JSONArray
import org.json.JSONObject

/**
 * Chat completions as served by OpenAI and by many others (OpenRouter, Groq and
 * more). The user enters the address, so it is checked before anything is sent.
 */
object OpenAiCompatible {
    const val DEFAULT_BASE_URL = "https://api.openai.com/v1"
    private const val PATH = "/chat/completions"

    /** The full address to post to, or `null` if [baseUrl] is not a safe HTTPS address. */
    fun endpoint(baseUrl: String): String? {
        val uri = parse(baseUrl) ?: return null
        val path = uri.path.orEmpty().trimEnd('/')
        return "https://${uri.rawAuthority}${if (path.endsWith(PATH)) path else path + PATH}"
    }

    private val MODEL_NAME = Regex("[A-Za-z0-9._:/-]{1,100}")

    fun isValidModel(name: String): Boolean = MODEL_NAME.matches(name)

    /** The host that will receive the transcript, for the confirmation. */
    fun host(baseUrl: String): String? = parse(baseUrl)?.host

    private fun parse(baseUrl: String): URI? {
        val uri = try {
            URI(baseUrl.trim())
        } catch (_: URISyntaxException) {
            return null
        }
        val valid = uri.scheme.equals("https", ignoreCase = true) &&
            !uri.host.isNullOrBlank() &&
            uri.userInfo == null &&
            uri.rawQuery == null &&
            uri.rawFragment == null
        return uri.takeIf { valid }
    }

    fun requestBody(model: String, prompt: String): String = JSONObject()
        .put("model", model)
        .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", prompt)))
        .toString()

    fun parseResponse(status: Int, body: String): AiResult {
        val json = jsonOrNull(body)
        if (status !in 200..299) {
            val detail = json?.optJSONObject("error")?.optString("message").orEmpty()
            return AiResult.Failure(failureFor(status, detail), detail)
        }
        val message = json?.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")
        val text = message?.optString("content").orEmpty().trim()
        return if (text.isEmpty()) AiResult.Failure(AiFailure.NO_TEXT) else AiResult.Success(text)
    }
}
