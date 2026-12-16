package app.lekha.core

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DoublePressTest {
    @Test
    fun twoQuickPressesAreADoublePress() {
        val press = DoublePress(500)
        assertFalse(press.onPress(1_000))
        assertTrue(press.onPress(1_300))
    }

    @Test
    fun twoSlowPressesAreNot() {
        val press = DoublePress(500)
        assertFalse(press.onPress(1_000))
        assertFalse(press.onPress(1_600))
    }

    @Test
    fun threeQuickPressesAreOneDoublePressAndOneSingle() {
        val press = DoublePress(500)
        assertFalse(press.onPress(1_000))
        assertTrue(press.onPress(1_200))
        assertFalse(press.onPress(1_400))
        assertTrue(press.onPress(1_600))
    }
}
