package com.learn.deutsch

import com.learn.deutsch.ai.VideoReview
import com.learn.deutsch.ai.VideoVerdict
import com.learn.deutsch.utils.core.Language
import com.learn.deutsch.features.dashboard.media.video.CefrLevel
import com.learn.deutsch.features.dashboard.media.video.LearningVideo
import com.learn.deutsch.features.dashboard.media.video.YtVideo
import com.learn.deutsch.features.dashboard.media.video.clock
import com.learn.deutsch.features.dashboard.media.video.isoSeconds
import com.learn.deutsch.features.dashboard.media.video.learningCandidates
import com.learn.deutsch.features.dashboard.media.video.reviewed
import com.learn.deutsch.features.dashboard.media.video.searchQuery
import org.junit.Assert.assertEquals
import org.junit.Test

class VideoTest {
    private fun video(id: String, title: String, vararg changes: (YtVideo) -> YtVideo) =
        changes.fold(YtVideo(id, title, channel = "Channel", description = "")) { v, c -> c(v) }

    @Test
    fun onlyLearningVideosOfTheLanguageAndLevelPass() {
        val videos = listOf(
            video("ok", "Deutsch lernen A1: Begrüßung"),
            video("en", "Learn English A1 greetings"),
            video("music", "Deutsch lernen mit Musik", { it.copy(categoryId = "10") }),
            video("game", "German Minecraft let's play"),
            video("short", "Deutsch lernen A1", { it.copy(durationSec = 40) }),
            video("hard", "Deutsch C1 Prüfung Hörverstehen"),
            video("spanish", "Aprender alemán A1", { it.copy(audioLanguage = "es") }),
            video("vlog", "Mein Tag in Berlin"),
            video("private", "Deutsch lernen A1 Zahlen", { it.copy(embeddable = false) }),
            video("explained", "Learn German A1 numbers", { it.copy(audioLanguage = "en") }),
        )
        assertEquals(listOf("ok", "explained"), learningCandidates(videos, Language.GERMAN, CefrLevel.A1).map { it.id })
        assertEquals(listOf("en"), learningCandidates(videos, Language.ENGLISH, CefrLevel.A1).map { it.id })
    }

    @Test
    fun nativeFactualVideosOnlyFromC1() {
        val doku = video("doku", "Die Geschichte der Berliner Mauer", { it.copy(audioLanguage = "de", categoryId = "27") })
        assertEquals(listOf("doku"), learningCandidates(listOf(doku), Language.GERMAN, CefrLevel.C1).map { it.id })
        assertEquals(emptyList<String>(), learningCandidates(listOf(doku), Language.GERMAN, CefrLevel.A2).map { it.id })
    }

    @Test
    fun theAiKeepsOnlyRelevantVideosNearTheLevelExactLevelFirst() {
        val candidates = listOf(video("a", "Deutsch A2"), video("b", "Deutsch A1"), video("c", "Deutsch C1"), video("d", "Vlog"))
        val review = VideoReview(
            listOf(
                VideoVerdict("a", keep = true, level = "A2", why = "close"),
                VideoVerdict("c", keep = true, level = "C1"),
                VideoVerdict("d", keep = false),
                VideoVerdict("b", keep = true, level = "A1", why = "exact"),
                VideoVerdict("x", keep = true, level = "A1"), // not a candidate: never shown
            )
        )
        val shown = reviewed(candidates, review, Language.GERMAN, CefrLevel.A1, "Zahlen")
        assertEquals(listOf("b", "a"), shown.map { it.id })
        assertEquals("exact", shown.first().why)
        // Without an AI: the keyword-checked videos, not AI-checked (no level, no reason).
        assertEquals(4, reviewed(candidates, null, Language.GERMAN, CefrLevel.A1, "Zahlen").count { it.level == null && it.why.isEmpty() })
    }

    @Test
    fun durationsQueriesAndClock() {
        assertEquals(3723, isoSeconds("PT1H2M3S"))
        assertEquals(45, isoSeconds("PT45S"))
        assertEquals(0, isoSeconds("P0D"))
        assertEquals("Deutsch lernen A1 Zahlen", searchQuery(Language.GERMAN, CefrLevel.A1, " Zahlen "))
        assertEquals("learn English podcast", searchQuery(Language.ENGLISH, CefrLevel.MORE, "podcast"))
        assertEquals("1:15", clock(75f))
        assertEquals("1:01:40", clock(3700f))
    }

    @Test
    fun isShort() {
        val v = LearningVideo("a", "Das Alphabet", "c", "", "", 240, Language.GERMAN, null, "", "", false)
        assertEquals(false, v.isShort)
        assertEquals(true, v.copy(short = true).isShort)
        assertEquals(true, v.copy(durationSec = 23).isShort)
        assertEquals(true, v.copy(title = "Grammar tips #Shorts").isShort)
    }
}
