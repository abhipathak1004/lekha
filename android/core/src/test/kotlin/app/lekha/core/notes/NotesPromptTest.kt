package app.lekha.core.notes

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NotesPromptTest {
    private val date = LocalDate.of(2026, 12, 8)

    @Test
    fun shortTranscriptsAreOnePrompt() {
        val prompt = notesPrompts("Planning", date, 30, "kal tak share karna hai").single()
        assertTrue("\"Planning\" on 2026-12-08, 30 minutes" in prompt)
        assertTrue(prompt.endsWith("--- TRANSCRIPT ---\nkal tak share karna hai\n--- END ---"))
        assertFalse("Part 1" in prompt)
    }

    @Test
    fun longTranscriptsAreSplitWithoutLosingWords() {
        val words = (1..200).joinToString(" ") { "word$it" }
        val parts = notesPrompts("t", date, 90, words, partChars = 300)
        assertTrue(parts.size > 2)
        assertTrue("LEKHA-NOTES v1" in parts.first())
        assertTrue(parts.dropLast(1).all { it.endsWith("Reply only OK, more parts follow.") })
        assertTrue("That was the last part" in parts.last())
        val sent = parts.joinToString(" ") {
            it.substringAfter("--- TRANSCRIPT ---\n").substringBefore("\n--- END ---")
        }
        assertEquals(words, sent)
    }
}
