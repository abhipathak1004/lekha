package app.lekha.core

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RecordingModeTest {
    @Test
    fun remembersByIdAndFallsBackToOnlineCall() {
        RecordingMode.entries.forEach { assertEquals(it, RecordingMode.fromId(it.id)) }
        assertEquals(RecordingMode.ONLINE_CALL, RecordingMode.fromId(null))
        assertEquals(RecordingMode.ONLINE_CALL, RecordingMode.fromId("nonsense"))
    }

    @Test
    fun onlineCallTurnsTheNoiseSuppressionOff() {
        val mode = RecordingMode.ONLINE_CALL
        assertFalse(mode.noiseSuppression)
        assertFalse(mode.autoGain)
        assertFalse(mode.echoCancellation)
        assertEquals(MicInput.UNPROCESSED, mode.inputs.first())
    }

    @Test
    fun justMeKeepsTheCleaningAndRoomHasTheMostGain() {
        assertTrue(RecordingMode.JUST_ME.noiseSuppression)
        assertEquals(0f, RecordingMode.JUST_ME.gainDb)
        assertTrue(RecordingMode.ROOM.gainDb > RecordingMode.ONLINE_CALL.gainDb)
    }

    @Test
    fun everyModeHasAFallbackInput() {
        RecordingMode.entries.forEach { assertTrue(it.inputs.isNotEmpty()) }
    }

    @Test
    fun gainDoublesAtSixDecibelsAndClipsInsteadOfWrapping() {
        val samples = shortArrayOf(1000, -1000, 30000, -30000, 5)
        Gain.apply(samples, 4, 6.0206f)
        assertContentEquals(shortArrayOf(2000, -2000, Short.MAX_VALUE, Short.MIN_VALUE, 5), samples)
    }

    @Test
    fun noGainLeavesSamplesAlone() {
        val samples = shortArrayOf(1, 2, 3)
        Gain.apply(samples, 3, 0f)
        assertContentEquals(shortArrayOf(1, 2, 3), samples)
    }
}
