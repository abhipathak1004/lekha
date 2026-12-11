package app.lekha.core.diary

private val LEADING = Regex("""^\s*(?:[-*•]+|\d+[.)])\s*""")

/** The steps in a reply, one per line, without bullets or numbers. At most [limit]. */
fun parseSteps(reply: String, limit: Int = 6): List<String> = reply.lines()
    .map { it.replace(LEADING, "").replace("**", "").trim() }
    .filter { it.length > 2 && !it.endsWith(":") }
    .take(limit)

fun stepsPrompt(task: String): String = """
    I find it hard to start this task: "$task"
    Break it into 3 to 5 very small steps. Each step must take under ten minutes. The first step
    must be so easy that it feels silly not to do it. Write one step per line, with no numbers,
    no bullets and no extra text. Write in plain English.
""".trimIndent()
