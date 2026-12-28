package com.learn.deutsch.features.settings.moreDetails.grammar

import androidx.annotation.StringRes
import com.learn.deutsch.R
import kotlinx.serialization.Serializable
import java.util.TimeZone

/** CEFR levels, in learning order. A level opens once every lesson of the one before is done. */
@Serializable
enum class GrammarLevel(@StringRes val label: Int, val file: String) {
    A1(R.string.grammar_level_a1, "grammar/a1.json"),
    A2(R.string.grammar_level_a2, "grammar/a2.json"),
    B1(R.string.grammar_level_b1, "grammar/b1.json"),
    B2(R.string.grammar_level_b2, "grammar/b2.json"),
    C1(R.string.grammar_level_c1, "grammar/c1.json"),
    C2(R.string.grammar_level_c2, "grammar/c2.json"),
}

/**
 * One grammar topic, loaded from `assets/grammar/<level>.json`. A topic whose content is not
 * written yet has only [id] and [title] ([ready] is false): it is listed but cannot be opened.
 */
@Serializable
data class GrammarLesson(
    val id: String,
    val title: String,
    /** Simple explanation in Nepali. */
    val ne: String = "",
    /** The same explanation in English. */
    val en: String = "",
    /** The rule, in German terms. */
    val rule: String = "",
    /** Sentence pattern, e.g. "Subjekt + Verb (Position 2) + …". */
    val formula: String = "",
    /** When and why to use it. */
    val usage: String = "",
    val tables: List<GrammarTable> = emptyList(),
    val examples: List<GrammarExample> = emptyList(),
    val mistakes: List<GrammarMistake> = emptyList(),
    /** Exceptions and important notes. */
    val notes: List<String> = emptyList(),
    /** Ordered easy → hard. */
    val exercises: List<Exercise> = emptyList(),
) {
    val ready: Boolean get() = examples.isNotEmpty() && exercises.isNotEmpty()
}

@Serializable
data class GrammarTable(val headers: List<String>, val rows: List<List<String>>)

@Serializable
data class GrammarExample(val de: String, val en: String, val ne: String)

@Serializable
data class GrammarMistake(val wrong: String, val right: String, val why: String)

@Serializable
enum class ExerciseType(@StringRes val label: Int, val typed: Boolean) {
    MCQ(R.string.grammar_ex_mcq, typed = false),
    ARTICLE(R.string.grammar_ex_article, typed = false),
    FILL(R.string.grammar_ex_fill, typed = true),
    /** [Exercise.options] are the words in random order; tap them to build the sentence. */
    ARRANGE(R.string.grammar_ex_arrange, typed = false),
    CORRECT(R.string.grammar_ex_correct, typed = true),
    TO_GERMAN(R.string.grammar_ex_to_german, typed = true),
    FROM_GERMAN(R.string.grammar_ex_from_german, typed = false),
}

@Serializable
data class Exercise(
    val type: ExerciseType,
    val prompt: String,
    val answer: String,
    /** Choices (MCQ, ARTICLE, FROM_GERMAN) or the shuffled words (ARRANGE). */
    val options: List<String> = emptyList(),
    /** Other answers that are also right (typed exercises). */
    val accepted: List<String> = emptyList(),
    /** Why the answer is right; shown after every check. */
    val explanation: String,
)

/** The learner's progress, saved in `grammar.json`. */
@Serializable
data class GrammarProgress(
    val completed: Set<String> = emptySet(),
    /** Best final-quiz score per lesson, 0–100. */
    val scores: Map<String, Int> = emptyMap(),
    val correct: Int = 0,
    val wrong: Int = 0,
    /** Wrong answers per lesson (practice and quiz): the topics that need improvement. */
    val mistakes: Map<String, Int> = emptyMap(),
    /** A lesson id, or "<lesson id>#<example index>" for one example. */
    val bookmarks: Set<String> = emptySet(),
    /** The lesson opened last, for "Continue". */
    val last: String? = null,
    /** Days (epoch days) with at least one answer, for the streak. */
    val days: Set<Long> = emptySet(),
) {
    val accuracy: Int get() = if (correct + wrong == 0) 0 else correct * 100 / (correct + wrong)
}

const val PASS_SCORE = 70

/**
 * Single spaces, no punctuation, first letter in any case: "ich bin  müde." matches "Ich bin müde".
 * The rest stays case-sensitive, because German capitals matter (Ihr ≠ ihr, Essen ≠ essen).
 */
fun normalizeAnswer(s: String): String =
    s.replace(Regex("[.,!?;:„“\"']"), " ").trim().replace(Regex("\\s+"), " ").replaceFirstChar { it.lowercaseChar() }

fun isCorrect(exercise: Exercise, input: String): Boolean =
    (listOf(exercise.answer) + exercise.accepted).any { normalizeAnswer(it) == normalizeAnswer(input) }

/** Every lesson in learning order (A1 first). */
fun ordered(lessons: Map<GrammarLevel, List<GrammarLesson>>): List<GrammarLesson> =
    GrammarLevel.entries.flatMap { lessons[it].orEmpty() }

/** Today as days since 1970 in the device's time zone (java.time needs API 26). */
fun epochDay(now: Long = System.currentTimeMillis()): Long =
    (now + TimeZone.getDefault().getOffset(now)) / 86_400_000L

/** Consecutive days with activity, ending today (or yesterday, so the streak lasts until tonight). */
fun streak(days: Set<Long>, today: Long): Int {
    var day = if (today in days) today else today - 1
    var n = 0
    while (day in days) { n++; day-- }
    return n
}

/** The highest level with any completed lesson, or A1. */
fun currentLevel(lessons: Map<GrammarLevel, List<GrammarLesson>>, completed: Set<String>): GrammarLevel =
    GrammarLevel.entries.lastOrNull { level -> lessons[level].orEmpty().any { it.id in completed } } ?: GrammarLevel.A1

/** Topics with the most wrong answers or a weak quiz score, worst first. */
fun weakTopics(order: List<GrammarLesson>, p: GrammarProgress, max: Int = 3): List<GrammarLesson> =
    order.filter { (p.mistakes[it.id] ?: 0) >= 3 || (p.scores[it.id] ?: 100) < 80 }
        .sortedByDescending { (p.mistakes[it.id] ?: 0) - (p.scores[it.id] ?: 100) }
        .take(max)
