package com.learn.deutsch

import com.learn.deutsch.ai.AiAssistant
import com.learn.deutsch.data.SettingsRepository
import com.learn.deutsch.di.AppModule
import com.learn.deutsch.features.whiteboard.Proofreader
import com.learn.deutsch.utils.core.AppException
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

/**
 * The real AI on 50 German sentences (A1–B2): wrong ones must come back exactly as expected,
 * correct ones unchanged. Uses the network and the debug build's AI, so it only runs with
 * `./gradlew :app:testDebugUnitTest --tests '*ProofreadLiveTest' -PliveAi=true`.
 */
class ProofreadLiveTest {
    private val cases = listOf(
        // Correct: must stay unchanged.
        "Ich wohne in Berlin." to "Ich wohne in Berlin.",
        "Wie geht es dir?" to "Wie geht es dir?",
        "Ich glaube, dass du gut bist." to "Ich glaube, dass du gut bist.",
        "Am Montag gehe ich ins Kino." to "Am Montag gehe ich ins Kino.",
        "Ich lerne Deutsch, weil ich in Deutschland arbeiten möchte." to "Ich lerne Deutsch, weil ich in Deutschland arbeiten möchte.",
        "Der Mann, der dort steht, ist mein Vater." to "Der Mann, der dort steht, ist mein Vater.",
        "Obwohl es regnet, gehen wir spazieren." to "Obwohl es regnet, gehen wir spazieren.",
        "Kannst du mir bitte helfen?" to "Kannst du mir bitte helfen?",
        "Ich habe heute keine Zeit." to "Ich habe heute keine Zeit.",
        "Wir sind gestern ins Kino gegangen." to "Wir sind gestern ins Kino gegangen.",
        "Können Sie mir bitte sagen, wo der Bahnhof ist?" to "Können Sie mir bitte sagen, wo der Bahnhof ist?",
        "Ich weiß nicht, ob er morgen kommt." to "Ich weiß nicht, ob er morgen kommt.",
        "Das Buch, das ich lese, ist sehr spannend." to "Das Buch, das ich lese, ist sehr spannend.",
        "Mein Bruder wohnt seit drei Jahren in München." to "Mein Bruder wohnt seit drei Jahren in München.",
        "Ich freue mich auf das Wochenende." to "Ich freue mich auf das Wochenende.",
        // Capitalization and punctuation.
        "ich wohne in berlin" to "Ich wohne in Berlin.",
        "ich glaube das du gut bist" to "Ich glaube, dass du gut bist.",
        "wie geht es dir" to "Wie geht es dir?",
        "Kommst du morgen" to "Kommst du morgen?",
        "Wo wohnst du." to "Wo wohnst du?",
        "Wann beginnt der Film" to "Wann beginnt der Film?",
        "Du bist mein bester freund." to "Du bist mein bester Freund.",
        "Wir fahren mit dem Auto nach münchen." to "Wir fahren mit dem Auto nach München.",
        "Am montag habe ich deutschkurs." to "Am Montag habe ich Deutschkurs.",
        "Ich wünsche dir einen schönen tag." to "Ich wünsche dir einen schönen Tag.",
        "Wir treffen uns am Wochenende in hamburg" to "Wir treffen uns am Wochenende in Hamburg.",
        "Ich heiße Anna und ich komme aus Nepal" to "Ich heiße Anna und ich komme aus Nepal.",
        "Das Wetter ist heute sehr schön!!" to "Das Wetter ist heute sehr schön!",
        "Ich fahre morgen nach Wien , um meine Tante zu besuchen." to "Ich fahre morgen nach Wien, um meine Tante zu besuchen.",
        "Ich bin gestern nach Hause gegangen und habe gegessen" to "Ich bin gestern nach Hause gegangen und habe gegessen.",
        // Commas and subordinate clauses.
        "Ich lerne Deutsch weil ich in Berlin wohne." to "Ich lerne Deutsch, weil ich in Berlin wohne.",
        "Er sagt das er keine Zeit hat." to "Er sagt, dass er keine Zeit hat.",
        "Ich weiß, dass er kommt morgen." to "Ich weiß, dass er morgen kommt.",
        "Wenn ich Zeit habe ich besuche dich." to "Wenn ich Zeit habe, besuche ich dich.",
        // Articles, cases, conjugation, word order.
        "Ich habe ein Hund." to "Ich habe einen Hund.",
        "Der Frau ist nett." to "Die Frau ist nett.",
        "Das Mädchen spielt mit der Ball." to "Das Mädchen spielt mit dem Ball.",
        "Er gehen nach Hause." to "Er geht nach Hause.",
        "Ich möchte ein Kaffee trinken." to "Ich möchte einen Kaffee trinken.",
        "Heute ich gehe ins Kino." to "Heute gehe ich ins Kino.",
        "Gestern ich habe Pizza gegessen." to "Gestern habe ich Pizza gegessen.",
        "Ich habe kein Zeit." to "Ich habe keine Zeit.",
        "Ich gehe mit mein Bruder in die Schule." to "Ich gehe mit meinem Bruder in die Schule.",
        "Die Kinder spielt im Garten." to "Die Kinder spielen im Garten.",
        "Das ist der schönste Tag in mein Leben." to "Das ist der schönste Tag in meinem Leben.",
        "Ich danke dich für deine Hilfe." to "Ich danke dir für deine Hilfe.",
        "Ich habe gestern einen interessanten Buch gelesen." to "Ich habe gestern ein interessantes Buch gelesen.",
        // Spelling (ß, letters).
        "Ich weiss nicht, wo er ist." to "Ich weiß nicht, wo er ist.",
        "Die Strasse ist sehr lang." to "Die Straße ist sehr lang.",
        "Mein Vater arbeitet als Artzt." to "Mein Vater arbeitet als Arzt.",
    )

    @Test
    fun aiProofreadsFiftySentences() = runBlocking {
        assumeTrue("live AI test: pass -PliveAi=true", System.getProperty("liveAi") == "true")
        assertTrue(cases.size >= 50)
        val json = AppModule.json()
        val http = OkHttpClient.Builder().readTimeout(90, TimeUnit.SECONDS).callTimeout(120, TimeUnit.SECONDS).build()
        val proofreader = Proofreader(AiAssistant(AppModule.api(http, json), SettingsRepository(FakeDataStore()), json))
        // One sentence per line: the line breaks keep them apart, the batches keep requests few.
        val result = proofreader.check(cases.joinToString("\n") { it.first }, "B1")
        val e = result.error
        assertTrue("AI failed: ${(e as? AppException)?.text} / cause: ${e?.cause}", e == null)
        val got = result.check.corrected.split("\n")
        val wrong = cases.indices.filter { got[it] != cases[it].second }
        val report = wrong.joinToString("\n") { "  ${cases[it].first}  →  ${got[it]}   (expected ${cases[it].second})" }
        assertTrue("${cases.size - wrong.size}/${cases.size} as expected:\n$report", wrong.isEmpty())
    }
}
