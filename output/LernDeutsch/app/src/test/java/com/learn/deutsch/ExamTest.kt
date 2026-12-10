package com.learn.deutsch

import com.learn.deutsch.ai.GenExamQuestion
import com.learn.deutsch.ai.GenExamSection
import com.learn.deutsch.utils.core.Language
import com.learn.deutsch.features.conversation.exam.Difficulty
import com.learn.deutsch.features.conversation.exam.ExamConfig
import com.learn.deutsch.features.conversation.exam.ExamKind
import com.learn.deutsch.features.conversation.exam.ExamMode
import com.learn.deutsch.features.conversation.exam.ExamQuestion
import com.learn.deutsch.features.conversation.exam.ExamResult
import com.learn.deutsch.features.conversation.exam.QuestionMark
import com.learn.deutsch.features.conversation.exam.QuestionType
import com.learn.deutsch.features.conversation.exam.Skill
import com.learn.deutsch.features.conversation.exam.backupQuestions
import com.learn.deutsch.features.conversation.exam.markObjective
import com.learn.deutsch.features.conversation.exam.validQuestions
import com.learn.deutsch.features.conversation.exam.wordCount
import com.learn.deutsch.features.conversation.exam.style
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Test & Exam: checking AI-written tasks, built-in tasks, marking and results. */
class ExamTest {
    private val text = "Der Zug nach Hamburg fährt heute von Gleis 7. Er hat zwanzig Minuten Verspätung, " +
        "weil es auf der Strecke ein technisches Problem gibt. Reisende nach Bremen steigen in Hannover um."

    @Test
    fun brokenAiTasksAreDroppedAndAnswersMatchTheOptions() {
        val gen = GenExamSection(
            passage = text,
            questions = listOf(
                GenExamQuestion(type = "MULTIPLE_CHOICE", prompt = "Von welchem Gleis?", options = listOf("5", "7", "9"), answer = " 7 "),
                GenExamQuestion(type = "MULTIPLE_CHOICE", prompt = "Wie lange?", options = listOf("10", "20"), answer = "30"), // answer not an option
                GenExamQuestion(type = "WRITING", prompt = "Schreiben Sie!"), // wrong type for reading
                GenExamQuestion(type = "FILL_IN", prompt = "Wo steigt man um?", answer = ""), // no expected answer
                GenExamQuestion(type = "true_false_not_given", prompt = "Der Zug ist pünktlich.", answer = "falsch"), // options filled in
            ),
        )
        val qs = validQuestions(gen, Skill.READING, count = 10, language = Language.GERMAN, idPrefix = "R1-")
        assertEquals(listOf("R1-1", "R1-2"), qs.map { it.id })
        assertEquals("7", qs[0].answer)
        assertEquals(listOf("Richtig", "Falsch", "Nicht im Text"), qs[1].options)
        assertEquals("Falsch", qs[1].answer)
        assertTrue(qs.all { it.passage == text })
    }

    @Test
    fun readingWithoutATextAndListeningWithoutAudioAreRejected() {
        val q = GenExamQuestion(type = "MULTIPLE_CHOICE", prompt = "?", options = listOf("a", "b"), answer = "a")
        assertTrue(validQuestions(GenExamSection(passage = "", questions = listOf(q)), Skill.READING, 4, Language.ENGLISH, "R").isEmpty())
        assertTrue(validQuestions(GenExamSection(questions = listOf(q)), Skill.LISTENING, 4, Language.ENGLISH, "L").isEmpty())
        val heard = validQuestions(GenExamSection(questions = listOf(q.copy(audio = "Hello there."))), Skill.LISTENING, 4, Language.ENGLISH, "L")
        assertEquals("Hello there.", heard.single().passage) // the script is played, not shown
    }

    @Test
    fun builtInTasksFillAnyGapWithValidQuestions() {
        Language.entries.filter { it != Language.NEPALI }.forEach { language ->
            Skill.entries.forEach { skill ->
                val qs = backupQuestions(language, skill, 2, "x")
                assertEquals(2, qs.size)
                qs.filter { it.objective && it.options.isNotEmpty() }.forEach { assertTrue(it.answer in it.options) }
            }
        }
    }

