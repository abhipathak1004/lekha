package app.lekha

import android.content.Context
import app.lekha.core.ai.AiResult
import app.lekha.core.diary.Passage
import app.lekha.core.diary.anyWord
import app.lekha.core.diary.rankPassages
import app.lekha.core.diary.retrievalTerms
import app.lekha.core.diary.stepsPrompt
import app.lekha.core.notes.formatClock
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One piece of your own writing, with where it came from, offered to the assistant. */
data class Excerpt(val label: String, val text: String)

private val SHORT_DAY = DateTimeFormatter.ofPattern("d MMM")
private const val CANDIDATES = 80
private const val EXCERPTS = 10
private const val MAX_EXCERPT_CHARS = 700

/** Answers from your own meetings, and small helpers that use a service you set up. */
object Assistant {
    /** The passages most likely to answer [question]. Reads only the local search index. */
    suspend fun excerpts(context: Context, question: String): List<Excerpt> = withContext(Dispatchers.IO) {
        SearchIndex.refreshIfNeeded(context)
        val terms = retrievalTerms(question)
        val match = anyWord(terms) ?: return@withContext emptyList()
        val found = Database.get(context).passages(match, CANDIDATES)
        rankPassages(found, terms, EXCERPTS).map { Excerpt(label(it), it.text.take(MAX_EXCERPT_CHARS)) }
    }

    private fun label(passage: Passage): String = when (passage.kind) {
        "transcript" -> {
            val id = passage.ref.substringBefore('|')
            val seconds = passage.ref.substringAfter('|').toLongOrNull() ?: 0
            "meeting of ${day(id)}, at ${formatClock(seconds)}"
        }

        "notes" -> "notes of the meeting of ${day(passage.ref)}"

        "journal" -> "journal, ${day(passage.ref)}"

        else -> "a task"
    }

    private fun day(id: String): String = try {
        LocalDate.parse(id.take(10)).format(SHORT_DAY)
    } catch (_: java.time.DateTimeException) {
        id
    }

    fun answerPrompt(question: String, excerpts: List<Excerpt>): String = buildString {
        appendLine("Answer my question using only the excerpts below, which come from my own meeting")
        appendLine("recordings and notes. Some are in Hindi or Hinglish. Name the excerpt you used, like [2].")
        appendLine("If the excerpts do not answer it, say so plainly. Keep the answer short.")
        appendLine()
        appendLine("Question: $question")
        appendLine()
        appendLine("Excerpts:")
        excerpts.forEachIndexed { index, e -> appendLine("[${index + 1}] (${e.label}) ${e.text}") }
    }

    /** Ask the chosen service. Only the question and the excerpts are sent. */
    suspend fun ask(settings: Settings, provider: Provider, question: String, excerpts: List<Excerpt>): AiResult =
        requestNotes(settings, provider, answerPrompt(question, excerpts))

    /** Ask for small first steps for one task. Only the task text is sent. */
    suspend fun steps(settings: Settings, provider: Provider, task: String): AiResult =
        requestNotes(settings, provider, stepsPrompt(task))
}
