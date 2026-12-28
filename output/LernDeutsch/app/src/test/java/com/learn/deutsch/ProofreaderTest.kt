package com.learn.deutsch

import com.learn.deutsch.features.whiteboard.Proofreader
import com.learn.deutsch.features.whiteboard.SentenceCheck
import com.learn.deutsch.features.whiteboard.WritingMistake
import com.learn.deutsch.features.whiteboard.applyAll
import com.learn.deutsch.features.whiteboard.applyCorrection
import com.learn.deutsch.features.whiteboard.findMistake
import com.learn.deutsch.features.whiteboard.ruleMistakes
import com.learn.deutsch.features.whiteboard.splitSentences
import com.learn.deutsch.features.whiteboard.validateSentence
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/**
 * Whiteboard proofreading without the network: the app's own German rules on 50+ sentences,
 * sentence splitting, validation of AI answers (no invented errors), the per-sentence cache and
 * the offline fallback. The AI's own grammar judgement is covered by ProofreadLiveTest.
 */
class ProofreaderTest {

    /** Correct German (A1–B2): the rules must find nothing, and an AI "unchanged" answer stays unchanged. */
    private val correct = listOf(
        "Ich wohne in Berlin.",
        "Wie geht es dir?",
        "Am Montag gehe ich ins Kino.",
        "Ich glaube, dass du gut bist.",
        "Er hat z.B. einen Hund und eine Katze.",
        "Am 3. Mai habe ich Geburtstag.",
        "Das ist super!",
        "Wir treffen uns um 8 Uhr.",
        "Kommst du heute?",
        "Sie wohnt in Wien.",
        "Ich lerne Deutsch, weil ich in Deutschland arbeiten möchte.",
        "Der Mann, der dort steht, ist mein Vater.",
        "Obwohl es regnet, gehen wir spazieren.",
        "Kannst du mir bitte helfen?",
        "Ich habe heute keine Zeit.",
        "Im Januar ist es sehr kalt.",
        "Mein Bruder studiert in München.",
        "Hast du das Buch schon gelesen?",
        "Ich gehe heute nicht zur Schule.",
        "Wir fahren im Sommer nach Österreich.",
        "Das ist... interessant.",
        "Er sagte: „Ich komme morgen.“",
        "Gibt's hier ein Café?",
        "Wenn ich Zeit habe, besuche ich dich.",
        "Danke",
    )

    @Test
    fun correctSentencesStayUnchanged() {
        correct.forEach { s ->
            splitSentences(s).forEach { seg ->
                assertEquals("rules flagged correct text: ${seg.text}", emptyList<WritingMistake>(), ruleMistakes(seg.text))
                val checked = validateSentence(seg.text, SentenceCheck(corrected = seg.text))
                assertEquals(seg.text, checked.corrected)
                assertTrue(checked.mistakes.isEmpty())
            }
        }
    }

    /** Wrong → what the rules alone make of it (grammar like "zeit" → "Zeit" is the AI's job). */
    private val ruleCases = listOf(
        "ich wohne in berlin" to "Ich wohne in Berlin.",
        "wie geht es dir" to "Wie geht es dir?",
        "wo wohnst du" to "Wo wohnst du?",
        "wer bist du" to "Wer bist du?",
        "warum lernst du deutsch" to "Warum lernst du deutsch?",
        "welches buch liest du" to "Welches buch liest du?",
        "Was machst du am wochenende" to "Was machst du am wochenende?",
        "am montag habe ich zeit." to "Am Montag habe ich zeit.",
        "Ich komme aus nepal." to "Ich komme aus Nepal.",
        "im mai fahren wir nach wien" to "Im Mai fahren wir nach Wien.",
        "Wir fliegen am freitag nach london" to "Wir fliegen am Freitag nach London.",
        "meine schwester wohnt in der schweiz" to "Meine schwester wohnt in der Schweiz.",
        "Er wohnt in köln.." to "Er wohnt in Köln.",
        "Das ist toll!!" to "Das ist toll!",
        "Kommst du mit???" to "Kommst du mit?",
        "Wirklich??" to "Wirklich?",
        "Ich bin müde , aber glücklich." to "Ich bin müde, aber glücklich.",
        "Es ist kalt ." to "Es ist kalt.",
        "ich heiße anna" to "Ich heiße anna.",
        "der zug kommt im dezember" to "Der zug kommt im Dezember.",
        "Hallo" to "Hallo",
    )

    @Test
    fun rulesFixCapitalsAndPunctuation() {
        ruleCases.forEach { [wrong, right] ->
            assertEquals(wrong, right, validateSentence(wrong, null).corrected)
        }
    }

    @Test
    fun rulesExplainInEnglishAndNepali() {
        val m = ruleMistakes("ich wohne in berlin")
        assertEquals(listOf("ich" to "Ich", "berlin" to "Berlin."), m.map { it.original to it.corrected })
        assertEquals(listOf("capitalization", "punctuation"), m.map { it.category })
        assertTrue(m.all { it.explanation.isNotBlank() && it.nepali.isNotBlank() && it.rule.isNotBlank() && it.examples.isNotEmpty() })
    }

