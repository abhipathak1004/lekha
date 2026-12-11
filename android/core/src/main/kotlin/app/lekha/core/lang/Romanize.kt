package app.lekha.core.lang

import java.text.Normalizer

private val WORDS: Map<String, String> = mapOf(
    "है" to "hai", "हैं" to "hain", "था" to "tha", "थी" to "thi", "थे" to "the", "हो" to "ho", "हूँ" to "hoon",
    "नहीं" to "nahi", "क्या" to "kya", "कि" to "ki", "की" to "ki", "के" to "ke", "का" to "ka", "को" to "ko",
    "में" to "mein", "से" to "se", "पर" to "par", "और" to "aur", "ये" to "ye", "वो" to "woh", "तो" to "toh",
    "भी" to "bhi", "हम" to "hum", "मैं" to "main", "आप" to "aap", "तुम" to "tum", "कल" to "kal", "आज" to "aaj",
    "अब" to "ab", "फिर" to "phir", "लेकिन" to "lekin", "क्योंकि" to "kyunki", "बहुत" to "bahut",
    "थोड़ा" to "thoda", "ठीक" to "theek", "सब" to "sab", "कुछ" to "kuch", "कोई" to "koi", "कैसे" to "kaise",
    "कहाँ" to "kahan", "कब" to "kab", "कौन" to "kaun", "क्यों" to "kyon", "हाँ" to "haan", "जी" to "ji",
    "मेरा" to "mera", "मेरी" to "meri", "तेरा" to "tera", "उसका" to "uska", "इसका" to "iska", "यह" to "yeh",
    "वह" to "woh", "एक" to "ek", "दो" to "do", "तीन" to "teen", "हमें" to "humein", "मुझे" to "mujhe",
    "करना" to "karna", "करो" to "karo", "करें" to "karein", "होगा" to "hoga", "होगी" to "hogi", "रहा" to "raha",
    "रही" to "rahi", "रहे" to "rahe", "चाहिए" to "chahiye", "सकता" to "sakta", "सकती" to "sakti",
    "टेस्ट" to "test", "प्लान" to "plan", "शेयर" to "share", "मीटिंग" to "meeting", "रिलीज़" to "release",
    "रिलीज" to "release", "प्रोजेक्ट" to "project", "टीम" to "team", "क्लाइंट" to "client"
).mapKeys { Normalizer.normalize(it.key, Normalizer.Form.NFC) }

private val CONSONANTS = mapOf(
    'क' to "k", 'ख' to "kh", 'ग' to "g", 'घ' to "gh", 'ङ' to "n", 'च' to "ch", 'छ' to "chh", 'ज' to "j",
    'झ' to "jh", 'ञ' to "n", 'ट' to "t", 'ठ' to "th", 'ड' to "d", 'ढ' to "dh", 'ण' to "n", 'त' to "t",
    'थ' to "th", 'द' to "d", 'ध' to "dh", 'न' to "n", 'प' to "p", 'फ' to "ph", 'ब' to "b", 'भ' to "bh",
    'म' to "m", 'य' to "y", 'र' to "r", 'ल' to "l", 'व' to "v", 'श' to "sh", 'ष' to "sh", 'स' to "s",
    'ह' to "h", 'ळ' to "l"
)

/** Letters that change when a dot (nukta) is written below them. */
private val WITH_NUKTA = mapOf('क' to "q", 'ख' to "kh", 'ग' to "g", 'ज' to "z", 'ड' to "r", 'ढ' to "rh", 'फ' to "f")

private val VOWELS = mapOf(
    'अ' to "a", 'आ' to "a", 'इ' to "i", 'ई' to "i", 'उ' to "u", 'ऊ' to "u", 'ऋ' to "ri", 'ए' to "e",
    'ऐ' to "ai", 'ओ' to "o", 'औ' to "au", 'ऑ' to "o"
)

