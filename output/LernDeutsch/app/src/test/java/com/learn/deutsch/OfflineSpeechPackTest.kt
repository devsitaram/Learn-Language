package com.learn.deutsch

import com.learn.deutsch.utils.core.Language.ENGLISH
import com.learn.deutsch.utils.core.Language.GERMAN
import com.learn.deutsch.utils.core.Language.NEPALI
import com.learn.deutsch.utils.speech.matching
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Offline voice input uses whichever variant of the language the phone has downloaded. */
class OfflineSpeechPackTest {
    @Test
    fun exactVariantFirstThenSameLanguage() {
        assertEquals("en-GB", matching(ENGLISH, listOf("de-DE", "en-US", "en-GB")))
        // The reported case: only US English downloaded, the app asks for en-GB.
        assertEquals("en-US", matching(ENGLISH, listOf("de-DE", "en-US")))
        assertEquals("de-DE", matching(GERMAN, listOf("en-US", "de-DE")))
        assertEquals("de_AT", matching(GERMAN, listOf("de_AT")))
    }

    @Test
    fun noPackForTheLanguage() {
        assertNull(matching(NEPALI, listOf("en-US", "de-DE")))
        assertNull(matching(GERMAN, emptyList()))
    }
}
