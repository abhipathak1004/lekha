package app.lekha

import app.lekha.core.gemini.Gemini
import app.lekha.core.gemini.GeminiFailure
import app.lekha.core.gemini.GeminiResult
import java.io.IOException
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val CONNECT_MILLIS = 15_000
private const val READ_MILLIS = 180_000

/**
 * The only network code in the app. It sends transcript text, never audio, when
 * the user asks for notes. Nothing about the request or reply is logged.
 */
suspend fun requestNotes(key: String, model: String, prompt: String): GeminiResult = withContext(Dispatchers.IO) {
    if (!Gemini.isValidModel(model)) return@withContext GeminiResult.Failure(GeminiFailure.UNKNOWN_MODEL)
    try {
        val connection = URL(Gemini.ENDPOINT).openConnection() as HttpsURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = CONNECT_MILLIS
            connection.readTimeout = READ_MILLIS
            // A redirect must not carry the key somewhere else.
            connection.instanceFollowRedirects = false
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.setRequestProperty(Gemini.KEY_HEADER, key)
            connection.outputStream.use { it.write(Gemini.requestBody(model, prompt).toByteArray()) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            Gemini.parseResponse(status, body)
        } finally {
            connection.disconnect()
        }
    } catch (_: IOException) {
        GeminiResult.Failure(GeminiFailure.NETWORK)
    } catch (_: IllegalArgumentException) {
        // A key with characters that cannot go in a header.
        GeminiResult.Failure(GeminiFailure.BAD_KEY)
    }
}