    @Test
    fun splitsSentencesNotAbbreviationsOrOrdinals() {
        assertEquals(listOf("Ich bin müde.", "wie geht es dir"), splitSentences("Ich bin müde. wie geht es dir").map { it.text })
        assertEquals(1, splitSentences("Er kommt z.B. am 3. Mai.").size)
        assertEquals(1, splitSentences("Ich habe usw. gesagt.").size)
        assertEquals(listOf("Hallo", "Wie geht's?"), splitSentences("Hallo\nWie geht's?").map { it.text })
        assertEquals(listOf("Wirklich?!", "Ja."), splitSentences("Wirklich?! Ja.").map { it.text })
        val segs = splitSentences("Ich bin hier.  Du bist dort.")
        assertEquals(15, segs[1].start)
    }

    @Test
    fun aiAnswersAreValidatedNotTrusted() {
        val s = "ich glaube das du gut bist"
        val ai = SentenceCheck(
            corrected = "Ich glaube, dass du gut bist.",
            mistakes = listOf(
                WritingMistake("ich", "Ich", category = "capitalization"),
                WritingMistake("glaube das", "glaube, dass", category = "punctuation", topic = "commas", confidence = "HIGH"),
                WritingMistake("bist", "bist.", category = "punctuation"),
                WritingMistake("Hund", "Hunde", category = "grammar"), // not in the sentence: invented
            ),
        )
        val checked = validateSentence(s, ai)
        assertEquals("Ich glaube, dass du gut bist.", checked.corrected)
        assertEquals(listOf("ich", "glaube das", "bist"), checked.mistakes.map { it.original })
        assertEquals(listOf(0, 4, 22), checked.mistakes.map { it.start })
        assertEquals("high", checked.mistakes[1].confidence)

        // One misspelled word with several possible fixes: the first is the suggestion, the rest clean options.
        val hallo = validateSentence(
            "Hallow",
            SentenceCheck("Hallo", mistakes = listOf(WritingMistake("Hallow", "Hallo", options = listOf("Halle", "Hallo", " ", "Hallow", "Halle")))),
        )
        assertEquals("Hallo", hallo.corrected)
        assertEquals(listOf("Halle"), hallo.mistakes.single().options)

        // The AI left the sentence unchanged, yet listed a "mistake": dropped (style tips may stay).
        val correct = "Ich wohne in Berlin."
        val invented = validateSentence(
            correct,
            SentenceCheck(correct, mistakes = listOf(WritingMistake("wohne", "lebe"), WritingMistake("in Berlin", "in der Hauptstadt", optional = true))),
        )
        assertEquals(listOf("in Berlin"), invented.mistakes.map { it.original })
        assertEquals(correct, invented.corrected) // a style tip never changes the corrected text

        // The AI missed the full stop: the rule adds it; unknown categories become "grammar".
        val missed = validateSentence("Ich wohne in Berlin", SentenceCheck("Ich wohne in Berlin.", mistakes = listOf(WritingMistake("x", "y", category = "weird"))))
        assertEquals("Ich wohne in Berlin.", missed.corrected)
    }

    @Test
    fun onlyNewSentencesGoToTheAiAndOfflineFallsBack() = runTest {
        var fail = false
        val pr = Proofreader { sentences, _, _ ->
            if (fail) throw IOException("offline")
            sentences.map { s -> SentenceCheck(corrected = s, english = "EN") }
        }
        pr.check("Ich bin hier. Du bist dort.", "A1")
        assertEquals(2, pr.requests)
        val r = pr.check("Ich bin hier. Du bist dort. Wir sind da.", "A1")
        assertEquals(3, pr.requests) // only the new sentence
        assertNull(r.error)
        assertEquals("EN EN EN", r.check.english)

        fail = true
        val offline = pr.check("Ich bin hier. wo bist du", "A1")
        assertNotNull(offline.error)
        assertTrue(offline.check.basic)
        // The cached sentence keeps its AI result; the new one gets the rules, at absolute positions.
        assertEquals("Ich bin hier. Wo bist du?", offline.check.corrected)
        assertEquals(listOf(14, 22), offline.check.mistakes.map { it.start })
    }

    @Test
    fun acceptingOneByOneEqualsAcceptAll() {
        val text = "ich wohne in berlin. wie geht es dir"
        val mistakes = splitSentences(text).flatMap { seg ->
            validateSentence(seg.text, null).mistakes.map { it.copy(start = seg.start + it.start) }
        }
        var t = text
        var left = mistakes
        while (left.isNotEmpty()) { // like WhiteboardViewModel.decide: later mistakes move along
            val m = left.first()
            val at = findMistake(t, m)
            t = t.replaceRange(at, at + m.original.length, m.corrected)
            val delta = m.corrected.length - m.original.length
            left = left.drop(1).map { if (it.start > at) it.copy(start = it.start + delta) else it }
        }
        assertEquals("Ich wohne in Berlin. Wie geht es dir?", t)
        assertEquals(t, applyAll(text, mistakes))
        // A mistake whose words were edited away changes nothing.
        assertEquals("Hallo", applyCorrection("Hallo", WritingMistake("berlin", "Berlin", start = 13)))
    }
}
