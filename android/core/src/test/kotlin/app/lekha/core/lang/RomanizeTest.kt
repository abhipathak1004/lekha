package app.lekha.core.lang

import kotlin.test.Test
import kotlin.test.assertEquals

class RomanizeTest {
    @Test
    fun commonSentencesReadLikeHinglish() {
        assertEquals("kal tak test plan share karna hai.", romanize("कल तक टेस्ट प्लान शेयर करना है।"))
        assertEquals("release shukravar ko hogi", romanize("रिलीज शुक्रवार को होगी"))
        assertEquals("mujhe thoda time chahiye", romanize("मुझे थोड़ा time चाहिए"))
    }

    @Test
    fun otherTextIsLeftAlone() {
        assertEquals("Send the deck to Priya by 5pm.", romanize("Send the deck to Priya by 5pm."))
        assertEquals("[00:24] kya hai", romanize("[00:24] क्या है"))
    }

    @Test
    fun unknownWordsFollowSimpleRules() {
        assertEquals("kitab", romanize("किताब"))
        assertEquals("mausam", romanize("मौसम"))
        assertEquals("bachcha", romanize("बच्चा"))
        assertEquals("samajhna", romanize("समझना"))
        assertEquals("kamal", romanize("कमल"))
        assertEquals("shukravar", romanize("शुक्रवार"))
        assertEquals("zaruri", romanize("ज़रूरी"))
        assertEquals("hindi", romanize("हिंदी"))
    }
}
