package com.learn.deutsch

import androidx.compose.ui.graphics.toArgb
import com.learn.deutsch.features.whiteboard.DEFAULT_INK
import com.learn.deutsch.features.whiteboard.InkPoint
import com.learn.deutsch.features.whiteboard.inkColor
import com.learn.deutsch.features.whiteboard.InkStroke
import com.learn.deutsch.features.whiteboard.SavedMistake
import com.learn.deutsch.features.whiteboard.WhiteboardNote
import com.learn.deutsch.features.whiteboard.WhiteboardRepository
import com.learn.deutsch.features.whiteboard.WritingMistake
import com.learn.deutsch.features.whiteboard.appendWords
import com.learn.deutsch.features.whiteboard.applyCorrection
import com.learn.deutsch.features.whiteboard.defaultTitle
import com.learn.deutsch.features.whiteboard.epochDay
import com.learn.deutsch.features.whiteboard.lastSentence
import com.learn.deutsch.features.whiteboard.sentenceCount
import com.learn.deutsch.features.whiteboard.touches
import com.learn.deutsch.features.whiteboard.weakTopics
import com.learn.deutsch.features.whiteboard.wordCount
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Whiteboard: text helpers, eraser hit test, corrections, and notes kept on disk. */
class WhiteboardTest {
    @get:Rule val tmp = TemporaryFolder()
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun countsGermanWordsAndSentences() {
        assertEquals(5, wordCount("Ich heiße Jürgen, über Straße!"))
        assertEquals(0, wordCount("  ... "))
        assertEquals(2, sentenceCount("Ich bin müde. Wo ist die Straße?"))
        assertEquals("Wo ist die Straße?", lastSentence("Ich bin müde. Wo ist die Straße?"))
    }

    @Test
    fun acceptingReplacesOnlyTheMistake() {
        val m = WritingMistake(original = "ich habe ein Hund", corrected = "Ich habe einen Hund.")
        assertEquals("Ja, ich habe einen Hund.", applyCorrection("Ja, ich habe ein Hund.", m))
        // Text changed since the check: nothing is overwritten.
        assertEquals("Hallo", applyCorrection("Hallo", m))
    }

    @Test
    fun recognizedWordsJoinWithSpaces() {
        assertEquals("Ich", appendWords("", "Ich"))
        assertEquals("Ich bin", appendWords("Ich", "bin"))
        assertEquals("Ich bin.", appendWords("Ich bin", "."))
        assertEquals("Ich bin müde und gehe…", defaultTitle("Ich bin müde und gehe heute schlafen"))
    }

    @Test
    fun eraserTouchesNearbyStrokes() {
        val s = InkStroke(listOf(InkPoint(0f, 0f, 0), InkPoint(100f, 0f, 1)), 0xFF000000, 6f)
        assertTrue(s.touches(100f, 10f, 24f))
        assertFalse(s.touches(50f, 50f, 24f))
    }

    @Test
    fun weakTopicsMostFirst() {
        fun m(topic: String) = SavedMistake(WritingMistake(topic = topic), 0, true)
        assertEquals(listOf("articles" to 2, "cases" to 1), weakTopics(listOf(m("cases"), m("articles"), m("articles"))))
        assertEquals(1L, epochDay(86_400_000L + 1) - epochDay(1))
    }

    @Test
    fun notesSurviveRestart() = runTest {
        val file = File(tmp.newFolder(), "wb.json")
        val repo = WhiteboardRepository(file, json)
        repo.saveNote(WhiteboardNote(1, "A", "Ich wohne in Berlin."))
        repo.saveNote(WhiteboardNote(2, "B", "Hallo"))
        repo.renameNote(1, "Berlin")
        repo.deleteNote(2)
        repo.addMistake(WritingMistake(original = "wohne", topic = "conjugation"), accepted = true)
        repo.saveDraft(WhiteboardNote(0, "", "Entwurf"))

        val again = WhiteboardRepository(file, json).load()
        assertEquals(listOf("Berlin"), again.notes.map { it.title })
        assertEquals(1, again.mistakes.size)
        assertEquals("Entwurf", again.draft?.text)
        assertEquals(5, again.wordsByDay[epochDay()]) // 4 + 1 words written today; deleting keeps the history
        repo.saveDraft(null)
        assertNull(WhiteboardRepository(file, json).load().draft)
    }

    @Test
    fun defaultInkFollowsTheThemeOtherColorsStay() {
        val white = androidx.compose.ui.graphics.Color.White
        val black = androidx.compose.ui.graphics.Color.Black
        assertEquals(white, inkColor(DEFAULT_INK, white)) // dark mode: black pen drawn white
        assertEquals(black, inkColor(DEFAULT_INK, black)) // light mode: stays black
        assertEquals(white, inkColor(black.toArgb().toLong(), white)) // strokes saved as signed ARGB too
        assertEquals(androidx.compose.ui.graphics.Color.Red, inkColor(0xFFFF0000, white))
    }
}
