package app.lekha.core.diary

private val WORD = Regex("""[\p{L}\p{M}\p{N}]+""")
private val QUESTION_WORDS = setOf(
    "the", "and", "for", "was", "were", "what", "when", "who", "whom", "did", "does", "have", "has", "had", "with",
    "that", "this", "from", "about", "said", "say", "tell", "can", "you", "are", "how", "why", "which", "where",
    "should", "would", "could", "any", "our", "your", "his", "her", "their", "them", "they", "all", "not"
)

/** Words worth searching for in a free-form question, without little filler words. */
fun retrievalTerms(question: String): List<String> = WORD.findAll(question.lowercase())
    .map { it.value }
    .filter { it.length > 2 && it !in QUESTION_WORDS }
    .distinct()
    .toList()

/** A match query for the search index: every word has to be there, as a prefix. */
fun allWords(text: String): String? = WORD.findAll(text).map { it.value }.toList()
    .takeIf { it.isNotEmpty() }
    ?.joinToString(" ") { "\"$it\"*" }

/** A match query for any of the words, for finding material to answer a question from. */
fun anyWord(terms: List<String>): String? = terms.takeIf { it.isNotEmpty() }?.joinToString(" OR ") { "\"$it\"*" }

/** A piece of a transcript, note or journal that matched. */
data class Passage(val kind: String, val ref: String, val text: String)

/** The passages that mention the most distinct [terms], best first. */
fun rankPassages(passages: List<Passage>, terms: List<String>, limit: Int): List<Passage> {
    fun score(p: Passage): Int {
        val text = p.text.lowercase()
        return terms.count { it in text }
    }
    return passages.sortedByDescending(::score).filter { score(it) > 0 }.take(limit)
}
