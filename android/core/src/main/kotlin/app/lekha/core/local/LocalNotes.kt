package app.lekha.core.local

import app.lekha.core.notes.split

/**
 * Plan for writing notes with a small model that runs on the phone. It cannot read a long
 * meeting in one go, so each part is boiled down first and the notes are written from those.
 */
object LocalNotes {
    /** Tokens of transcript the model reads at once; the rest of its window holds the answer. */
    const val PART_TOKENS = 3_600

    /** The most tokens the model may write for the final notes. */
    const val REPLY_TOKENS = 900

    /**
     * The most it may write for one part. Writing is the slow half on a phone (about 7 tokens
     * a second), and the final step only needs the facts.
     */
    const val PART_REPLY_TOKENS = 450

    /** Qwen's chat format, with thinking switched off so the reply is only the answer. */
    fun chat(message: String): String =
        "<|im_start|>user\n$message<|im_end|>\n<|im_start|>assistant\n<think>\n\n</think>\n\n"

    /**
     * Cut [transcript] at line breaks into parts of at most [PART_TOKENS] tokens as counted
     * by [tokens]. A single line longer than that is cut by characters.
     */
    fun parts(transcript: String, tokens: (String) -> Int): List<String> {
        val parts = mutableListOf<String>()
        val current = StringBuilder()
        var used = 0
        fun flush() {
            if (current.isNotEmpty()) parts.add(current.toString().trimEnd())
            current.clear()
            used = 0
        }
        for (line in transcript.trim().lines().flatMap { shorten(it, tokens) }) {
            val cost = tokens(line) + 1
            if (used + cost > PART_TOKENS) flush()
            current.append(line).append('\n')
            used += cost
        }
        flush()
        return parts.ifEmpty { listOf("") }
    }

    private fun shorten(line: String, tokens: (String) -> Int): List<String> {
        if (tokens(line) <= PART_TOKENS) return listOf(line)
        // Roughly three characters a token is the worst case for Hindi in Devanagari.
        return split(line, PART_TOKENS * 2)
    }

    /** Ask for the facts of one part, in plain bullets, for the final step to read. */
    fun partPrompt(index: Int, total: Int, text: String): String = chat(
        """
        |This is part $index of $total of a meeting transcript. It may mix English, Hindi and Hinglish.
        |Write at most 10 short English bullet points, under 20 words each, of what matters in this
        |part: what was discussed, decisions made, tasks with who must do them and any date said,
        |and questions left open.
        |Keep names and dates exactly as said. Do not invent anything. No introduction.
        |--- TRANSCRIPT ---
        |$text
        |--- END ---
        """.trimMargin()
    )

    /**
     * The final step. [instructions] are the style's own, so the reply has the format the
     * rest of the app reads. For a short meeting [text] is the transcript itself.
     */
    fun notesPrompt(instructions: String, text: String, condensed: Boolean): String {
        val label = if (condensed) {
            "The text below is condensed notes of the meeting, in order, not the words spoken."
        } else {
            ""
        }
        return chat("$instructions\n$label\n--- TRANSCRIPT ---\n$text\n--- END ---".replace("\n\n\n", "\n\n"))
    }

    /** Condensed notes of every part, joined in order. */
    fun join(notes: List<String>): String =
        notes.mapIndexed { index, text -> "Part ${index + 1}:\n${text.trim()}" }.joinToString("\n\n")

    /** Qwen can still wrap its answer in an empty thinking block; remove it. */
    fun clean(reply: String): String = reply.replace(Regex("(?s)<think>.*?</think>"), "").trim()
}
