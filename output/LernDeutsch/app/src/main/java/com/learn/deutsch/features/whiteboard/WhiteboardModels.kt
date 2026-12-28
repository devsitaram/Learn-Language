package com.learn.deutsch.features.whiteboard

import kotlinx.serialization.Serializable

/** One touch sample of a handwritten stroke: position in px and time in ms (ML Kit uses both). */
@Serializable
data class InkPoint(val x: Float, val y: Float, val t: Long)

/** A pen stroke as drawn: its points, ARGB [color] and [width] in px. */
@Serializable
data class InkStroke(val points: List<InkPoint>, val color: Long, val width: Float)

/** A saved notebook page: typed/recognized [text] and the handwriting [strokes]. */
@Serializable
data class WhiteboardNote(
    val id: Long,
    val title: String,
    val text: String = "",
    val strokes: List<InkStroke> = emptyList(),
    val updatedAt: Long = id,
)

/** One mistake found (by the AI or the app's own German rules), with everything the learner needs to understand it. */
@Serializable
data class WritingMistake(
    /** The wrong words exactly as written. */
    val original: String = "",
    /** What replaces [original] (may add punctuation, e.g. "berlin" → "Berlin."). */
    val corrected: String = "",
    /** Other fitting replacements when more than one works (e.g. "Hallo" / "Halle"), offered beside [corrected]. */
    val options: List<String> = emptyList(),
    /** One of [MISTAKE_CATEGORIES]. */
    val category: String = "",
    /** Short, simple explanation in English. */
    val explanation: String = "",
    /** The German grammar rule behind it, e.g. "Akkusativ after 'haben'". */
    val rule: String = "",
    /** Grammar topic for the statistics: one of [GRAMMAR_TOPICS] (e.g. "articles"). */
    val topic: String = "",
    /** English meaning of the corrected words. */
    val english: String = "",
    /** The same explanation in Nepali. */
    val nepali: String = "",
    val examples: List<String> = emptyList(),
    /** "high", "medium" or "low". */
    val confidence: String = "high",
    /** A style improvement, not an error: never counted as a mistake or taken by "Accept all". */
    val optional: Boolean = false,
    /** Where [original] starts in the checked text; set by the app (never trusted from the AI). */
    val start: Int = -1,
)

/** The check of a text: the whole [corrected] text (every real mistake fixed) and each mistake; empty [mistakes]: all correct. */
@Serializable
data class WritingCheck(
    val corrected: String = "",
    val mistakes: List<WritingMistake> = emptyList(),
    /** One encouraging sentence for the learner. */
    val praise: String = "",
    /** English translation of the corrected text. */
    val english: String = "",
    /** Only the app's own rules ran (AI unavailable): "no mistakes" isn't a full check. */
    val basic: Boolean = false,
)

/** The AI's check of one sentence (validated by [validateSentence] before use). */
@Serializable
data class SentenceCheck(
    val corrected: String = "",
    val english: String = "",
    val mistakes: List<WritingMistake> = emptyList(),
)

/** What the AI gets: the sentences to check and the whole text they come from. */
@Serializable
data class ProofreadInput(val context: String, val sentences: List<String>)

/** The AI's reply: one [SentenceCheck] per sentence sent, in the same order. */
@Serializable
data class ProofreadReply(val sentences: List<SentenceCheck> = emptyList())

val MISTAKE_CATEGORIES = listOf("capitalization", "punctuation", "grammar", "spelling", "structure")

/** A mistake kept for review in History, with when and in which text it was made. */
@Serializable
data class SavedMistake(val mistake: WritingMistake, val at: Long, val accepted: Boolean)

/** Everything the Whiteboard keeps on the phone (one JSON file). */
@Serializable
data class WhiteboardData(
    val notes: List<WhiteboardNote> = emptyList(),
    val mistakes: List<SavedMistake> = emptyList(),
    val level: String = "A1",
    /** Day (epoch day) → words written that day. */
    val wordsByDay: Map<Long, Int> = emptyMap(),
    /** The unfinished page, restored when the screen opens again. */
    val draft: WhiteboardNote? = null,
)

/** Topics the AI tags mistakes with, so History can show what needs practice. */
val GRAMMAR_TOPICS = listOf(
    "spelling", "capitalization", "punctuation", "commas", "articles", "conjugation", "cases",
    "prepositions", "adjective endings", "word order", "modal verbs", "tenses", "negation",
    "plural", "subordinate clauses", "questions", "vocabulary",
)

val CEFR_LEVELS = listOf("A1", "A2", "B1", "B2", "C1", "C2")

/** Words in [text], counting German letters (ä, ö, ü, ß) as word characters. */
fun wordCount(text: String) = Regex("[\\p{L}\\p{N}]+").findAll(text).count()

/** Sentences in [text]: runs ending in . ! ? (or the unfinished last one). */
fun sentenceCount(text: String) = text.split(Regex("[.!?]+")).count { it.isNotBlank() }
