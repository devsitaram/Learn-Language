package com.learn.deutsch

import com.learn.deutsch.utils.core.Language.ENGLISH
import com.learn.deutsch.utils.core.Language.GERMAN
import com.learn.deutsch.utils.core.Language.NEPALI
import com.learn.deutsch.utils.core.enabledLanguages
import com.learn.deutsch.data.AppSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** Nepali is hidden by default and comes back when it is turned on in Settings. */
class EnabledLanguagesTest {
    @Test
    fun germanAndEnglishByDefault() {
        assertFalse(AppSettings().nepaliEnabled)
        assertEquals(listOf(GERMAN, ENGLISH), enabledLanguages(AppSettings().nepaliEnabled))
    }

    @Test
    fun nepaliWhenTurnedOn() = assertEquals(listOf(GERMAN, ENGLISH, NEPALI), enabledLanguages(nepali = true))
}
