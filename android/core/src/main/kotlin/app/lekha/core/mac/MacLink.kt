package app.lekha.core.mac

import org.json.JSONException
import org.json.JSONObject

/** Where the developer's own Mac listens. Only Tailscale names are accepted. */
data class MacAddress(val host: String, val port: Int) {
    /** Plain HTTP: the traffic already travels inside Tailscale's encrypted tunnel. */
    val baseUrl get() = "http://$host:$port"

    companion object {
        const val DEFAULT_PORT = 8787
        private val NAME = Regex("^[a-z0-9]([a-z0-9-]*[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)*\\.ts\\.net$")

        /** `my-mac.tail1234.ts.net` or `my-mac.tail1234.ts.net:8787`, or null if it is anything else. */
        fun parse(text: String): MacAddress? {
            val trimmed = text.trim().lowercase().removeSuffix("/")
            val host = trimmed.substringBefore(':')
            val port = if (':' in trimmed) trimmed.substringAfter(':').toIntOrNull() else DEFAULT_PORT
            if (port == null || port !in 1..65535 || !NAME.matches(host)) return null
            return MacAddress(host, port)
        }
    }
}

/** One finished recording as the Mac reports it. */
data class MacResult(
    val id: String,
    val title: String,
    val done: Boolean,
    val error: String,
    val finished: Double,
    val transcript: String,
    val notesText: String
)

/** What `GET /v1/results` returned. [now] is the Mac's clock, to ask for newer results next time. */
data class MacResults(val now: Double, val results: List<MacResult>)

object MacLink {
    /** The states a recording goes through on the Mac, and what the phone adds before them. */
    val ON_MAC = setOf("queued", "transcribing", "transcribed", "writing")

    /** Null if the reply is not what the server sends. */
    fun parseResults(body: String): MacResults? = try {
        val root = JSONObject(body)
        val list = root.getJSONArray("results")
        MacResults(
            root.getDouble("now"),
            (0 until list.length()).map {
                val item = list.getJSONObject(it)
                MacResult(
                    id = item.getString("id"),
                    title = item.optString("title"),
                    done = item.getString("status") == "done",
                    error = item.optString("error"),
                    finished = item.getDouble("finished"),
                    transcript = item.optString("transcript"),
                    notesText = item.optString("notes_text")
                )
            }
        )
    } catch (_: JSONException) {
        null
    }

    /** The server's state of one recording, or null. */
    fun parseStatus(body: String): String? = try {
        JSONObject(body).getString("status")
    } catch (_: JSONException) {
        null
    }

    /** A recording's id on the Mac is its file name without the extension. */
    fun isValidId(id: String) = Regex("^[0-9A-Za-z_-]{1,64}$").matches(id)
}
