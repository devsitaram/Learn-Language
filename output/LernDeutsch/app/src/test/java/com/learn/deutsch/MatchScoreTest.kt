package com.learn.deutsch

import com.learn.deutsch.presentation.automate.MatchRating
import com.learn.deutsch.presentation.automate.matchScore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Automate: the estimated match between the expected word and what was heard or typed. */
class MatchScoreTest {
    @Test
    fun sameWordIsAFullMatchIgnoringCaseAccentsAndPunctuation() {
        assertEquals(100, matchScore("Hund", "hund."))
        assertEquals(100, matchScore("Straße", "strasse"))
        assertEquals(100, matchScore("Mädchen", "Madchen"))
    }

    @Test
    fun bestWordOfALongerAnswerCounts() {
        assertEquals(100, matchScore("Hund", "äh der Hund"))
    }

    @Test
    fun closeAndWrongAndNothing() {
        val close = matchScore("Schmetterling", "Schmeterling")
        assertTrue("close = $close", close >= 90)
        assertTrue(matchScore("Hund", "Katze") < 50)
        assertEquals(0, matchScore("Hund", ""))
    }

    @Test
    fun ratingBands() {
        assertEquals(MatchRating.EXCELLENT, MatchRating.of(90))
        assertEquals(MatchRating.GOOD, MatchRating.of(75))
        assertEquals(MatchRating.NEEDS_PRACTICE, MatchRating.of(74))
        assertEquals(MatchRating.TRY_AGAIN, MatchRating.of(0))
    }
}
