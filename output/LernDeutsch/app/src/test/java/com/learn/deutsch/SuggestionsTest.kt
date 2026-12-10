package com.learn.deutsch

import com.learn.deutsch.utils.core.Language
import com.learn.deutsch.utils.core.Language.ENGLISH
import com.learn.deutsch.utils.core.Language.GERMAN
import com.learn.deutsch.utils.core.Language.NEPALI
import com.learn.deutsch.utils.core.Suggestions
import org.junit.Assert.assertEquals
import org.junit.Test

/** Suggestion chips: one per picked language, top dropdown first, then the mic. */
class SuggestionsTest {
    private val samples = mapOf(ENGLISH to "en", GERMAN to "de", NEPALI to "ne")

    @Test
    fun sameLanguageGivesOneSentence() =
        assertEquals(listOf("en"), Suggestions.pick(samples, ENGLISH, ENGLISH))

    @Test
    fun twoLanguagesGiveDropdownThenMic() {
        assertEquals(listOf("de", "en"), Suggestions.pick(samples, GERMAN, ENGLISH))
        assertEquals(listOf("en", "ne"), Suggestions.pick(samples, ENGLISH, NEPALI))
    }

    @Test
    fun everyLanguageHasASentence() = listOf(Suggestions.assistant, Suggestions.chat).forEach {
        assertEquals(Language.entries.toSet(), it.keys)
    }
}
