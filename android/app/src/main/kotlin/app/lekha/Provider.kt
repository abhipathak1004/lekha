package app.lekha

import app.lekha.core.ai.Anthropic
import app.lekha.core.ai.Gemini

/** The services that can write notes from a transcript, each with the user's own key. */
enum class Provider(val id: String, val label: String, val defaultModel: String) {
    GEMINI("gemini", "Gemini", Gemini.DEFAULT_MODEL),
    CLAUDE("claude", "Claude", Anthropic.DEFAULT_MODEL),
    OPENAI("openai", "OpenAI-compatible", "")
}
