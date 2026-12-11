package app.lekha.core.notes

import java.time.LocalDate

/** Characters of transcript per part, kept conservative for paste limits. */
const val DEFAULT_PART_CHARS = 12_000

/**
 * The text sent to an assistant, either by copy and paste or through an API.
 * [instructions] come from a [PromptStyle] through [renderInstructions]. A long
 * transcript comes back as several parts, to be sent in order.
 */
fun notesPrompts(instructions: String, transcript: String, partChars: Int = DEFAULT_PART_CHARS): List<String> {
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
internal fun split(text: String, limit: Int): List<String> {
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
