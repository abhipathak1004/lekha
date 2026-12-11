package app.lekha.core.notes

import java.time.LocalDate

/** One action item as read from the notes, before the user has reviewed it. */
data class ActionItem(
    val task: String,
    /** `null` when no owner was given. */
    val owner: String?,
    val isMine: Boolean,
    val due: LocalDate?,
    /** What the notes said about the date, kept for review when [due] is `null`. */
    val dueText: String?,
    val done: Boolean
)

enum class ParseQuality {
    /** The reply followed the LEKHA-NOTES format. */
    FORMATTED,

    /** Action items were found without the expected format. */
    LOOSE,

    /** Nothing recognised: keep the text and let the user add items. */
    NONE
}

/** One heading of the reply and what is under it, other than the action items. */
data class NotesSection(val title: String, val body: String)

data class ParsedNotes(
    val summary: String,
    val decisions: List<String>,
    val actionItems: List<ActionItem>,
    val openQuestions: List<String>,
    /** Every other section in the order written, for showing the notes whatever their shape. */
    val sections: List<NotesSection>,
    val quality: ParseQuality,
    /** The pasted text, stored unchanged so nothing is lost. */
    val raw: String
)

/** The form used to match the same task across two pastes. */
fun normalizeTask(task: String): String =
    task.lowercase().trim().trimEnd('.', '।').split(Regex("\\s+")).joinToString(" ")
