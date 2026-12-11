package app.lekha.core.notes

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NotesParserTest {
    /** A Tuesday. */
    private val meeting = LocalDate.of(2026, 12, 8)
    private val parser = NotesParser(listOf("Rahul", "राहुल"))

    private fun parse(text: String) = parser.parse(text, meeting)

    @Test
    fun readsAWellFormedReply() {
        val notes = parse(
            """
            LEKHA-NOTES v1
            ## Summary
            Release moves to Friday.
            ## Decisions
            - Move the release
            ## Action Items
            - [ ] Share the test plan | owner: Me | due: 2026-12-09
            - [x] Update the board | owner: Asha | due: none
            - [ ] Estimate infra | owner: unknown | due: Fri
            ## Open Questions
            - Who signs off?
            """.trimIndent()
        )
        assertEquals(ParseQuality.FORMATTED, notes.quality)
        assertEquals("Release moves to Friday.", notes.summary)
        assertEquals(listOf("Move the release"), notes.decisions)
        assertEquals(listOf("Who signs off?"), notes.openQuestions)
        assertEquals(
            ActionItem("Share the test plan", "Me", true, LocalDate.of(2026, 12, 9), null, false),
            notes.actionItems[0]
        )
        assertEquals(ActionItem("Update the board", "Asha", false, null, null, true), notes.actionItems[1])
        assertEquals(
            ActionItem("Estimate infra", null, false, LocalDate.of(2026, 12, 11), null, false),
            notes.actionItems[2]
        )
    }

    @Test
    fun recognisesAliasesInBothScripts() {
        val notes = parse(
            "LEKHA-NOTES v1\n## Action Items\n- [ ] a | owner: rahul\n- [ ] b | owner: राहुल\n- [ ] c | owner: मैं"
        )
        assertEquals(listOf(true, true, true), notes.actionItems.map { it.isMine })
    }

    @Test
    fun ignoresCommentaryAndStylingAroundTheBlock() {
        val notes = parse(
            """
            Sure! Here are your notes.
            ```
            **LEKHA-NOTES v1**
            ### Action Items:
            * [] **Send the deck** | due: by tomorrow | owner: Me
            1. Book a room
            ```
            Let me know if you need anything else.
            """.trimIndent()
        )
        assertEquals(ParseQuality.FORMATTED, notes.quality)
        assertEquals(listOf("Send the deck", "Book a room"), notes.actionItems.map { it.task })
        assertEquals(meeting.plusDays(1), notes.actionItems[0].due)
    }

    @Test
    fun keepsItemsGroupedUnderSubLabels() {
        val notes = parse(
            "LEKHA-NOTES v1\n## Action Items\n**For Asha:**\n- [ ] one\n### For me\n- [ ] two\n## Other\n- not an item"
        )
        assertEquals(listOf("one", "two"), notes.actionItems.map { it.task })
    }

    @Test
    fun fallsBackToAnActionHeading() {
        val notes = parse("Notes\n\nAction items:\n- Call the vendor\n- Send minutes\n\nSummary:\n- not an item")
        assertEquals(ParseQuality.LOOSE, notes.quality)
        assertEquals(listOf("Call the vendor", "Send minutes"), notes.actionItems.map { it.task })
    }

    @Test
    fun fallsBackToCheckboxLines() {
        val notes = parse("We talked.\n- a plain bullet\n- [ ] Fix the build")
        assertEquals(ParseQuality.LOOSE, notes.quality)
        assertEquals(listOf("Fix the build"), notes.actionItems.map { it.task })
    }

    @Test
    fun keepsTheTextWhenNothingParses() {
        val notes = parse("Nothing structured here.")
        assertEquals(ParseQuality.NONE, notes.quality)
        assertTrue(notes.actionItems.isEmpty())
        assertEquals("Nothing structured here.", notes.raw)
    }

    @Test
    fun treatsPlaceholdersAndEmptyListsAsEmpty() {
        val instructions = renderInstructions(
            PromptPresets.byId(PromptPresets.DEFAULT_ID).instructions,
            PromptValues("t", meeting, 5, "Me")
        )
        val prompt = notesPrompts(instructions, "hello").single()
        assertTrue(parse(prompt).actionItems.isEmpty(), "pasting the prompt back adds nothing")
        val notes = parse("LEKHA-NOTES v1\n## Decisions\n- None.\n## Action Items\n- ...")
        assertTrue(notes.decisions.isEmpty() && notes.actionItems.isEmpty())
    }

    @Test
    fun sentencesSayingThereIsNothingAreNotItems() {
        val notes = parse(
            """
            LEKHA-NOTES v1
            ## Decisions
            - No decisions were made.
            ## Action Items
            - None stated in the transcript.
            - [ ] No action items identified | owner: unknown | due: none
            - [ ] None | owner: unknown
            - There were no specific tasks assigned
            ## Open Questions
            - (None mentioned)
            """.trimIndent()
        )
        assertTrue(notes.actionItems.isEmpty(), notes.actionItems.toString())
        assertTrue(notes.decisions.isEmpty() && notes.openQuestions.isEmpty())
    }

    @Test
    fun realTasksThatSoundSimilarAreKept() {
        val notes = parse(
            "LEKHA-NOTES v1\n## Action Items\n- None of the servers restart, fix that\n" +
                "- No tasks should be left open | owner: Me"
        )
        assertEquals(2, notes.actionItems.size)
    }

    @Test
    fun readsDueDates() {
        fun due(text: String) = parseDue(text, meeting)
        assertEquals(meeting, due("today").date)
        assertEquals(meeting.plusDays(7), due("next week").date)
        assertEquals(meeting.plusDays(7), due("Tuesday").date)
        assertEquals(meeting.plusDays(3), due("by next Friday.").date)
        assertEquals(Due(null, null), due("none"))
        assertEquals(Due(null, "end of quarter"), due("end of quarter"))
        assertEquals(Due(null, "2026-13-40"), due("2026-13-40"))
        assertNull(due("unknown").date)
    }

    @Test
    fun matchesRepeatedTasks() {
        assertEquals(normalizeTask("Send the  deck."), normalizeTask(" send the deck "))
    }
}
