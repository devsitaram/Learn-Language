package com.learn.deutsch.features.dashboard.media.listening

import androidx.annotation.StringRes
import com.learn.deutsch.R
import com.learn.deutsch.features.dashboard.media.newsArticles.clean
import com.learn.deutsch.features.dashboard.media.newsArticles.parseDate
import com.learn.deutsch.features.dashboard.media.video.CefrLevel
import kotlinx.serialization.Serializable
import org.w3c.dom.Element
import java.io.InputStream
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.random.Random

/** Hören's categories; [kind] tells the AI what kind of lesson to write (null: no AI lessons). */
enum class AudioCategory(@param:StringRes val label: Int, val kind: String?) {
    ALL(R.string.listen_cat_all, null),
    MUSIC(R.string.listen_cat_music, null),
    CONVERSATIONS(R.string.listen_cat_conversations, "a natural everyday dialogue between two people; start each line with the speaker's first name and a colon"),
    STORIES(R.string.listen_cat_stories, "a short story with a beginning, a middle and an end"),
    PODCASTS(R.string.listen_cat_podcasts, "a short podcast episode: one host talks to the listener about the topic"),
    NEWS(R.string.listen_cat_news, "a short, simple news report"),
    DAILY_LIFE(R.string.listen_cat_daily_life, "a person describing their day and habits around the topic"),
    VOCABULARY(R.string.listen_cat_vocabulary, "a text that introduces 8 useful words about the topic and uses each one twice"),
    GRAMMAR(R.string.listen_cat_grammar, "a text that uses one grammar point many times; name the grammar point in the descriptions"),
    PRONUNCIATION(R.string.listen_cat_pronunciation, "a pronunciation exercise: words, then short sentences, full of one tricky German sound; name the sound in the descriptions"),
    EXERCISES(R.string.listen_cat_exercises, "a listening comprehension text, then 3 questions about it, each followed by its answer"),
}

/** Where an item comes from: a podcast feed (Media3), an AI lesson (TTS file, Media3) or YouTube music. */
enum class AudioType(@param:StringRes val label: Int) {
    PODCAST(R.string.listen_type_podcast),
    LESSON(R.string.listen_type_lesson),
    MUSIC(R.string.listen_cat_music),
}

/**
 * One thing to listen to. [audioUrl] is an MP3 URL (podcasts), a file URI (AI lessons) or a
 * YouTube video id (music). Podcasts have no [transcript]/[translation]; AI lessons have both.
 */
@Serializable
data class AudioItem(
    val id: String,
    val type: AudioType,
    val titleDe: String,
    val titleEn: String = "",
    val descriptionDe: String = "",
    val descriptionEn: String = "",
    val audioUrl: String,
    val cover: String = "",
    val category: AudioCategory,
    val level: CefrLevel,
    val durationSec: Long = 0,
    val transcript: String = "",
    val translation: String = "",
    val source: String,
    val published: Long = 0,
) {
    fun matches(q: String) = q.isBlank() || listOf(titleDe, titleEn, descriptionDe, descriptionEn, source, transcript, translation)
        .any { it.contains(q.trim(), ignoreCase = true) }
}

/** Everything Hören keeps between runs (listening.json). Favourites, history and downloads are ids in [known]. */
@Serializable
data class ListeningLibrary(
    /** Null: the level chosen for videos. */
    val level: CefrLevel? = null,
    val category: AudioCategory = AudioCategory.ALL,
    /** Null: every type. */
    val type: AudioType? = null,
    val lessons: List<AudioItem> = emptyList(),
    val known: Map<String, AudioItem> = emptyMap(),
    val favorites: List<String> = emptyList(),
    /** Newest first. */
    val history: List<String> = emptyList(),
    /** Where each item was left, in ms (continue listening). */
    val positions: Map<String, Long> = emptyMap(),
    val completed: Set<String> = emptySet(),
    /** id → file path of the downloaded MP3. */
    val downloads: Map<String, String> = emptyMap(),
    val searches: List<String> = emptyList(),
    /** YouTube music searches of [musicDay] (one search costs 1% of the daily quota). */
    val musicDay: Long = -1,
    val music: Map<String, List<AudioItem>> = emptyMap(),
    val dailyDay: Long = -1,
    val dailyId: String = "",
    /** Highlight the sentence being read in the transcript. */
    val followAlong: Boolean = true,
)

/** A verified public podcast feed with MP3 episodes. [level] is the publisher's own rating, where it has one. */
data class PodcastFeed(val url: String, val source: String, val category: AudioCategory, val level: CefrLevel)

val PODCASTS = listOf(
    PodcastFeed("https://rss.dw.com/xml/DKpodcast_lgn_de", "DW Langsam gesprochene Nachrichten", AudioCategory.NEWS, CefrLevel.B1),
    PodcastFeed("https://rss.dw.com/xml/DKpodcast_wortderwoche_de", "DW Wort der Woche", AudioCategory.VOCABULARY, CefrLevel.B1),
    PodcastFeed("https://slowgerman.com/feed/podcast/", "Slow German", AudioCategory.PODCASTS, CefrLevel.B1),
    PodcastFeed("https://rss.dw.com/xml/DKpodcast_alltagsdeutsch_de", "DW Alltagsdeutsch", AudioCategory.DAILY_LIFE, CefrLevel.C1),
    PodcastFeed("https://www.deutschlandfunk.de/podcast-nachrichten.1257.de.podcast.xml", "Deutschlandfunk Nachrichten", AudioCategory.NEWS, CefrLevel.C1),
    // Not BR radioWissen: its feed is 13 MB (every episode ever), ~30 s to load.
)

