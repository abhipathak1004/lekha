package app.lekha.core.ai

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.json.JSONObject

class ProvidersTest {
    private fun failure(result: AiResult) = (result as AiResult.Failure).reason

    @Test
    fun claudeRequestIsAPlainMessage() {
        val body = JSONObject(Anthropic.requestBody("claude-haiku-5-5", "kal tak \"share\" karna"))
        assertEquals("claude-haiku-5-5", body.getString("model"))
        assertTrue(body.getInt("max_tokens") > 0)
        val message = body.getJSONArray("messages").getJSONObject(0)
        assertEquals("user", message.getString("role"))
        assertEquals("kal tak \"share\" karna", message.getString("content"))
        assertTrue(!body.has("temperature") && !body.has("system"))
    }

    @Test
    fun claudeReplyJoinsTextBlocksOnly() {
        val body = """{"content": [{"type": "thinking", "thinking": "hm"},
            {"type": "text", "text": "LEKHA-NOTES v1\n"}, {"type": "text", "text": "## Summary"}],
            "stop_reason": "end_turn"}"""
        assertEquals(AiResult.Success("LEKHA-NOTES v1\n## Summary"), Anthropic.parseResponse(200, body))
    }

    @Test
    fun claudeFailures() {
        val auth = """{"type": "error", "error": {"type": "authentication_error", "message": "invalid x-api-key"}}"""
        assertEquals(AiFailure.BAD_KEY, failure(Anthropic.parseResponse(401, auth)))
        assertEquals(AiFailure.UNKNOWN_MODEL, failure(Anthropic.parseResponse(404, "{}")))
        assertEquals(
            AiFailure.SERVER,
            failure(Anthropic.parseResponse(529, """{"error": {"message": "Overloaded"}}"""))
        )
        assertEquals(
            AiFailure.REFUSED,
            failure(Anthropic.parseResponse(200, """{"stop_reason": "refusal", "content": []}"""))
        )
        assertEquals(AiFailure.NO_TEXT, failure(Anthropic.parseResponse(200, """{"content": []}""")))
    }

    @Test
    fun openAiRequestAndReply() {
        val body = JSONObject(OpenAiCompatible.requestBody("some-model", "hello"))
        assertEquals("some-model", body.getString("model"))
        assertEquals("hello", body.getJSONArray("messages").getJSONObject(0).getString("content"))
        val reply = """{"choices": [{"message": {"role": "assistant", "content": " notes "}}]}"""
        assertEquals(AiResult.Success("notes"), OpenAiCompatible.parseResponse(200, reply))
        assertEquals(
            AiFailure.BAD_KEY,
            failure(OpenAiCompatible.parseResponse(401, """{"error": {"message": "Incorrect API key"}}"""))
        )
        assertEquals(AiFailure.NO_TEXT, failure(OpenAiCompatible.parseResponse(200, """{"choices": []}""")))
    }

    @Test
    fun routerStyleModelNamesAreAllowed() {
        assertTrue(OpenAiCompatible.isValidModel("meta-llama/llama-3.3-70b-instruct:free"))
        assertTrue(!OpenAiCompatible.isValidModel("a b") && !OpenAiCompatible.isValidModel(""))
    }

    @Test
    fun onlySafeHttpsAddressesAreAccepted() {
        assertEquals(
            "https://api.openai.com/v1/chat/completions",
            OpenAiCompatible.endpoint("https://api.openai.com/v1")
        )
        assertEquals("https://example.org/v1/chat/completions", OpenAiCompatible.endpoint(" https://example.org/v1/ "))
        assertEquals(
            "https://example.org/v1/chat/completions",
            OpenAiCompatible.endpoint("https://example.org/v1/chat/completions")
        )
        assertEquals("https://example.org:8443/chat/completions", OpenAiCompatible.endpoint("https://example.org:8443"))
        assertEquals("example.org", OpenAiCompatible.host("https://example.org/v1"))
        listOf(
            "http://example.org/v1",
            "https://user:pass@example.org/v1",
            "https://example.org/v1?key=1",
            "https://example.org/v1#x",
            "ftp://example.org",
            "example.org",
            "",
            "https://"
        ).forEach { assertNull(OpenAiCompatible.endpoint(it), it) }
    }
}
