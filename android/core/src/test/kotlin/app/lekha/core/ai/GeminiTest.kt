package app.lekha.core.ai

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.json.JSONObject

class GeminiTest {
    @Test
    fun neverAsksGoogleToStoreTheRequest() {
        val body = JSONObject(Gemini.requestBody("some-model", "line one\n\"quoted\" कल"))
        assertEquals(false, body.getBoolean("store"))
        assertEquals("some-model", body.getString("model"))
        assertEquals("line one\n\"quoted\" कल", body.getString("input"))
    }

    @Test
    fun modelNamesCannotCarryAnythingElse() {
        assertTrue(Gemini.isValidModel(Gemini.DEFAULT_MODEL))
        assertFalse(Gemini.isValidModel(""))
        assertFalse(Gemini.isValidModel("a b"))
        assertFalse(Gemini.isValidModel("../x?key=1"))
    }

    @Test
    fun joinsTheModelOutputAndSkipsOtherSteps() {
        val body = """
            {"status": "completed", "steps": [
              {"type": "thought", "content": [{"type": "text", "text": "hmm"}]},
              {"type": "model_output", "content": [
                {"type": "text", "text": "LEKHA-NOTES v1\n"}, {"type": "text", "text": "## Summary"}]}
            ]}
        """
        assertEquals(AiResult.Success("LEKHA-NOTES v1\n## Summary"), Gemini.parseResponse(200, body))
    }

    @Test
    fun reportsFailures() {
        fun reason(status: Int, body: String) = (Gemini.parseResponse(status, body) as AiResult.Failure).reason
        assertEquals(AiFailure.BAD_KEY, reason(401, """{"error": {"code": "authentication", "message": "no"}}"""))
        assertEquals(AiFailure.BAD_KEY, reason(400, """{"error": {"message": "API key not valid."}}"""))
        assertEquals(AiFailure.UNKNOWN_MODEL, reason(404, "not json"))
        assertEquals(AiFailure.RATE_LIMITED, reason(429, "{}"))
        assertEquals(AiFailure.SERVER, reason(503, ""))
        assertEquals(AiFailure.BAD_REQUEST, reason(400, "{}"))
        assertEquals(AiFailure.NO_TEXT, reason(200, """{"steps": []}"""))
        assertEquals(AiFailure.NO_TEXT, reason(200, "<html>"))
    }
}
