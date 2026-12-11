package app.lekha.core.diary

/** "heard=correct" lines, for words the speech model keeps getting wrong. */
fun parseFixes(text: String): List<Pair<String, String>> = text.lines().mapNotNull { line ->
    val (heard, right) = line.split('=', limit = 2).takeIf { it.size == 2 } ?: return@mapNotNull null
    heard.trim().takeIf { it.isNotEmpty() }?.let { it to right.trim() }
}

/** Replace each heard word or phrase, ignoring case, wherever it stands on its own. */
fun applyFixes(text: String, fixes: List<Pair<String, String>>): String = fixes.fold(text) { current, (heard, right) ->
    Regex("(?<![\\p{L}\\p{M}\\p{N}])" + Regex.escape(heard) + "(?![\\p{L}\\p{M}\\p{N}])", RegexOption.IGNORE_CASE)
        .replace(current) { right }
}
