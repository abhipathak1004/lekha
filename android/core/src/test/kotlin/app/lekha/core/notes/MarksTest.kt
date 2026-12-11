package app.lekha.core.notes

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MarksTest {
    @Test
    fun clocksRoundTrip() {
        assertEquals("02:05", formatClock(125))
        assertEquals("1:02:03", formatClock(3723))
        assertEquals(125L, parseClock("02:05"))
        assertEquals(4503L, parseClock("75:03"))
        assertNull(parseClock("soon"))
        assertNull(parseClock("1:2:3"))
    }

    @Test
    fun aMarkBelongsToThePassageItFallsIn() {
        assertTrue(isMarked(24, 45, listOf(30)))
        assertFalse(isMarked(24, 45, listOf(45)))
        assertTrue(isMarked(45, null, listOf(100)))
        assertFalse(isMarked(0, 24, emptyList()))
    }

    @Test
    fun theInstructionListsMarksInOrder() {
        assertEquals("", marksInstruction(emptyList()))
        val text = marksInstruction(listOf(340, 133))
        assertTrue("02:13, 05:40" in text)
    }
}
