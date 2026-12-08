package app.lekha.core.notes

import java.time.LocalDate

/** Characters of transcript per part, kept conservative for paste limits. */
const val DEFAULT_PART_CHARS = 12_000

/**
 * The text sent to an assistant, either by copy and paste or through the API.
 * A long transcript comes back as several parts, to be sent in order.
 */
fun notesPrompts(
    title: String,
    date: LocalDate,
    durationMinutes: Long,
    transcript: String,
    partChars: Int = DEFAULT_PART_CHARS
): List<String> {
    val instructions = """
        You are my meeting-notes assistant. Meeting: "$title" on $date, $durationMinutes minutes.
        The transcript comes from one microphone and has no speaker labels. It may be in
        Hindi, English or Hinglish. Write the notes in English.

        Reply EXACTLY in this format:
        LEKHA-NOTES v1
        ## Summary
        (5 lines max)
        ## Decisions
        - ...
        ## Action Items
        - [ ] <task> | owner: <name, or Me> | due: <YYYY-MM-DD or none>
        ## Open Questions
        - ...
        Do not invent facts. Name an owner only if the transcript makes it clear.
        If an owner or date isn't stated, write "unknown" / "none".
    """.trimIndent()

    val chunks = split(transcript.trim(), partChars)
    if (chunks.size == 1) return listOf("$instructions\n--- TRANSCRIPT ---\n${chunks[0]}\n--- END ---")

    return chunks.mapIndexed { index, chunk ->
        val number = "Part ${index + 1}/${chunks.size}"
        val body = "$number\n--- TRANSCRIPT ---\n$chunk\n--- END ---"
        val head = if (index == 0) "$instructions\n\n" else ""
        val tail = if (index == chunks.lastIndex) {
            "That was the last part. Now write the notes in the format above for the whole meeting."
        } else {
            "Reply only OK, more parts follow."
        }
        "$head$body\n$tail"
    }
}

/** Split at line breaks, or at spaces, or as a last resort mid-word. */
private fun split(text: String, limit: Int): List<String> {
    require(limit > 0)
    val chunks = mutableListOf<String>()
    var rest = text
    while (rest.length > limit) {
        var cut = rest.lastIndexOf('\n', limit)
        if (cut <= 0) cut = rest.lastIndexOf(' ', limit)
        if (cut <= 0) cut = limit
        chunks.add(rest.substring(0, cut).trimEnd())
        rest = rest.substring(cut).trimStart()
    }
    chunks.add(rest)
    return chunks
}
