package com.learn.deutsch

import com.learn.deutsch.ai.ExampleSentence
import com.learn.deutsch.ai.validExampleSentences
import com.learn.deutsch.widget.SENTENCES
import org.junit.Assert.assertEquals
import org.junit.Test

class ExampleSentencesTest {
    @Test
    fun aiSentencesMustFitTheirKind() {
        val kept = validExampleSentences(
            listOf(
                ExampleSentence("W-Frage", "Wo wohnst du?", "Where do you live?"),
                ExampleSentence("W-Frage", "Wohnst du hier?", "Do you live here?"), // no W-word
                ExampleSentence("Ja/Nein-Frage", "Was machst du?", "What are you doing?"), // W-question
                ExampleSentence("Ja/Nein-Frage", "Hast du Hunger", "Are you hungry?"), // no "?"
                ExampleSentence("Modalverb", " Ich kann gut schwimmen. ", "I can swim well."), // trimmed, kept
                ExampleSentence("Adjektiv", "Das Haus ist groß.", "The house is big."), // unknown kind
                ExampleSentence("Zeitangabe", "Heute regnet es.", ""), // no English
                ExampleSentence("W-Frage", "wo wohnst du?", "Where do you live?"), // duplicate
            ),
        )
        assertEquals(listOf("Wo wohnst du?", "Ich kann gut schwimmen."), kept.map { it.german })
    }

    @Test
    fun builtInSentencesPassTheSameRules() {
        val all = SENTENCES.map { ExampleSentence(it.kind, it.de, it.en) }
        assertEquals(all, validExampleSentences(all))
    }
}
