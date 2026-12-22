package com.learn.deutsch.features.dashboard.media.video

import com.learn.deutsch.utils.core.Language
import kotlinx.serialization.Serializable
import kotlin.math.abs

/** CEFR level the videos are chosen for; [MORE] means general learning content of any level. */
enum class CefrLevel(val label: String) {
    A1("A1"), A2("A2"), B1("B1"), B2("B2"), C1("C1"), C2("C2"), MORE("More");

    /** Levels a video may have to be shown at this level: this one and its neighbours. */
    fun accepts(other: CefrLevel?): Boolean =
        this == MORE || other == null || other == MORE || abs(other.ordinal - ordinal) <= 1

    companion object {
        fun parse(text: String?): CefrLevel? =
            entries.firstOrNull { it != MORE && it.label.equals(text?.trim(), true) }
    }
}

/** A video that passed the learning-content checks, with what the app knows about it. */
@Serializable
data class LearningVideo(
    val id: String,
    val title: String,
    val channel: String,
    val description: String,
    val thumbnail: String,
    val durationSec: Int,
    val language: Language,
    /** The level the AI judged the video to be; null when the AI check was not available. */
    val level: CefrLevel?,
    val topic: String,
    /** Why it suits the selected level (from the AI check), empty when not AI-checked. */
    val why: String,
    val captions: Boolean,
    /** Found as a Short (listed under "Shorts & Reels" in History and Saved). */
    val short: Boolean = false,
) {
    /** A Short or Reel: found as one, tagged #shorts, or at most a minute long (older saves lack [short]). */
    val isShort get() = short || durationSec in 1..60 || "#short" in "$title $description".lowercase()
}

/** Where the learner is in a video and how long they have watched it in total. */
@Serializable
data class VideoProgress(
    val positionSec: Int = 0,
    val watchedSec: Int = 0,
    val completed: Boolean = false
)

/**
 * Everything the Videos tab remembers: the chosen language and level, auto-next, each played or
 * saved video, playback progress, favourites, "watch later", the recently watched videos and
 * studied topics (newest first) and the total learning time.
 */
@Serializable
data class VideoLibrary(
    val language: Language = Language.GERMAN,
    val level: CefrLevel = CefrLevel.A1,
    val autoNext: Boolean = false,
    val videos: Map<String, LearningVideo> = emptyMap(),
    val progress: Map<String, VideoProgress> = emptyMap(),
    val favorites: List<String> = emptyList(),
    val later: List<String> = emptyList(),
    val recent: List<String> = emptyList(),
    val topics: List<String> = emptyList(),
    val totalSec: Int = 0,
) {
    /** Videos watched for at least half a minute (or finished). */
    val watchedCount: Int get() = progress.values.count { it.completed || it.watchedSec >= 30 }
    val completedCount: Int get() = progress.values.count { it.completed }
}

enum class CaptionMode { OFF, ORIGINAL, ENGLISH }

/** Lists the learner can switch between under the player. */
enum class VideoList { FOUND, SHORTS, RECENT, SAVED }

/**
 * What a learner of [language] at [level] typically studies, in the order of a course. Used as
 * search topics for recommendations when the learner hasn't searched for anything.
 */
fun curriculum(language: Language, level: CefrLevel): List<String> = when (language) {
    Language.GERMAN -> when (level) {
        CefrLevel.A1 -> listOf(
            "Begrüßung und sich vorstellen",
            "Alphabet",
            "Zahlen",
            "Wochentage und Monate",
            "Familie",
            "Essen und Trinken",
            "Artikel der die das",
            "Nominativ Akkusativ",
            "Alltagsgespräche",
            "Hörverstehen für Anfänger",
            "langsames Deutsch",
        )

        CefrLevel.A2 -> listOf(
            "Tagesablauf", "Einkaufen", "Reisen", "Perfekt", "Modalverben", "Dativ",
            "Personen und Orte beschreiben", "Hörverstehen A2",
        )

        CefrLevel.B1 -> listOf(
            "Gespräche im Alltag",
            "Kommunikation am Arbeitsplatz",
            "Grammatik B1",
            "Meinung äußern",
            "Geschichten erzählen",
            "Hörverstehen B1",
            "Nachrichten in einfacher Sprache",
        )

        CefrLevel.B2 -> listOf(
            "Gespräche B2",
            "berufliche Kommunikation",
            "Grammatik B2 Konjunktiv Passiv",
            "Interviews",
            "Diskussion",
            "Dokumentation",
        )

        CefrLevel.C1, CefrLevel.C2 -> listOf(
            "Muttersprachler Gespräch",
            "Vorlesung",
            "Präsentation",
            "Nachrichten Analyse",
            "Dokumentation",
            "Interview Debatte",
            "Redewendungen",
            "Aussprache fortgeschritten",
        )

        CefrLevel.MORE -> listOf(
            "Deutsch lernen",
            "Easy German",
            "Deutsch Podcast",
            "Grammatik",
            "Wortschatz"
        )
    }

    else -> when (level) {
        CefrLevel.A1 -> listOf(
            "greetings and introductions",
            "alphabet",
            "numbers",
            "days and months",
            "family",
            "food and drinks",
            "basic grammar",
            "everyday conversations",
            "listening practice for beginners",
            "slow English",
        )

        CefrLevel.A2 -> listOf(
            "daily routine",
            "shopping",
            "travel",
            "past simple",
            "modal verbs",
            "describing people and places",
            "listening A2",
        )

        CefrLevel.B1 -> listOf(
            "real life conversations",
            "workplace English",
            "intermediate grammar",
            "giving opinions",
            "storytelling",
            "listening B1",
            "news in simple English",
        )

        CefrLevel.B2 -> listOf(
            "advanced conversations",
            "business English",
            "advanced grammar",
            "interviews",
            "discussion and debate",
            "documentary",
        )

        CefrLevel.C1, CefrLevel.C2 -> listOf(
            "native speaker conversation",
            "lecture",
            "presentation",
            "news analysis",
            "documentary",
            "interview debate",
            "idioms",
            "advanced pronunciation",
        )

        CefrLevel.MORE -> listOf(
            "learn English",
            "English podcast",
            "English grammar",
            "English vocabulary"
        )
    }
}

/** The YouTube search for [topic]: always about learning the language, at the level. */
fun searchQuery(language: Language, level: CefrLevel, topic: String): String {
    val lvl = if (level == CefrLevel.MORE) "" else level.label
    val base = if (language == Language.GERMAN) "Deutsch lernen $lvl" else "learn English $lvl"
    return "$base ${topic.trim()}".replace(Regex("\\s+"), " ").trim()
}
