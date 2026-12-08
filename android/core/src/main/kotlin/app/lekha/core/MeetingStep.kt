package app.lekha.core

/** The one thing worth doing next with a meeting. */
sealed interface MeetingStep {
    data object Transcribe : MeetingStep

    data object Transcribing : MeetingStep

    data object GetNotes : MeetingStep

    /** Notes are saved but hold no tasks. */
    data object ReadNotes : MeetingStep

    data class SeeTasks(val open: Int, val total: Int) : MeetingStep
}

fun meetingStep(
    transcribing: Boolean,
    hasTranscript: Boolean,
    hasNotes: Boolean,
    openTasks: Int,
    totalTasks: Int
): MeetingStep = when {
    transcribing -> MeetingStep.Transcribing
    totalTasks > 0 -> MeetingStep.SeeTasks(openTasks, totalTasks)
    hasNotes -> MeetingStep.ReadNotes
    hasTranscript -> MeetingStep.GetNotes
    else -> MeetingStep.Transcribe
}