    @Test
    fun objectiveMarking() {
        val fill = ExamQuestion("f", Skill.LISTENING, QuestionType.FILL_IN, "Dictation", "", "", "Write it.", answer = "Ich wohne in Hamburg.", maxMarks = 1)
        assertTrue(markObjective(fill, "ich wohne in hamburg").correct == true) // case and punctuation don't count
        assertFalse(markObjective(fill, "Ich wohne in Berlin.").correct == true)
        assertEquals(0.0, markObjective(fill, null).marks, 0.0)
        val mc = ExamQuestion("m", Skill.READING, QuestionType.MULTIPLE_CHOICE, "MC", "", "", "?", listOf("A", "B"), "B", maxMarks = 1)
        assertEquals(1.0, markObjective(mc, "B").marks, 0.0)
    }

    @Test
    fun sectionsWeighEquallyAndGoethePassNeedsEverySection() {
        val config = ExamConfig(ExamKind.GOETHE, "B1", Difficulty.MEDIUM, ExamMode.QUICK, minutes = 10)
        val qs = listOf(
            ExamQuestion("r1", Skill.READING, QuestionType.MULTIPLE_CHOICE, "", "", "", "?", maxMarks = 1),
            ExamQuestion("r2", Skill.READING, QuestionType.MULTIPLE_CHOICE, "", "", "", "?", maxMarks = 1),
            ExamQuestion("w1", Skill.WRITING, QuestionType.WRITING, "", "", "", "?", maxMarks = 10),
        )
        fun result(writing: Double) = ExamResult(
            "id", config, 0, 0, qs, emptyMap(),
            listOf(QuestionMark("r1", 1.0, 1, true), QuestionMark("r2", 1.0, 1, true), QuestionMark("w1", writing, 10)),
        )
        // Reading 100 %, writing 50 %: 75 % overall (not 12/22), but writing is below 60 %: not passed.
        assertEquals(75, result(5.0).percent)
        assertEquals(false, result(5.0).passed)
        assertEquals(true, result(7.0).passed)
        // English exams have no pass/fail, only a practice score.
        assertEquals(null, result(5.0).copy(config = config.copy(kind = ExamKind.IELTS_ACADEMIC)).passed)
    }

    @Test
    fun reorderTasksAreShownShuffledAndMarkedByOrder() {
        val items = listOf("First, Lena moved.", "Then she invited friends.", "Finally, they had a party.")
        val gen = GenExamSection(
            passage = text,
            questions = listOf(GenExamQuestion(format = "PTE: Re-order Paragraphs", type = "REORDER", prompt = "Put them in order.", options = items)),
        )
        val q = validQuestions(gen, Skill.READING, 1, Language.ENGLISH, "R").single()
        assertEquals(items.joinToString("\n"), q.answer) // the AI's order is the solution
        assertEquals(items.toSet(), q.options.toSet())
        assertTrue(q.options != items) // never shown already solved
        assertTrue(markObjective(q, items.joinToString("\n")).correct == true)
        assertFalse(markObjective(q, items.reversed().joinToString("\n")).correct == true)
        // Too few items to order: dropped.
        assertTrue(validQuestions(gen.copy(questions = listOf(gen.questions[0].copy(options = items.take(2)))), Skill.READING, 1, Language.ENGLISH, "R").isEmpty())
    }

    @Test
    fun theAiGetsTheExamsFormats() {
        assertTrue("PTE: Re-order Paragraphs" in ExamKind.PTE.style)
    }

    @Test
    fun configCountsAndWords() {
        val full = ExamConfig(ExamKind.IELTS_ACADEMIC, "", Difficulty.MEDIUM, ExamMode.FULL, minutes = 40)
        assertEquals(11, full.totalQuestions) // 4 listening, 4 reading, 1 writing, 2 speaking
        val section = full.copy(mode = ExamMode.SECTION, section = Skill.WRITING)
        assertEquals(listOf(Skill.WRITING), section.skills)
        assertEquals(3, wordCount("  one two\nthree "))
    }
}
