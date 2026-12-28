package com.learn.deutsch

import com.learn.deutsch.features.words.vocabulary.VocabularyImportParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VocabularyImportParserTest {
    @Test
    fun tabularInputKeepsAvailableTranslationsAndArticle() {
        val entries = VocabularyImportParser.parse(
            "das Auto\tCar\tगाडी\nlernen\tTo learn\tसिक्नु"
        )

        assertEquals(2, entries.size)
        assertEquals("Auto", entries[0].word)
        assertEquals("das", entries[0].article)
        assertEquals("Car", entries[0].meaning)
        assertEquals("गाडी", entries[0].nepali)
        assertEquals("lernen", entries[1].word)
        assertEquals("To learn", entries[1].meaning)
    }

    @Test
    fun plainGermanTextCreatesUniqueCandidatesWithoutInventedTranslations() {
        val entries = VocabularyImportParser.parse("Die Straße ist schön. Die Straße ist neu.")

        assertTrue(entries.any { it.word == "Straße" })
        assertTrue(entries.any { it.word == "schön" })
        assertTrue(entries.all { it.meaning.isEmpty() && it.nepali.isEmpty() })
        assertEquals(entries.size, entries.map { it.word.lowercase() }.distinct().size)
    }

    @Test
    fun standaloneNounArticleIsPreserved() {
        val entry = VocabularyImportParser.parse("die Universität").single()

        assertEquals("Universität", entry.word)
        assertEquals("die", entry.article)
    }

    @Test
    fun csvImportSkipsExportHeaderAndKeepsQuotedCommas() {
        val entries = VocabularyImportParser.parse(
            "\"German\",\"English\",\"Nepali\"\n\"das Auto\",\"Car, vehicle\",\"गाडी\"",
            commaDelimited = true,
        )

        assertEquals(1, entries.size)
        assertEquals("Auto", entries.single().word)
        assertEquals("Car, vehicle", entries.single().meaning)
        assertEquals("गाडी", entries.single().nepali)
    }
}
