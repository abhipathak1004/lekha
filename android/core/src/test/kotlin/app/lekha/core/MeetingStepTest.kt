package app.lekha.core

import kotlin.test.Test
import kotlin.test.assertEquals

class MeetingStepTest {
    private fun step(
        transcribing: Boolean = false,
        transcript: Boolean = false,
        notes: Boolean = false,
        open: Int = 0,
        total: Int = 0
    ) = meetingStep(transcribing, transcript, notes, open, total)

    @Test
    fun movesFromRecordingToTasks() {
        assertEquals(MeetingStep.Transcribe, step())
        assertEquals(MeetingStep.Transcribing, step(transcribing = true))
        assertEquals(MeetingStep.GetNotes, step(transcript = true))
        assertEquals(MeetingStep.ReadNotes, step(transcript = true, notes = true))
        assertEquals(MeetingStep.SeeTasks(1, 3), step(transcript = true, notes = true, open = 1, total = 3))
    }

    @Test
    fun transcribingAgainTakesPrecedence() {
        assertEquals(MeetingStep.Transcribing, step(transcribing = true, notes = true, total = 2))
    }
}
