package app.lekha.core.notes

import java.time.LocalDate

/** A way of asking for notes: instructions for the assistant, and what comes back. */
data class PromptStyle(
    val id: String,
    val name: String,
    /** May use {title}, {date}, {minutes} and {my_name}. The transcript is added separately. */
    val instructions: String,
    /** Whether replies hold action items to review and add to the to-do list. */
    val producesTasks: Boolean,
    val builtIn: Boolean = false
)

data class PromptValues(val title: String, val date: LocalDate, val minutes: Long, val myName: String)

fun renderInstructions(template: String, values: PromptValues): String = template
    .replace("{title}", values.title)
    .replace("{date}", values.date.toString())
    .replace("{minutes}", values.minutes.toString())
    .replace("{my_name}", values.myName.ifBlank { "me" })

private const val INTRO = """You are my meeting-notes assistant. Meeting: "{title}" on {date}, {minutes} minutes.
The transcript comes from one microphone and has no speaker labels. It may be in
Hindi, English or Hinglish. Write the notes in English."""

private const val TAIL = """Do not invent facts. If a section has nothing, write "none"."""

private const val TASK_LINE = "- [ ] <task> | owner: <name, or Me> | due: <YYYY-MM-DD or none>"

private const val TASK_RULES = """Name an owner only if the transcript makes it clear. Mine are the tasks for {my_name}.
If an owner or date isn't stated, write "unknown" / "none"."""

/** The styles that come with the app. Editing one stores a copy; resetting removes it. */
object PromptPresets {
    const val DEFAULT_ID = "actions"
    const val DISCUSSION_ID = "discussion"

    val all: List<PromptStyle> = listOf(
        style(
            DISCUSSION_ID,
            "What was discussed",
            false,
            """
            $INTRO

            I only want to know what was discussed. Do not list action items.

            Reply EXACTLY in this format:
            LEKHA-NOTES v1
            ## Summary
            (3 to 5 lines)
            ## Topics
            - <topic>: <what was said, in one or two lines>
            ## Decisions
            - ...
            ## Open Questions
            - ...
            $TAIL
            """
        ),
        style(
            DEFAULT_ID,
            "Action items",
            true,
            """
            $INTRO

            Reply EXACTLY in this format:
            LEKHA-NOTES v1
            ## Summary
            (5 lines max)
            ## Decisions
            - ...
            ## Action Items
            $TASK_LINE
            ## Open Questions
            - ...
            $TASK_RULES
            $TAIL
            """
        ),
        style(
            "standup",
            "Stand-up",
            true,
            """
            $INTRO

            This is a stand-up. For each person who spoke, say what they did, what they
            will do and what blocks them.

            Reply EXACTLY in this format:
            LEKHA-NOTES v1
            ## Summary
            (2 lines max)
            ## Done
            - <who>: ...
            ## Doing
            - <who>: ...
            ## Blocked
            - <who>: ...
            ## Action Items
            $TASK_LINE
            $TASK_RULES
            $TAIL
            """
        ),
        style(
            "one-on-one",
            "1:1",
            true,
            """
            $INTRO

            This is a one-to-one conversation.

            Reply EXACTLY in this format:
            LEKHA-NOTES v1
            ## Summary
            (4 lines max)
            ## Topics
            - ...
            ## Feedback
            - ...
            ## Action Items
            $TASK_LINE
            $TASK_RULES
            $TAIL
            """
        ),
        style(
            "client-call",
            "Client call",
            true,
            """
            $INTRO

            This is a call with a client or customer.

            Reply EXACTLY in this format:
            LEKHA-NOTES v1
            ## Summary
            (4 lines max)
            ## What they asked for
            - ...
            ## What we committed to
            - ...
            ## Risks and concerns
            - ...
            ## Action Items
            $TASK_LINE
            $TASK_RULES
            $TAIL
            """
        ),
        style(
            "braindump",
            "Brain dump",
            true,
            """
            This is not a meeting. It is me talking through what is on my mind, out loud, in no
            particular order. It may be in Hindi, English or Hinglish. Write in English.
            Meeting: "{title}" on {date}, {minutes} minutes.

            Turn it into a short list of things to do, and keep anything that is only a thought.

            Reply EXACTLY in this format:
            LEKHA-NOTES v1
            ## Summary
            (3 lines max, in my own words)
            ## Action Items
            $TASK_LINE
            ## Things on my mind
            - ...
            Every action item is mine unless I clearly name someone else. Keep each task small and
            concrete. If a date is not stated, write "none". Do not invent facts.
            """
        ),
        style(
            "plain",
            "Plain-language recap",
            false,
            """
            $INTRO

            Explain what happened in this meeting in plain language, as if telling a
            friend who missed it. No jargon, no lists longer than five points.

            Reply EXACTLY in this format:
            LEKHA-NOTES v1
            ## Summary
            (3 sentences)
            ## The main points
            - ...
            ## Still unclear
            - ...
            $TAIL
            """
        )
    )

    fun byId(id: String?): PromptStyle = all.firstOrNull { it.id == id } ?: all.first { it.id == DEFAULT_ID }

    private fun style(id: String, name: String, tasks: Boolean, text: String) =
        PromptStyle(id, name, text.trimIndent().trim(), tasks, builtIn = true)
}
