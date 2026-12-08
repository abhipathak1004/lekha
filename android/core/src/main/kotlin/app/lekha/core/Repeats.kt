package app.lekha.core

private const val LONGEST_PHRASE = 8
private const val ALLOWED_REPEATS = 4

/**
 * Collapse a runaway loop, where a speech model repeats a word or phrase over and
 * over. Ordinary repetition such as "okay okay" or "we are we are" is kept.
 */
fun collapseRepeats(text: String): String {
    val words = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
    val kept = mutableListOf<String>()
    var i = 0
    while (i < words.size) {
        var skipped = false
        for (size in 1..LONGEST_PHRASE) {
            var count = 1
            while (matches(words, i, i + count * size, size)) count++
            if (count > ALLOWED_REPEATS) {
                kept.addAll(words.subList(i, i + size))
                i += count * size
                skipped = true
                break
            }
        }
        if (!skipped) kept.add(words[i++])
    }
    return kept.joinToString(" ")
}

private fun matches(words: List<String>, first: Int, second: Int, size: Int): Boolean =
    second + size <= words.size && (0 until size).all { words[first + it] == words[second + it] }
