package com.learn.deutsch.features.conversation.exam

import androidx.annotation.StringRes
import com.learn.deutsch.R
import com.learn.deutsch.utils.core.Language
import kotlinx.serialization.Serializable
import java.text.Normalizer

/** The four skills every exam here tests. German exams name them Hören, Lesen, Schreiben, Sprechen. */
enum class Skill(@StringRes val label: Int, @StringRes val germanLabel: Int) {
    LISTENING(R.string.exam_listening, R.string.exam_hoeren),
    READING(R.string.exam_reading, R.string.exam_lesen),
    WRITING(R.string.exam_writing, R.string.exam_schreiben),
    SPEAKING(R.string.exam_speaking, R.string.exam_sprechen),
}

/**
 * The practice exams offered. [levels] are CEFR levels to choose from (German exams); English
 * exams use a difficulty instead. [passPercent] is a practice pass mark (Goethe asks for 60 % per
 * module); null where the real exam has no pass/fail (IELTS, PTE report a score).
 */
enum class ExamKind(
    val language: Language,
    @StringRes val title: Int,
    @StringRes val description: Int,
    val levels: List<String>,
    val sections: List<Skill>,
    val passPercent: Int?,
    /** The task formats of this exam: the AI uses them and labels every task with one. */
    val formats: List<String>,
) {
    IELTS_ACADEMIC(
        Language.ENGLISH,
        R.string.exam_ielts_academic,
        R.string.exam_ielts_academic_desc,
        emptyList(),
        listOf(Skill.LISTENING, Skill.READING, Skill.WRITING, Skill.SPEAKING),
        null,
        listOf(
            "IELTS: Multiple Choice", "IELTS: True / False / Not Given", "IELTS: Matching Headings",
            "IELTS: Sentence Completion", "IELTS: Short Answer Questions", "IELTS: Academic Writing Task 1",
            "IELTS: Academic Essay Task 2", "IELTS: Speaking Parts 1–3",
        ),
    ),
    IELTS_GENERAL(
        Language.ENGLISH,
        R.string.exam_ielts_general,
        R.string.exam_ielts_general_desc,
        emptyList(),
        listOf(Skill.LISTENING, Skill.READING, Skill.WRITING, Skill.SPEAKING),
        null,
        listOf(
            "IELTS: Multiple Choice", "IELTS: True / False / Not Given", "IELTS: Matching Information",
            "IELTS: Sentence Completion", "IELTS: General Training Reading", "IELTS: Letter Writing Task 1",
            "IELTS: Essay Writing Task 2", "IELTS: Speaking Parts 1–3",
        ),
    ),
    PTE(
        Language.ENGLISH, R.string.exam_pte, R.string.exam_pte_desc, emptyList(),
        listOf(Skill.SPEAKING, Skill.WRITING, Skill.READING, Skill.LISTENING), null,
        listOf(
            "PTE: Read Aloud", "PTE: Repeat Sentence", "PTE: Describe Image", "PTE: Retell Lecture",
            "PTE: Answer Short Question", "PTE: Summarize Written Text", "PTE: Write Essay",
            "PTE: Reading Fill in the Blanks", "PTE: Re-order Paragraphs", "PTE: Summarize Spoken Text",
            "PTE: Write from Dictation",
        ),
    ),
    ENGLISH_MIXED(
        Language.ENGLISH,
        R.string.exam_english_mixed,
        R.string.exam_english_mixed_desc,
        emptyList(),
        listOf(Skill.LISTENING, Skill.READING, Skill.WRITING, Skill.SPEAKING),
        null,
        listOf(
            "IELTS: True / False / Not Given", "IELTS: Matching Headings", "IELTS: Essay Writing",
            "PTE: Read Aloud", "PTE: Repeat Sentence", "PTE: Describe Image", "PTE: Write from Dictation",
        ),
    ),
    GOETHE(
        Language.GERMAN,
        R.string.exam_goethe,
        R.string.exam_goethe_desc,
        listOf("A1", "A2", "B1", "B2", "C1", "C2"),
        listOf(Skill.LISTENING, Skill.READING, Skill.WRITING, Skill.SPEAKING),
        60,
        listOf(
            "Goethe: Hören", "Goethe: Lesen", "Goethe: Schreiben", "Goethe: Sprechen", "Goethe: Dialoge",
            "Goethe: E-Mail schreiben", "Goethe: Präsentation", "Goethe: Gemeinsam etwas planen",
        ),
    ),
    VHS(
        Language.GERMAN,
        R.string.exam_vhs,
        R.string.exam_vhs_desc,
        listOf("A1", "A2", "B1", "B2", "C1"),
        listOf(Skill.LISTENING, Skill.READING, Skill.WRITING, Skill.SPEAKING),
        60,
        listOf(
            "VHS: Alltagssituationen", "VHS: Hörverständnis", "VHS: Leseverständnis", "VHS: Grammatik",
            "VHS: Wortschatz", "VHS: E-Mail schreiben", "VHS: Dialoge", "VHS: Alltagssprechen",
        ),
    ),
}

