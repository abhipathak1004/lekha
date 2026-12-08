package app.lekha.core

import kotlin.test.Test
import kotlin.test.assertEquals

class RepeatsTest {
    @Test
    fun collapsesRunawayLoops() {
        assertEquals("अब आप", collapseRepeats("अब " + "आप ".repeat(50)))
        assertEquals("start good bye end", collapseRepeats("start " + "good bye ".repeat(9) + "end"))
    }

    @Test
    fun keepsOrdinaryRepetition() {
        val speech = "okay okay we are we are we are good thank you thank you"
        assertEquals(speech, collapseRepeats(speech))
    }
}
