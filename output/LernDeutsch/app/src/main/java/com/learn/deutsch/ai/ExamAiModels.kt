package com.learn.deutsch.ai

import kotlinx.serialization.Serializable

/*
 * What the AI sends for the Test & Exam tab. Every field has a default: AI output is checked
 * (presentation/exam/ExamQuestions.kt) before anything is shown, and broken tasks are dropped.
 */

/** One exam section as written by the AI: a reading text (or "") and its tasks. */
@Serializable
data class GenExamSection(val passage: String = "", val questions: List<GenExamQuestion> = emptyList())

@Serializable
data class GenExamQuestion(
    val format: String = "",
    val type: String = "",
    val instructions: String = "",
    /** Listening: what the candidate hears. */
    val audio: String = "",
    val prompt: String = "",
    val options: List<String> = emptyList(),
    val answer: String = "",
    val criteria: String = "",
    val explanation: String = "",
    val minWords: Int = 0,
)

/** The AI examiner's marks for the writing and speaking answers, and its report on the whole exam. */
@Serializable
data class GenExamAssessment(val items: List<GenExamMark> = emptyList(), val report: GenExamReport = GenExamReport())

@Serializable
data class GenExamMark(
    val id: String = "",
    val marks: Double = 0.0,
    /** Points out of 10 per criterion, e.g. "grammar" to 6. */
    val criteria: Map<String, Double> = emptyMap(),
    val feedback: String = "",
    val correction: String = "",
)

@Serializable
data class GenExamReport(
    val summary: String = "",
    val strengths: List<String> = emptyList(),
    val improvements: List<String> = emptyList(),
    val vocabulary: List<String> = emptyList(),
    val grammar: List<String> = emptyList(),
    val study: List<String> = emptyList(),
)