/** For the AI: which exam to imitate, and its task formats to use and name ("format" of each task). */
internal val ExamKind.style: String
    get() = "$name practice exam. Task formats: use those that fit this section and copy the exact name " +
        "into \"format\": ${formats.joinToString("; ")}"

enum class ExamMode(
    @StringRes val label: Int,
    @StringRes val description: Int,
    val minutes: List<Int>
) {
    FULL(R.string.exam_mode_full, R.string.exam_mode_full_desc, listOf(40, 60, 90)),
    SECTION(R.string.exam_mode_section, R.string.exam_mode_section_desc, listOf(15, 20, 30)),
    QUICK(R.string.exam_mode_quick, R.string.exam_mode_quick_desc, listOf(10, 15)),
}

enum class Difficulty(@StringRes val label: Int) {
    EASY(R.string.exam_easy), MEDIUM(R.string.exam_medium), HARD(R.string.exam_hard),
}

@Serializable
data class ExamConfig(
    val kind: ExamKind,
    /** CEFR level (German exams); blank for English exams, which use [difficulty]. */
    val level: String,
    val difficulty: Difficulty,
    val mode: ExamMode,
    /** The one skill of a section practice; null for full and quick exams. */
    val section: Skill? = null,
    val minutes: Int,
    val candidate: String = "",
) {
    /** The sections in exam order. */
    val skills: List<Skill> get() = if (mode == ExamMode.SECTION && section != null) listOf(section) else kind.sections

    /** How many questions each section gets. */
    fun count(skill: Skill): Int = when (mode) {
        ExamMode.FULL -> when (skill) {
            Skill.LISTENING, Skill.READING -> 4; Skill.WRITING -> 1; Skill.SPEAKING -> 2
        }

        ExamMode.SECTION -> when (skill) {
            Skill.LISTENING, Skill.READING -> 6; Skill.WRITING -> 2; Skill.SPEAKING -> 3
        }

        ExamMode.QUICK -> when (skill) {
            Skill.LISTENING, Skill.READING -> 2; Skill.WRITING, Skill.SPEAKING -> 1
        }
    }

    val totalQuestions: Int get() = skills.sumOf(::count)

    /** "B1" for German exams, the difficulty's name for English ones (for the AI). */
    val levelForAi: String get() = level.ifBlank { difficulty.name.lowercase() }
}

/** Answer formats. Every exam task maps to one of these; [ExamQuestion.format] keeps its exam name. */
enum class QuestionType { MULTIPLE_CHOICE, TRUE_FALSE_NOT_GIVEN, FILL_IN, REORDER, WRITING, SPEAKING }

@Serializable
data class ExamQuestion(
    val id: String,
    val skill: Skill,
    val type: QuestionType,
    /** The task as the exam calls it, e.g. "True/False/Not Given" or "Read Aloud". */
    val format: String,
    val instructions: String,
    /** Reading text (shown) or listening script (only played). */
    val passage: String = "",
    val prompt: String,
    val options: List<String> = emptyList(),
    /** Correct option / expected text (objective tasks). */
    val answer: String = "",
    /** How a writing or speaking answer is assessed. */
    val criteria: String = "",
    val explanation: String = "",
    val maxMarks: Int,
    val minWords: Int = 0,
) {
    val objective: Boolean get() = type != QuestionType.WRITING && type != QuestionType.SPEAKING
}

