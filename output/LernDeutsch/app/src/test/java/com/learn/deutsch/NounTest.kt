package com.learn.deutsch

import com.learn.deutsch.features.settings.moreDetails.nouns.ARTICLES
import com.learn.deutsch.features.settings.moreDetails.nouns.LearnNoun
import com.learn.deutsch.features.settings.moreDetails.nouns.NounTopic
import com.learn.deutsch.features.settings.moreDetails.nouns.nextNoun
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

class NounTest {
    private val pool = listOf("Apfel", "Brot", "Katze").map { LearnNoun("der", it) }

    @Test
    fun noRepeatUntilAllSeenThenNewRound() {
        val random = Random(1)
        var seen = setOf("Other")
        val firstRound = (1..3).map { val [n, s] = nextNoun(pool, seen, random); seen = s; n!!.word }
        assertEquals(pool.map { it.word }.toSet(), firstRound.toSet())
        // All seen: a new round clears only this pool, other words stay seen.
        val [n, s] = nextNoun(pool, seen, random)
        assertEquals(setOf("Other", n!!.word), s)
        assertEquals(null to emptySet<String>(), nextNoun(emptyList(), emptySet()))
    }

    @Test
    fun builtInNounsAreComplete() {
        val nouns = Json.decodeFromString(ListSerializer(LearnNoun.serializer()), File("src/main/assets/vocab/nouns.json").readText())
        val topics = NounTopic.entries.map { it.name }
        assertTrue(nouns.size >= 150)
        nouns.forEach {
            assertTrue(it.word, it.article in ARTICLES && it.en.isNotBlank() && it.ne.isNotBlank() && it.topic in topics)
        }
        assertEquals("duplicate words", nouns.size, nouns.map { it.word }.toSet().size)
        assertTrue(nouns.filter { it.topic == "VERBS" }.all { it.article == "das" })
    }
}
