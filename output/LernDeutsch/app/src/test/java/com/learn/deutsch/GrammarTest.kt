package com.learn.deutsch

import com.learn.deutsch.features.settings.moreDetails.grammar.Exercise
import com.learn.deutsch.features.settings.moreDetails.grammar.ExerciseType
import com.learn.deutsch.features.settings.moreDetails.grammar.GrammarLesson
import com.learn.deutsch.features.settings.moreDetails.grammar.GrammarLevel
import com.learn.deutsch.features.settings.moreDetails.grammar.isCorrect
import com.learn.deutsch.features.settings.moreDetails.grammar.streak
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class GrammarTest {
    private val json = Json { ignoreUnknownKeys = true }
    private val assets = File("src/main/assets/grammar")

    private fun ex(answer: String, vararg accepted: String) =
        Exercise(ExerciseType.TO_GERMAN, "", answer, accepted = accepted.toList(), explanation = "")

    @Test
    fun answersIgnorePunctuationSpacesAndFirstLetterButNotOtherCapitals() {
        assertTrue(isCorrect(ex("Ich bin müde."), "ich  bin müde"))
        assertTrue(isCorrect(ex("Heute bin ich zu Hause.", "Ich bin heute zu Hause."), "Ich bin heute zu Hause"))
        assertFalse(isCorrect(ex("Herr Meier, ist das Ihr Koffer?"), "Herr Meier, ist das ihr Koffer?"))
        assertFalse(isCorrect(ex("Ich lerne Deutsch."), "Ich lerne deutsch"))
    }

    @Test
    fun streakCountsConsecutiveDaysUpToTodayOrYesterday() {
        assertEquals(3, streak(setOf(8L, 9L, 10L), today = 10))
        assertEquals(3, streak(setOf(8L, 9L, 10L), today = 11)) // not practised yet today
        assertEquals(0, streak(setOf(8L, 9L, 10L), today = 12))
        assertEquals(1, streak(setOf(5L, 10L), today = 10))
    }

    /** Every written lesson is complete and its exercises can be answered. */
    @Test
    fun lessonContentIsComplete() {
        val written = File(assets, "lessons").listFiles().orEmpty()
        assertTrue(written.size >= 17)
        val indexed = GrammarLevel.entries.flatMap { level ->
            json.decodeFromString(ListSerializer(GrammarLesson.serializer()), File(assets, level.file.removePrefix("grammar/")).readText())
        }.map { it.id }
        assertEquals("topic ids are unique", indexed.size, indexed.toSet().size)
        for (file in written) {
            val l = json.decodeFromString(GrammarLesson.serializer(), file.readText())
            val at = l.id
            assertEquals(file.name, "${l.id}.json")
            assertTrue("$at not in a level index", l.id in indexed)
            assertTrue(at, l.ready && l.ne.isNotBlank() && l.en.isNotBlank() && l.rule.isNotBlank() && l.formula.isNotBlank())
            assertTrue(at, l.examples.all { it.de.isNotBlank() && it.en.isNotBlank() && it.ne.isNotBlank() })
            assertTrue(at, l.mistakes.isNotEmpty() && l.notes.isNotEmpty())
            l.tables.forEach { t -> assertTrue(at, t.rows.all { it.size == t.headers.size }) }
            for (e in l.exercises) {
                assertTrue("$at: ${e.prompt}", e.explanation.isNotBlank())
                when (e.type) {
                    ExerciseType.ARRANGE -> assertEquals("$at: ${e.prompt}", e.options.sorted(), e.answer.split(" ").let { words ->
                        // multi-word tiles such as "zu Hause" are matched as one
                        e.options.filter { it.contains(' ') }.fold(e.answer) { s, tile -> s.replace(tile, tile.replace(' ', '\u0000')) }
                            .split(" ").map { it.replace('\u0000', ' ') }.sorted().also { require(words.isNotEmpty()) }
                    })
                    ExerciseType.MCQ, ExerciseType.ARTICLE, ExerciseType.FROM_GERMAN ->
                        assertTrue("$at: ${e.prompt}", e.answer in e.options && e.options.size >= 2)
                    else -> assertTrue("$at: ${e.prompt}", e.options.isEmpty())
                }
            }
        }
    }
}
