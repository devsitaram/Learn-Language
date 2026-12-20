package com.learn.deutsch

import com.learn.deutsch.features.dashboard.media.listening.AudioCategory
import com.learn.deutsch.features.dashboard.media.listening.AudioItem
import com.learn.deutsch.features.dashboard.media.listening.AudioType
import com.learn.deutsch.features.dashboard.media.listening.PODCASTS
import com.learn.deutsch.features.dashboard.media.listening.parseDuration
import com.learn.deutsch.features.dashboard.media.listening.parsePodcast
import com.learn.deutsch.features.dashboard.media.listening.recommend
import com.learn.deutsch.features.dashboard.media.listening.sentenceAt
import com.learn.deutsch.features.dashboard.media.listening.sentenceStart
import com.learn.deutsch.features.dashboard.media.listening.sentences
import com.learn.deutsch.features.dashboard.media.video.CefrLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class ListeningTest {
    private val rss = """
        <rss xmlns:itunes="http://www.itunes.com/dtds/podcast-1.0.dtd"><channel>
          <title>DW</title><itunes:image href="https://dw.com/cover.jpg"/>
          <item><title>Nachrichten &amp; mehr</title><description>&lt;p&gt;Langsam&lt;/p&gt;</description>
            <enclosure url="https://dw.com/a.mp3" type="audio/mpeg" length="1"/><itunes:duration>05:12</itunes:duration>
            <pubDate>Mon, 14 Dec 2026 10:00:00 GMT</pubDate></item>
          <item><title>Nur Text</title></item>
          <item><title>Video</title><enclosure url="https://dw.com/v.mp4" type="video/mp4"/></item>
        </channel></rss>
    """.trimIndent()

    @Test
    fun podcastFeedKeepsOnlyAudioEpisodes() {
        val items = parsePodcast(rss.byteInputStream(), PODCASTS.first())
        assertEquals(1, items.size)
        val a = items.single()
        assertEquals("Nachrichten & mehr", a.titleDe)
        assertEquals("Langsam", a.descriptionDe)
        assertEquals("https://dw.com/a.mp3", a.audioUrl)
        assertEquals("https://dw.com/cover.jpg", a.cover)
        assertEquals(312L, a.durationSec)
        assertTrue(a.published > 0)
        assertEquals("", a.transcript) // podcasts have none
    }

    @Test
    fun durations() {
        assertEquals(3723L, parseDuration("1:02:03"))
        assertEquals(312L, parseDuration("312"))
        assertEquals(0L, parseDuration(""))
        assertEquals(0L, parseDuration("abc"))
    }

    @Test
    fun followAlongMapsAudioPositionToSentence() {
        val s = sentences("Anna: Hallo! Wie geht's?\nBen: Gut. Danke… und dir?")
        assertEquals(listOf("Anna: Hallo!", "Wie geht's?", "Ben: Gut.", "Danke…", "und dir?"), s)
        assertEquals(0, sentenceAt(s, 0f))
        assertEquals(s.lastIndex, sentenceAt(s, 1f))
        // A sentence's start maps back to that sentence.
        s.indices.forEach { assertEquals(it, sentenceAt(s, sentenceStart(s, it) + 0.001f)) }
    }

    private fun item(id: String, type: AudioType, level: CefrLevel) =
        AudioItem(id, type, id, audioUrl = "x", category = AudioCategory.NEWS, level = level, source = "s")

    @Test
    fun recommendationsMatchLevelAvoidRecentMixTypesAndDropNothing() {
        val items = listOf(
            item("p1", AudioType.PODCAST, CefrLevel.A2), item("p2", AudioType.PODCAST, CefrLevel.A1),
            item("l1", AudioType.LESSON, CefrLevel.A1), item("l2", AudioType.LESSON, CefrLevel.A1),
            item("hard", AudioType.PODCAST, CefrLevel.C1), item("heard", AudioType.LESSON, CefrLevel.A1),
        )
        val list = recommend(items, CefrLevel.A1, recent = setOf("heard"), random = Random(1))
        assertEquals(items.size, list.size)
        assertEquals(setOf("p1", "p2", "l1", "l2"), list.take(4).map { it.id }.toSet())
        assertTrue(list[0].type != list[1].type) // mixed
        assertEquals(setOf("hard", "heard"), list.drop(4).map { it.id }.toSet())
    }
}
