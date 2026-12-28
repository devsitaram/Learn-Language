package com.learn.deutsch

import com.learn.deutsch.features.dashboard.media.video.YtVideo
import com.learn.deutsch.features.dashboard.media.video.shortCandidates
import com.learn.deutsch.features.dashboard.media.video.shortsQueries
import com.learn.deutsch.utils.core.Language
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShortsTest {
    private fun v(id: String, title: String, sec: Int = 40, audio: String? = "de") =
        YtVideo(id, title, "channel", "", audioLanguage = audio, durationSec = sec)

    @Test
    fun keepsOnlyShortClipsAboutTheLanguage() {
        val videos = listOf(
            v("ok", "3 lustige deutsche Wörter #shorts"),
            v("long", "Deutsch lernen A1", sec = 600),
            v("other", "Learn English fast #shorts", audio = "en"),
            v("music", "Deutsch rap music video #shorts"),
            v("topic", "Cat fails #shorts"),
        )
        assertEquals(listOf("ok"), shortCandidates(videos, Language.GERMAN).map { it.id })
    }

    @Test
    fun queriesMatchTheLanguage() {
        assertTrue(shortsQueries(Language.GERMAN).all { "german" in it.lowercase() || "deutsch" in it.lowercase() })
        assertTrue(shortsQueries(Language.ENGLISH).all { "english" in it.lowercase() })
    }
}
