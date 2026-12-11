package app.lekha.core.local

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LocalNotesTest {
    private val words = { text: String -> text.split(' ', '\n').count { it.isNotEmpty() } }

    @Test
    fun `a short transcript is one part`() {
        val parts = LocalNotes.parts("[00:00] hello there\n[00:10] bye", words)
        assertEquals(1, parts.size)
        assertTrue("bye" in parts[0])
    }

    @Test
    fun `a long transcript is cut at lines and loses nothing`() {
        val lines = (1..400).map { "[00:%02d] ${"word ".repeat(20).trim()} $it".format(it % 60) }
        val parts = LocalNotes.parts(lines.joinToString("\n"), words)
        assertTrue(parts.size > 1)
        assertTrue(parts.all { words(it) <= LocalNotes.PART_TOKENS })
        assertEquals(lines, parts.flatMap { it.lines() })
    }

    @Test
    fun `one huge line is still cut`() {
        val parts = LocalNotes.parts("x".repeat(30_000), { it.length / 3 + 1 })
        assertTrue(parts.size > 1)
    }

    @Test
    fun `an empty transcript still gives one empty part`() {
        assertEquals(listOf(""), LocalNotes.parts("  ", words))
    }

    @Test
    fun `chat format switches thinking off`() {
        val prompt = LocalNotes.chat("hi")
        assertTrue(prompt.startsWith("<|im_start|>user\nhi<|im_end|>"))
        assertTrue(prompt.endsWith("<think>\n\n</think>\n\n"))
    }

    @Test
    fun `final prompt says when the text is condensed`() {
        assertTrue("condensed" in LocalNotes.notesPrompt("Write notes.", "a", condensed = true))
        assertTrue("condensed" !in LocalNotes.notesPrompt("Write notes.", "a", condensed = false))
    }

    @Test
    fun `clean removes a thinking block`() {
        assertEquals("answer", LocalNotes.clean("<think>\nhmm\n</think>\n\nanswer"))
        assertEquals("plain", LocalNotes.clean("  plain "))
    }

    @Test
    fun `join numbers the parts`() {
        assertEquals("Part 1:\na\n\nPart 2:\nb", LocalNotes.join(listOf("a", " b ")))
    }
}
