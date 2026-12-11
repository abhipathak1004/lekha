package app.lekha

import app.lekha.core.ai.AiFailure
import app.lekha.core.ai.AiResult
import app.lekha.core.ai.Anthropic
import app.lekha.core.ai.Gemini
import app.lekha.core.ai.OpenAiCompatible
import java.io.IOException
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val CONNECT_MILLIS = 15_000
private const val READ_MILLIS = 180_000

private class Call(val url: String, val headers: Map<String, String>, val body: String)

/**
 * The only network code in the app. It sends transcript text, never audio, to the
 * service the user chose, after they confirmed. Nothing about the request or reply
 * is logged.
 */
suspend fun requestNotes(settings: Settings, provider: Provider, prompt: String): AiResult =
    withContext(Dispatchers.IO) {
        val key = settings.apiKey(provider) ?: return@withContext AiResult.Failure(AiFailure.BAD_KEY)
        val model = settings.model(provider)
        if (!settings.isValidModel(provider, model)) return@withContext AiResult.Failure(AiFailure.UNKNOWN_MODEL)

        val call = when (provider) {
            Provider.GEMINI -> Call(
                Gemini.ENDPOINT,
                mapOf(Gemini.KEY_HEADER to key),
                Gemini.requestBody(model, prompt)
            )

            Provider.CLAUDE -> Call(
                Anthropic.ENDPOINT,
                mapOf(Anthropic.KEY_HEADER to key, Anthropic.VERSION_HEADER to Anthropic.VERSION),
                Anthropic.requestBody(model, prompt)
            )

            Provider.OPENAI -> Call(
                OpenAiCompatible.endpoint(settings.openAiAddress)
                    ?: return@withContext AiResult.Failure(AiFailure.BAD_ADDRESS),
                mapOf("Authorization" to "Bearer $key"),
                OpenAiCompatible.requestBody(model, prompt)
            )
        }

        try {
            val (status, body) = post(call)
            when (provider) {
                Provider.GEMINI -> Gemini.parseResponse(status, body)
                Provider.CLAUDE -> Anthropic.parseResponse(status, body)
                Provider.OPENAI -> OpenAiCompatible.parseResponse(status, body)
            }
        } catch (_: IOException) {
            AiResult.Failure(AiFailure.NETWORK)
        } catch (_: IllegalArgumentException) {
            // A key with characters that cannot go in a header.
            AiResult.Failure(AiFailure.BAD_KEY)
        }
    }

private fun post(call: Call): Pair<Int, String> {
    val connection = URL(call.url).openConnection() as HttpsURLConnection
    try {
        connection.requestMethod = "POST"
        connection.connectTimeout = CONNECT_MILLIS
        connection.readTimeout = READ_MILLIS
        // A redirect must not carry the key somewhere else.
        connection.instanceFollowRedirects = false
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        call.headers.forEach { (name, value) -> connection.setRequestProperty(name, value) }
        connection.outputStream.use { it.write(call.body.toByteArray()) }
        val status = connection.responseCode
        val stream = if (status in 200..299) connection.inputStream else connection.errorStream
        return status to stream?.bufferedReader()?.use { it.readText() }.orEmpty()
    } finally {
        connection.disconnect()
    }
}
