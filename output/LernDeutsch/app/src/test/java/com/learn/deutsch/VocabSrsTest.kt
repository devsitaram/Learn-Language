package com.learn.deutsch

import com.learn.deutsch.utils.core.Language.GERMAN
import com.learn.deutsch.database.SRS_DAYS
import com.learn.deutsch.database.VocabCard
import com.learn.deutsch.database.reviewed
import org.junit.Assert.assertEquals
import org.junit.Test

class VocabSrsTest {
    private val day = 24 * 60 * 60 * 1000L
    private val now = 1_000_000L
    private val card = VocabCard(word = "Arbeit", language = GERMAN, due = 0, created = 0)

    @Test
    fun knowMovesUpABoxAndWaitsLonger() {
        val once = card.reviewed(known = true, now = now)
        assertEquals(1, once.box)
        assertEquals(now + 1 * day, once.due)
        val twice = once.reviewed(known = true, now = now)
        assertEquals(2, twice.box)
        assertEquals(now + 2 * day, twice.due)
    }

    @Test
    fun dontKnowResetsToBoxZeroDueNow() {
        val forgotten = card.copy(box = 4).reviewed(known = false, now = now)
        assertEquals(0, forgotten.box)
        assertEquals(now, forgotten.due)
        assertEquals("NEW", forgotten.learningStatus)
    }

    @Test
    fun topBoxKeepsTheLongestInterval() {
        val top = card.copy(box = SRS_DAYS.size).reviewed(known = true, now = now)
        assertEquals(SRS_DAYS.size, top.box)
        assertEquals(now + SRS_DAYS.last() * day, top.due)
        assertEquals("LEARNED", top.learningStatus)
    }
}