/** Episodes of a podcast RSS feed, newest [max]; items without an audio enclosure are skipped. */
fun parsePodcast(input: InputStream, feed: PodcastFeed, max: Int = 20): List<AudioItem> {
    val doc = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = false; isCoalescing = true }
        .newDocumentBuilder().parse(input)
    val channel = doc.getElementsByTagName("channel").item(0) as? Element
    val channelCover = channel?.let { c ->
        (c.getElementsByTagName("itunes:image").item(0) as? Element)?.getAttribute("href")?.takeIf { it.isNotBlank() }
            ?: c.child("image")?.text("url")
    }.orEmpty()
    val items = doc.getElementsByTagName("item")
    return (0 until items.length).asSequence().mapNotNull { i ->
        val item = items.item(i) as Element
        val enclosure = item.getElementsByTagName("enclosure").item(0) as? Element ?: return@mapNotNull null
        val url = enclosure.getAttribute("url").trim()
        if (!url.startsWith("http") || !enclosure.getAttribute("type").startsWith("audio")) return@mapNotNull null
        val title = clean(item.text("title"))
        if (title.isBlank()) return@mapNotNull null
        AudioItem(
            id = url,
            type = AudioType.PODCAST,
            titleDe = title,
            descriptionDe = clean(item.text("description").ifBlank { item.text("itunes:summary") }).take(400),
            audioUrl = url,
            cover = (item.getElementsByTagName("itunes:image").item(0) as? Element)?.getAttribute("href")
                ?.takeIf { it.startsWith("http") } ?: channelCover,
            category = feed.category,
            level = feed.level,
            durationSec = parseDuration(item.text("itunes:duration")),
            source = feed.source,
            published = parseDate(item.text("pubDate")),
        )
    }.take(max).toList()
}

private fun Element.text(tag: String): String = getElementsByTagName(tag).item(0)?.textContent.orEmpty()

private fun Element.child(tag: String): Element? =
    (0 until childNodes.length).map { childNodes.item(it) }.firstOrNull { it is Element && it.tagName == tag } as? Element

/** "1:02:03", "05:12" or "312" → seconds; 0 when unknown. */
internal fun parseDuration(s: String): Long =
    s.trim().split(':').map { it.toLongOrNull() ?: return 0 }.fold(0L) { total, part -> total * 60 + part }

/**
 * The order Hören suggests [items] in: level-matched ones not played [recent]ly first, the types
 * taking turns (podcast, lesson, music, …) so the list is mixed; then the rest. Never drops an item,
 * so there is always something to play.
 */
fun recommend(items: List<AudioItem>, level: CefrLevel, recent: Set<String>, random: Random): List<AudioItem> {
    val [first, rest] = items.shuffled(random).partition { level.accepts(it.level) && it.id !in recent }
    return interleave(first) + interleave(rest)
}

private fun interleave(items: List<AudioItem>): List<AudioItem> {
    val queues = items.groupBy { it.type }.values.map { ArrayDeque(it) }
    return buildList { while (queues.any { it.isNotEmpty() }) queues.forEach { q -> q.removeFirstOrNull()?.let(::add) } }
}

// ---------------------------------------------------------------- follow along and quiz

/** Playback speeds the player steps through. */
val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)

/** The transcript as sentences (and lines), for Follow Along. */
fun sentences(text: String): List<String> =
    text.split(Regex("(?<=[.!?…])\\s+|\\n+")).map { it.trim() }.filter { it.isNotEmpty() }

/**
 * The sentence being read at [fraction] (0..1) of the audio.
 * ponytail: a TTS file has no timings, so each sentence's share of the audio is estimated from its
 * share of the characters; recording sentence by sentence would make it exact.
 */
fun sentenceAt(sentences: List<String>, fraction: Float): Int {
    val total = sentences.sumOf { it.length + 1 }
    var end = 0
    sentences.forEachIndexed { i, s ->
        end += s.length + 1
        if (fraction * total < end) return i
    }
    return sentences.lastIndex
}

/** Where sentence [index] starts, as a fraction of the audio (inverse of [sentenceAt]). */
fun sentenceStart(sentences: List<String>, index: Int): Float =
    sentences.take(index).sumOf { it.length + 1 }.toFloat() / sentences.sumOf { it.length + 1 }.coerceAtLeast(1)

/**
 * Default music searches; one is picked per day. Mainstream genres only: open searches like
 * "Liedermacher" also returned political channels.
 */
val MUSIC_QUERIES = listOf(
    "Deutsch lernen mit Liedern", "deutsche Popmusik", "deutsche Musik Hits",
    "deutsche Indie Musik", "deutsche Rockmusik", "Kinderlieder Deutsch",
)