/** An exam being taken: saved on every change, so it survives the app being closed. */
@Serializable
data class ExamSession(
    val id: String,
    val config: ExamConfig,
    val questions: List<ExamQuestion>,
    val answers: Map<String, String> = emptyMap(),
    val marked: Set<String> = emptySet(),
    /** How often each listening text was played (at most [MAX_PLAYS]). */
    val plays: Map<String, Int> = emptyMap(),
    val current: Int = 0,
    val startedAt: Long,
    /** Wall-clock end: the time keeps running while the app is closed, as in a real exam. */
    val deadline: Long,
    /** True when at least one question came from the built-in set because the AI failed. */
    val usedBackup: Boolean = false,
)

const val MAX_PLAYS = 2

/** Marks for one answer; [criteria] = the AI's marks per criterion for writing and speaking. */
@Serializable
data class QuestionMark(
    val questionId: String,
    val marks: Double,
    val max: Int,
    /** Objective answers only. */
    val correct: Boolean? = null,
    val feedback: String = "",
    val correction: String = "",
    val criteria: Map<String, Int> = emptyMap(),
)

@Serializable
data class SectionResult(val skill: Skill, val marks: Double, val max: Int) {
    val percent: Int get() = if (max == 0) 0 else (marks * 100 / max).toInt()
}

/** The AI's personal report on the whole exam. */
@Serializable
data class ExamReport(
    val summary: String = "",
    val strengths: List<String> = emptyList(),
    val improvements: List<String> = emptyList(),
    val vocabulary: List<String> = emptyList(),
    val grammar: List<String> = emptyList(),
    val study: List<String> = emptyList(),
)

@Serializable
data class ExamResult(
    val id: String,
    val config: ExamConfig,
    val date: Long,
    val durationMs: Long,
    val questions: List<ExamQuestion>,
    val answers: Map<String, String>,
    val marks: List<QuestionMark>,
    val report: ExamReport? = null,
    /** False when the AI assessment failed: writing and speaking still need marking. */
    val aiAssessed: Boolean = true,
    val autoSubmitted: Boolean = false,
) {
    val sections: List<SectionResult>
        get() = config.skills.map { skill ->
            val ids = questions.filter { it.skill == skill }.map { it.id }.toSet()
            val ms = marks.filter { it.questionId in ids }
            SectionResult(skill, ms.sumOf { it.marks }, ms.sumOf { it.max })
        }.filter { it.max > 0 }

    /** Every section counts the same, as in the real exams (a 1-mark question isn't worth less). */
    val percent: Int
        get() = sections.takeIf { it.isNotEmpty() }?.map { it.percent }?.average()?.toInt() ?: 0
    val marksObtained: Double get() = marks.sumOf { it.marks }
    val marksTotal: Int get() = marks.sumOf { it.max }

    /** Pass for exams with a pass mark: overall and every section at least [ExamKind.passPercent]. */
    val passed: Boolean?
        get() = config.kind.passPercent?.let { pass -> percent >= pass && sections.all { it.percent >= pass } }
}

/** Marks for an objective answer: the option, or the text ignoring case, accents and punctuation. */
internal fun markObjective(q: ExamQuestion, given: String?): QuestionMark {
    val correct = !given.isNullOrBlank() && when (q.type) {
        QuestionType.FILL_IN -> simplify(given) == simplify(q.answer)
        // Re-order: the items, one per line, in the right order.
        QuestionType.REORDER -> given.lines().map { it.trim() } == q.answer.lines().map { it.trim() }
        else -> given.trim().equals(q.answer.trim(), ignoreCase = true)
    }
    return QuestionMark(q.id, if (correct) q.maxMarks.toDouble() else 0.0, q.maxMarks, correct)
}

private fun simplify(s: String): String =
    Normalizer.normalize(s.lowercase().replace("ß", "ss"), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}"), "").filter { it.isLetterOrDigit() }

/** The words of an answer, for the word count under writing tasks. */
internal fun wordCount(text: String): Int = text.split(Regex("\\s+")).count { it.isNotBlank() }
