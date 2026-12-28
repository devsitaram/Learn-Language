package com.learn.deutsch

import com.learn.deutsch.features.dashboard.home.daySlot
import com.learn.deutsch.features.settings.moreDetails.nouns.LearnNoun
import com.learn.deutsch.widget.quiz
import com.learn.deutsch.widget.sky
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherWidgetTest {
    @Test
    fun `weather codes pick the matching word`() {
        assertEquals("die Sonne", sky(0).word)
        assertEquals("die Wolke", sky(2).word)
        assertEquals("der Himmel", sky(3).word)
        assertEquals("der Nebel", sky(45).word)
        assertEquals("der Regen", sky(61).word) // light rain, before the 61..67 range
        assertEquals("der Regen", sky(80).word)
        assertEquals("der Regenschirm", sky(65).word)
        assertEquals("der Schnee", sky(73).word)
        assertEquals("das Gewitter", sky(95).word)
        assertEquals("der Himmel", sky(1234).word) // unknown code
    }

    @Test
    fun `greeting slots follow the daily schedule`() {
        // 06–09 Morgen, 09–12 Vormittag, 12–15 Mahlzeit, 15–18 Nachmittag, 18–22 Abend, 22–06 Nacht
        val expected = listOf(5, 5, 5, 5, 5, 5, 0, 0, 0, 1, 1, 1, 2, 2, 2, 3, 3, 3, 4, 4, 4, 4, 5, 5)
        assertEquals(expected, (0..23).map(::daySlot))
    }

    @Test
    fun `quiz has the answer among three different options, stable per question`() {
        val nouns = listOf("Hund" to "dog", "Katze" to "cat", "Haus" to "house", "Baum" to "tree", "Auto" to "car")
            .map { [de, en] -> LearnNoun(article = "der", word = de, en = en) }
        for (n in 0 until 10) {
            val [noun, options] = quiz(nouns, n, day = 20_000)
            assertEquals(3, options.toSet().size)
            assertTrue(noun.en in options)
            assertEquals(options, quiz(nouns, n, day = 20_000).second) // same on every redraw
        }
    }
}
