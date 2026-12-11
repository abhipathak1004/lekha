package app.lekha.core.notes

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NotesPromptTest {
    private val values = PromptValues("Planning", LocalDate.of(2026, 12, 8), 30, "Rahul")
    private val actions = PromptPresets.byId(PromptPresets.DEFAULT_ID)

    private fun prompts(transcript: String, partChars: Int = DEFAULT_PART_CHARS) =
        notesPrompts(renderInstructions(actions.instructions, values), transcript, partChars)

    @Test
    fun shortTranscriptsAreOnePrompt() {
        val prompt = prompts("kal tak share karna hai").single()
        assertTrue("\"Planning\" on 2026-12-08, 30 minutes" in prompt)
        assertTrue(prompt.endsWith("--- TRANSCRIPT ---\nkal tak share karna hai\n--- END ---"))
        assertFalse("Part 1" in prompt)
    }

    @Test
    fun longTranscriptsAreSplitWithoutLosingWords() {
        val words = (1..200).joinToString(" ") { "word$it" }
        val parts = prompts(words, partChars = 300)
        assertTrue(parts.size > 2)
        assertTrue("LEKHA-NOTES v1" in parts.first())
        assertTrue(parts.dropLast(1).all { it.endsWith("Reply only OK, more parts follow.") })
        assertTrue("That was the last part" in parts.last())
        val sent = parts.joinToString(" ") {
            it.substringAfter("--- TRANSCRIPT ---\n").substringBefore("\n--- END ---")
        }
        assertEquals(words, sent)
    }

    @Test
    fun everyPlaceholderIsFilledIn() {
        PromptPresets.all.forEach { style ->
            val text = renderInstructions(style.instructions, values)
            assertFalse(Regex("\\{[a-z_]+}").containsMatchIn(text), "${style.name} has an unfilled placeholder")
            assertTrue("LEKHA-NOTES v1" in text, style.name)
        }
        assertTrue("Rahul" in renderInstructions(actions.instructions, values))
    }

    @Test
    fun stylesAskForTasksOnlyWhenTheyProduceThem() {
        PromptPresets.all.forEach { style ->
            assertEquals(style.producesTasks, "## Action Items" in style.instructions, style.name)
        }
        assertEquals(PromptPresets.all.size, PromptPresets.all.map { it.id }.toSet().size)
        assertEquals(PromptPresets.DEFAULT_ID, PromptPresets.byId("missing").id)
    }

    @Test
    fun aDiscussionReplyReadsWithoutWarnings() {
        val notes = NotesParser().parse(
            """
            LEKHA-NOTES v1
            ## Summary
            The release moves to Friday.
            ## Topics
            - Release: QA needs two more days.
              - Risk of a slip
            - Budget: not discussed.
            ## Decisions
            - none
            ## Open Questions
            - Who signs off?
            """.trimIndent(),
            LocalDate.of(2026, 12, 8)
        )
        assertEquals(ParseQuality.FORMATTED, notes.quality)
        assertTrue(notes.actionItems.isEmpty())
        assertEquals(listOf("Summary", "Topics", "Open Questions"), notes.sections.map { it.title })
        assertEquals(
            "• Release: QA needs two more days.\n  • Risk of a slip\n• Budget: not discussed.",
            notes.sections[1].body
        )
    }

    @Test
    fun customSectionsAreKept() {
        val notes = NotesParser().parse(
            "LEKHA-NOTES v1\n## Done\n- Asha: tests\n## Blocked\n- Ravi: access\n## Action Items\n- [ ] Fix | owner: Me",
            LocalDate.of(2026, 12, 8)
        )
        assertEquals(listOf("Done", "Blocked"), notes.sections.map { it.title })
        assertEquals(1, notes.actionItems.size)
    }
}
