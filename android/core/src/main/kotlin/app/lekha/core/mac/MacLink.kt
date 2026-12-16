package app.lekha.core.mac

import org.json.JSONException
import org.json.JSONObject

/** Where the developer's own Mac listens: a Tailscale name, or an address on the home network. */
data class MacAddress(val host: String, val port: Int) {
    /** Plain HTTP: the traffic already travels inside Tailscale's encrypted tunnel. */
    val baseUrl get() = "http://$host:$port"

    companion object {
        const val DEFAULT_PORT = 8787
        private val NAME = Regex("^[a-z0-9]([a-z0-9-]*[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)*\\.ts\\.net$")

        private val PRIVATE_V4 = Regex(
            "^(10\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}|192\\.168\\.\\d{1,3}\\.\\d{1,3}|172\\.(1[6-9]|2\\d|3[01])\\.\\d{1,3}\\.\\d{1,3})$"
        )
        private val LOCAL_NAME = Regex("^[a-z0-9]([a-z0-9-]*[a-z0-9])?\\.local$")

        /** An address on the home network: a private IPv4 number (10.x, 172.16-31.x, 192.168.x) or a
         *  `name.local`, with an optional port. A public address is refused, because it would go
         *  over plain HTTP. */
        fun parseLocal(text: String): MacAddress? {
            val trimmed = text.trim().lowercase().removeSuffix("/")
            val host = trimmed.substringBefore(':')
            val port = if (':' in trimmed) trimmed.substringAfter(':').toIntOrNull() else DEFAULT_PORT
            if (port == null || port !in 1..65535) return null
            val octetsOk = host.split('.').all { it.toIntOrNull()?.let { n -> n in 0..255 } ?: true }
            if (!(PRIVATE_V4.matches(host) && octetsOk) && !LOCAL_NAME.matches(host)) return null
            return MacAddress(host, port)
        }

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

    /** What the Mac must answer to a nonce to show it knows the token (HMAC-SHA256, lower-case hex). */
    fun proof(token: String, nonce: String): String {
        val mac = javax.crypto.Mac.getInstance("HmacSHA256")
        mac.init(javax.crypto.spec.SecretKeySpec(token.toByteArray(), "HmacSHA256"))
        return mac.doFinal(nonce.toByteArray()).joinToString("") { "%02x".format(it) }
    }

    /** True only if [body] is the Mac's answer to [nonce] under [token]. */
    fun verifyHello(body: String, token: String, nonce: String): Boolean {
        val given = try {
            JSONObject(body).getString("proof")
        } catch (_: JSONException) {
            return false
        }
        return java.security.MessageDigest.isEqual(given.toByteArray(), proof(token, nonce).toByteArray())
    }

    /** A recording's id on the Mac is its file name without the extension. */
    fun isValidId(id: String) = Regex("^[0-9A-Za-z_-]{1,64}$").matches(id)
}
