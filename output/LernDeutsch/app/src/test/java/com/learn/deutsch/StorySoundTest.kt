package com.learn.deutsch

import com.learn.deutsch.ai.parseStory
import com.learn.deutsch.utils.tts.SAMPLE_RATE
import com.learn.deutsch.utils.tts.SoundMood
import com.learn.deutsch.utils.tts.Synth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

class StorySoundTest {
    @Test
    fun moodLineIsSplitOffTheStory() {
        val story = parseStory("MOOD: Ocean\n\nDas Meer ist tief.")
        assertEquals("ocean", story.mood)
        assertEquals("Das Meer ist tief.", story.text)
        assertEquals(SoundMood.OCEAN, SoundMood.from(story.mood))
    }

    @Test
    fun headerLinesGiveTitleWikiArticleAndMood() {
        val story = parseStory(
            """
            MOOD: forest
            WIKI: Himalayan monal
            TITLE: Danphe (डाँफे) is Nepal's national bird!

            The Danphe lives in Himalayan forests.

            It is a symbol of Nepalese pride.
            """.trimIndent()
        )
        assertEquals("Danphe is Nepal's national bird!", story.title) // brackets are removed from the headline
        assertEquals("Himalayan monal", story.wikiTitle)
        assertEquals(SoundMood.FOREST, SoundMood.from(story.mood))
        assertEquals("The Danphe lives in Himalayan forests.\n\nIt is a symbol of Nepalese pride.", story.text)
    }

    @Test
    fun missingOrUnknownMoodFallsBackToCalm() {
        val story = parseStory("Once upon a time…")
        assertEquals("Once upon a time…", story.text)
        assertEquals(SoundMood.CALM, SoundMood.from(story.mood))
        assertEquals(SoundMood.CALM, SoundMood.from("jungle"))
    }

    /** 12 s of every mood: always audible, never clipping, never NaN. */
    @Test
    fun everyMoodIsAudibleAndInRange() {
        SoundMood.entries.forEach { mood ->
            val synth = Synth(mood)
            var sumSquares = 0.0
            var peak = 0.0
            val samples = SAMPLE_RATE * 12
            repeat(samples) {
                val s = synth.next()
                assertTrue("$mood produced NaN", !s.isNaN())
                peak = maxOf(peak, abs(s))
                sumSquares += s * s
            }
            val rms = sqrt(sumSquares / samples)
            assertTrue("$mood too quiet: rms=$rms", rms > 0.02)
            assertTrue("$mood clips: peak=$peak", peak < 0.95)
        }
    }
}
