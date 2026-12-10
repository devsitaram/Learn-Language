package com.learn.deutsch

import com.learn.deutsch.utils.core.Language
import com.learn.deutsch.features.conversation.wordStart
import com.learn.deutsch.utils.tts.toggle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaybackTest {
    @Test
    fun speakButtonStartsThenPausesThenResumes() {
        val speaker = FakeSpeaker()
        val start = { speaker.speak("Guten Morgen", Language.GERMAN, 1f, "a") }

        speaker.toggle("a", "Guten Morgen", start) // 🔊 starts
        assertEquals("a", speaker.state.value.speakingId)

        speaker.toggle("a", "Guten Morgen", start) // ⏸ pauses
        assertNull(speaker.state.value.speakingId)
        assertEquals("a", speaker.state.value.pausedId)

        speaker.toggle("a", "Guten Morgen", start) // ▶ continues instead of starting over
        assertEquals("a", speaker.state.value.speakingId)
        assertEquals(1, speaker.spoken.size)
    }

    @Test
    fun editedTextStartsOverInsteadOfResumingTheOldOne() {
        val speaker = FakeSpeaker()
        speaker.speak("Guten Morgen", Language.GERMAN, 1f, "a")
        speaker.pause()
        speaker.toggle("a", "Gute Nacht") { speaker.speak("Gute Nacht", Language.GERMAN, 1f, "a") }
        assertEquals("Gute Nacht", speaker.spoken.last().first)
    }

    @Test
    fun anotherTextStartsFreshAndDropsThePause() {
        val speaker = FakeSpeaker()
        speaker.speak("one", Language.ENGLISH, 1f, "a")
        speaker.pause()
        speaker.toggle("b", "two") { speaker.speak("two", Language.ENGLISH, 1f, "b") }
        assertEquals("b", speaker.state.value.speakingId)
        assertNull(speaker.state.value.pausedId)
    }

    @Test
    fun tappingInsideAWordReadsFromItsStart() {
        val text = "Der Danphe lebt hoch"
        assertEquals(4, wordStart(text, 7)) // inside "Danphe"
        assertEquals(4, wordStart(text, 4)) // at its first letter
        assertEquals(0, wordStart(text, 1))
        assertEquals(16, wordStart(text, text.length)) // past the end: last word "hoch"
    }
}
