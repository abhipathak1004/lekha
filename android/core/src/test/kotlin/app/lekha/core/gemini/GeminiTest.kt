package app.lekha.core.gemini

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
        assertEquals(GeminiResult.Success("LEKHA-NOTES v1\n## Summary"), Gemini.parseResponse(200, body))
    }

    @Test
    fun reportsFailures() {
        fun reason(status: Int, body: String) = (Gemini.parseResponse(status, body) as GeminiResult.Failure).reason
        assertEquals(GeminiFailure.BAD_KEY, reason(401, """{"error": {"code": "authentication", "message": "no"}}"""))
        assertEquals(GeminiFailure.BAD_KEY, reason(400, """{"error": {"message": "API key not valid."}}"""))
        assertEquals(GeminiFailure.UNKNOWN_MODEL, reason(404, "not json"))
        assertEquals(GeminiFailure.RATE_LIMITED, reason(429, "{}"))
        assertEquals(GeminiFailure.SERVER, reason(503, ""))
        assertEquals(GeminiFailure.BAD_REQUEST, reason(400, "{}"))
        assertEquals(GeminiFailure.NO_TEXT, reason(200, """{"steps": []}"""))
        assertEquals(GeminiFailure.NO_TEXT, reason(200, "<html>"))
    }
}