private val SIGNS = mapOf(
    'ा' to "a", 'ि' to "i", 'ी' to "i", 'ु' to "u", 'ू' to "u", 'ृ' to "ri", 'े' to "e", 'ै' to "ai",
    'ो' to "o", 'ौ' to "au", 'ॉ' to "o"
)

private const val VIRAMA = '\u094D'
private const val NUKTA = '\u093C'
private const val DANDA = '\u0964'

private fun isDevanagari(c: Char) = c in '\u0900'..'\u097F'

/** One spoken syllable: the consonants, then a vowel (or none), then any nasal ending. */
private class Syllable(
    var onset: String,
    var vowel: String?,
    val inherent: Boolean,
    val cluster: Boolean = false,
    var coda: String = ""
) {
    override fun toString() = onset + vowel.orEmpty() + coda
}

/**
 * Devanagari as casual Roman letters, the way Hinglish is typed: "कल तक टेस्ट प्लान" is
 * "kal tak test plan". Other text is left alone. Common words use their usual
 * spelling; the rest follow simple rules, dropping the silent "a" at the end of a
 * word and inside it, as in "samajhna". It is approximate, and meant for reading,
 * not for exact spelling.
 */
fun romanize(text: String): String {
    val input = Normalizer.normalize(text, Normalizer.Form.NFC)
    val out = StringBuilder()
    var i = 0
    while (i < input.length) {
        if (!isDevanagari(input[i])) {
            out.append(input[i++])
            continue
        }
        var j = i
        while (j < input.length && isDevanagari(input[j]) && input[j] != DANDA) j++
        if (j == i) {
            out.append('.')
            i++
            continue
        }
        val word = input.substring(i, j)
        out.append(WORDS[word] ?: spell(word))
        i = j
    }
    return out.toString()
}

private fun spell(word: String): String {
    val syllables = mutableListOf<Syllable>()
    var onset = StringBuilder()
    var joined = false
    var index = 0
    while (index < word.length) {
        val c = word[index]
        when {
            c in CONSONANTS -> {
                val dotted = word.getOrNull(index + 1) == NUKTA
                onset.append(if (dotted) WITH_NUKTA[c] ?: CONSONANTS.getValue(c) else CONSONANTS.getValue(c))
                index += if (dotted) 2 else 1
                val next = word.getOrNull(index)
                when {
                    // The consonant joins the next one: no vowel between them.
                    next == VIRAMA -> {
                        joined = true
                        index++
                    }

                    next != null && next in SIGNS -> {
                        syllables += Syllable(onset.toString(), SIGNS.getValue(next), inherent = false)
                        onset = StringBuilder()
                        joined = false
                        index++
                    }

                    else -> {
                        syllables += Syllable(onset.toString(), "a", inherent = true, cluster = joined)
                        onset = StringBuilder()
                        joined = false
                    }
                }
            }

            c in VOWELS -> {
                syllables += Syllable(onset.toString(), VOWELS.getValue(c), inherent = false)
                onset = StringBuilder()
                index++
            }

            c == 'ं' || c == 'ँ' -> {
                val labial = word.getOrNull(index + 1) in setOf('प', 'फ', 'ब', 'भ', 'म')
                syllables.lastOrNull()?.let { it.coda += if (labial) "m" else "n" }
                index++
            }

            c == 'ः' -> {
                syllables.lastOrNull()?.let { it.coda += "h" }
                index++
            }

            else -> index++
        }
    }
    // Consonants left over when the word ends on a virama.
    if (onset.isNotEmpty()) syllables += Syllable(onset.toString(), null, inherent = false)

    // The "a" at the end of a word is silent.
    syllables.lastOrNull()?.takeIf { it.inherent }?.vowel = null
    // So is one between two sounded syllables, found from the right: sa-ma-jh-na is "samajhna".
    for (k in syllables.size - 2 downTo 1) {
        val here = syllables[k]
        if (here.inherent && !here.cluster && syllables[k - 1].vowel != null && syllables[k + 1].vowel != null) {
            here.vowel = null
        }
    }
    return syllables.joinToString("")
}
