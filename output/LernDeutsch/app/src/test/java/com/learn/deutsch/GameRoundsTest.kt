package com.learn.deutsch

import com.learn.deutsch.features.conversation.quiz.GameType
import com.learn.deutsch.features.conversation.quiz.Noun
import com.learn.deutsch.features.conversation.quiz.Round
import com.learn.deutsch.features.conversation.quiz.isSaidCorrectly
import com.learn.deutsch.features.conversation.quiz.newRound
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class GameRoundsTest {
    private val apfel = Noun("der", "Apfel", "apple", "🍎")

    @Test
    fun everyChoiceRoundContainsItsAnswerOnce() {
        val random = Random(1)
        repeat(200) {
            listOf(GameType.ARTICLE, GameType.PICTURE, GameType.LISTEN).forEach { type ->
                val r = newRound(type, random) as Round.Choice
                assertEquals(1, r.options.count { it == r.answer })
                assertEquals(r.options.size, r.options.toSet().size)
            }
        }
    }

    @Test
    fun sentenceIsShuffledButHasTheSameWords() {
        val random = Random(2)
        repeat(100) {
            val r = newRound(GameType.SENTENCE, random) as Round.Sentence
            assertNotEquals(r.german, r.words.joinToString(" "))
            assertEquals(r.german.split(" ").sorted(), r.words.sorted())
        }
    }

    @Test
    fun matchHasFourDistinctPairs() {
        val r = newRound(GameType.MATCH, Random(3)) as Round.Match
        assertEquals(4, r.pairs.toSet().size)
        assertEquals(r.pairs.map { it.english }.sorted(), r.english.sorted())
    }

    @Test
    fun verbsWorkButNeverInDerDieDas() {
        val kochen = Noun("", "kochen", "to cook", "")
        val words = listOf(apfel, kochen, Noun("die", "Pfanne", "pan", ""), Noun("", "essen", "to eat", ""))
        val random = Random(4)
        repeat(100) {
            assertNotEquals("", (newRound(GameType.ARTICLE, random, words) as Round.Choice).answer)
        }
        assertEquals("kochen", kochen.full)
        assertTrue(isSaidCorrectly("Kochen!", kochen))
    }

    @Test
    fun saidAnswerIgnoresCaseArticleAndPunctuation() {
        assertTrue(isSaidCorrectly("apfel", apfel))
        assertTrue(isSaidCorrectly("Der Apfel.", apfel))
        assertFalse(isSaidCorrectly("die Apfel", apfel))
        assertFalse(isSaidCorrectly("Birne", apfel))
        assertFalse(isSaidCorrectly("", apfel))
    }
}
