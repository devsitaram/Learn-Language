package com.learn.deutsch

import com.learn.deutsch.features.conversation.quiz.QuizType
import com.learn.deutsch.features.conversation.quiz.Noun
import com.learn.deutsch.features.conversation.quiz.Round
import com.learn.deutsch.features.conversation.quiz.NOUNS
import com.learn.deutsch.features.conversation.quiz.SENTENCES
import com.learn.deutsch.features.conversation.quiz.audio
import com.learn.deutsch.features.conversation.quiz.picture
import com.learn.deutsch.features.conversation.quiz.isSaidCorrectly
import com.learn.deutsch.features.conversation.quiz.newRound
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class QuizRoundsTest {
    private val apfel = Noun("der", "Apfel", "apple", "🍎")

    @Test
    fun everyChoiceRoundContainsItsAnswerOnce() {
        val random = Random(1)
        repeat(200) {
            listOf(QuizType.ARTICLE, QuizType.PICTURE, QuizType.LISTEN, QuizType.READ).forEach { type ->
                val r = newRound(type, random) as Round.Choice
                assertEquals(1, r.options.count { it == r.answer })
                assertEquals(r.options.size, r.options.toSet().size)
            }
        }
    }

    @Test
    fun askedWordsAreSkippedUntilNoneIsLeft() {
        val words = listOf(apfel, Noun("die", "Katze", "cat"), Noun("das", "Haus", "house"), Noun("der", "Hund", "dog"))
        val random = Random(4)
        repeat(50) {
            val r = newRound(QuizType.SAY, random, words, exclude = setOf("Apfel", "Katze", "Haus")) as Round.Say
            assertEquals("Hund", r.noun.word)
        }
        // All asked before: a repeat is allowed rather than no round at all.
        assertTrue(newRound(QuizType.SAY, random, words, exclude = words.map { it.word }.toSet()) is Round.Say)
        val sentences = listOf("Ich gehe heim." to "I go home.", "Wir essen jetzt." to "We eat now.")
        val s = newRound(QuizType.SENTENCE, random, words, sentences, exclude = setOf("Ich gehe heim.")) as Round.Sentence
        assertEquals("Wir essen jetzt.", s.german)
    }

    @Test
    fun solutionShowsArticleAndMeaningAfterAnswering() {
        val words = listOf(apfel, Noun("die", "Katze", "cat"), Noun("das", "Haus", "house"), Noun("", "gehen", "to go"))
        val article = newRound(QuizType.ARTICLE, Random(1), words.take(1)) as Round.Choice
        assertEquals("der", article.answer)
        assertEquals("der Apfel – apple", article.reveal)
        val write = newRound(QuizType.WRITE, Random(1), words.take(1)) as Round.Say
        assertEquals("der Apfel – apple", write.reveal)
        assertEquals("der Apfel", write.audio) // heard, not shown
        assertEquals("", write.picture)
    }

    @Test
    fun aiSentencesOnlyAndBuiltInOnesOnlyWithoutThem() {
        val words = listOf(apfel, Noun("die", "Katze", "cat"), Noun("das", "Haus", "house"), Noun("der", "Hund", "dog"))
        val ai = listOf("Ich gehe heim." to "I go home.", "Wir essen jetzt." to "We eat now.", "Er schläft viel." to "He sleeps a lot.")
        val builtIn = SENTENCES.map { it.second }.toSet()
        repeat(30) {
            val read = newRound(QuizType.READ, Random(it), words, ai) as Round.Choice
            assertEquals(ai.map { s -> s.second }.toSet(), read.options.toSet()) // never a built-in one
            val built = newRound(QuizType.SENTENCE, Random(it), words, ai) as Round.Sentence
            assertTrue(built.german in ai.map { s -> s.first })
        }
        // Offline / AI error: no AI sentences, so the built-in ones.
        listOf(null, emptyList<Pair<String, String>>()).forEach { none ->
            val read = newRound(QuizType.READ, Random(1), words, none) as Round.Choice
            assertTrue(read.answer in builtIn)
            assertEquals(4, read.options.size)
        }
        // Words likewise: the AI's only, the built-in NOUNS only without them.
        repeat(30) {
            assertTrue((newRound(QuizType.SAY, Random(it), words) as Round.Say).noun in words)
            assertTrue((newRound(QuizType.SAY, Random(it), emptyList()) as Round.Say).noun in NOUNS)
            assertTrue((newRound(QuizType.SAY, Random(it), null) as Round.Say).noun in NOUNS)
        }
    }

    @Test
    fun sentenceIsShuffledButHasTheSameWords() {
        val random = Random(2)
        repeat(100) {
            val r = newRound(QuizType.SENTENCE, random) as Round.Sentence
            assertNotEquals(r.german, r.words.joinToString(" "))
            assertEquals(r.german.split(" ").sorted(), r.words.sorted())
        }
    }

    @Test
    fun matchHasTwoDistinctPairs() {
        val r = newRound(QuizType.MATCH, Random(3)) as Round.Match
        assertEquals(2, r.pairs.toSet().size)
        assertEquals(r.pairs.map { it.english }.sorted(), r.english.sorted())
    }

    @Test
    fun verbsWorkButNeverInDerDieDas() {
        val kochen = Noun("", "kochen", "to cook", "")
        val words = listOf(apfel, kochen, Noun("die", "Pfanne", "pan", ""), Noun("", "essen", "to eat", ""))
        val random = Random(4)
        repeat(100) {
            assertNotEquals("", (newRound(QuizType.ARTICLE, random, words) as Round.Choice).answer)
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
