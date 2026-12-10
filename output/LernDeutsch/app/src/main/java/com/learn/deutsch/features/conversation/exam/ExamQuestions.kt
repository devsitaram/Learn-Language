package com.learn.deutsch.features.conversation.exam

import com.learn.deutsch.ai.GenExamSection
import com.learn.deutsch.utils.core.Language

/** The answer types the AI may use per section (also sent to it). */
internal fun typesFor(skill: Skill): List<QuestionType> = when (skill) {
    Skill.LISTENING -> listOf(QuestionType.MULTIPLE_CHOICE, QuestionType.TRUE_FALSE_NOT_GIVEN, QuestionType.FILL_IN)
    Skill.READING -> listOf(QuestionType.MULTIPLE_CHOICE, QuestionType.TRUE_FALSE_NOT_GIVEN, QuestionType.FILL_IN, QuestionType.REORDER)
    Skill.WRITING -> listOf(QuestionType.WRITING)
    Skill.SPEAKING -> listOf(QuestionType.SPEAKING)
}

/** Marks per task: objective 1, writing 10, speaking 10 (sections are weighted equally anyway). */
internal fun marksFor(type: QuestionType): Int = when (type) {
    QuestionType.WRITING, QuestionType.SPEAKING -> 10
    else -> 1
}

/**
 * The usable tasks of an AI-written section, at most [count]: right type for the section, a
 * prompt, options with the answer among them, an expected answer for fill-ins, something to hear
 * for listening and a text for reading. Anything else is dropped, never shown half-broken.
 */
internal fun validQuestions(gen: GenExamSection, skill: Skill, count: Int, language: Language, idPrefix: String): List<ExamQuestion> {
    val allowed = typesFor(skill)
    val passage = gen.passage.trim()
    if (skill == Skill.READING && passage.length < 80) return emptyList() // nothing to read
    return gen.questions.mapNotNull { g ->
        val type = QuestionType.entries.firstOrNull { it.name.equals(g.type.trim(), ignoreCase = true) }
            ?.takeIf { it in allowed } ?: return@mapNotNull null
        val prompt = g.prompt.trim().ifEmpty { return@mapNotNull null }
        val audio = g.audio.trim()
        if (skill == Skill.LISTENING && audio.isEmpty()) return@mapNotNull null
        var options = g.options.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (type == QuestionType.TRUE_FALSE_NOT_GIVEN && options.size != 3) options = trueFalseNotGiven(language)
        val answer = when (type) {
            QuestionType.MULTIPLE_CHOICE, QuestionType.TRUE_FALSE_NOT_GIVEN ->
                if (options.size < 2) return@mapNotNull null
                else options.firstOrNull { it.equals(g.answer.trim(), ignoreCase = true) } ?: return@mapNotNull null
            QuestionType.FILL_IN -> g.answer.trim().ifEmpty { return@mapNotNull null }
            // Re-order: the AI sends the items in the right order (no line breaks inside one item).
            QuestionType.REORDER -> {
                options = options.map { it.replace('\n', ' ') }
                if (options.size !in 3..6) return@mapNotNull null
                options.joinToString("\n")
            }
            else -> ""
        }
        ExamQuestion(
            id = "",
            skill = skill,
            type = type,
            format = g.format.trim().ifEmpty { type.name.lowercase().replace('_', ' ') },
            instructions = g.instructions.trim(),
            passage = if (skill == Skill.LISTENING) audio else passage,
            prompt = prompt,
            options = when (type) {
                QuestionType.MULTIPLE_CHOICE, QuestionType.TRUE_FALSE_NOT_GIVEN -> options
                QuestionType.REORDER -> shuffled(options) // shown mixed up; [answer] keeps the order
                else -> emptyList()
            },
            answer = answer,
            criteria = g.criteria.trim(),
            explanation = g.explanation.trim(),
            maxMarks = marksFor(type),
            minWords = if (type == QuestionType.WRITING) g.minWords.coerceIn(0, 400) else 0,
        )
    }.take(count).mapIndexed { i, q -> q.copy(id = "$idPrefix${i + 1}") }
}

/** [items] in a different order than given (never the solution itself). */
private fun shuffled(items: List<String>): List<String> {
    var mixed = items.shuffled()
    while (mixed == items) mixed = items.shuffled()
    return mixed
}

private fun trueFalseNotGiven(language: Language) =
    if (language == Language.GERMAN) listOf("Richtig", "Falsch", "Nicht im Text") else listOf("True", "False", "Not Given")

/**
 * Built-in tasks for when the AI can't deliver (offline without the on-device model, every
 * service failing): the exam still runs. Simple and level-neutral; marked as such in the session.
 */
internal fun backupQuestions(language: Language, skill: Skill, count: Int, idPrefix: String): List<ExamQuestion> {
    val de = language == Language.GERMAN
    val all = when (skill) {
        Skill.READING -> {
            val text = if (de) {
                "Liebe Anna, am Samstag mache ich eine kleine Party in meiner neuen Wohnung. Sie beginnt um 19 Uhr. " +
                    "Meine Wohnung ist in der Gartenstraße 12, im dritten Stock. Bitte bring etwas zu trinken mit, " +
                    "das Essen koche ich selbst. Mein Bruder kommt leider nicht, er ist in Berlin. Viele Grüße, Lena"
            } else {
                "Dear Anna, on Saturday I am having a small party in my new flat. It starts at 7 pm. My flat is at " +
                    "12 Garden Street, on the third floor. Please bring something to drink; I will cook the food " +
                    "myself. Unfortunately my brother is not coming, he is in Berlin. Best wishes, Lena"
            }
            val tfng = trueFalseNotGiven(language)
            listOf(
                mc(skill, text, if (de) "Wann beginnt die Party?" else "When does the party start?",
                    if (de) listOf("Um 17 Uhr", "Um 19 Uhr", "Um 21 Uhr") else listOf("At 5 pm", "At 7 pm", "At 9 pm"), 1),
                ExamQuestion("", skill, QuestionType.TRUE_FALSE_NOT_GIVEN, "True/False/Not Given", "", text,
                    if (de) "Lena kocht das Essen selbst." else "Lena cooks the food herself.", tfng, tfng[0], maxMarks = 1),
                ExamQuestion("", skill, QuestionType.TRUE_FALSE_NOT_GIVEN, "True/False/Not Given", "", text,
                    if (de) "Lenas Bruder wohnt in Berlin." else "Lena's brother lives in Berlin.", tfng, tfng[2],
                    explanation = "The text only says he is in Berlin, not that he lives there.", maxMarks = 1),
                ExamQuestion("", skill, QuestionType.FILL_IN, "Short answer", "", text,
                    if (de) "In welchem Stock ist die Wohnung? (ein Wort)" else "On which floor is the flat? (one word)", answer = if (de) "dritten" else "third", maxMarks = 1),
                mc(skill, text, if (de) "Was soll Anna mitbringen?" else "What should Anna bring?",
                    if (de) listOf("Essen", "Getränke", "Musik") else listOf("Food", "Drinks", "Music"), 1),
                mc(skill, text, if (de) "Wo ist die Wohnung?" else "Where is the flat?",
                    if (de) listOf("Gartenstraße 12", "Gartenstraße 21", "Berliner Straße 12") else listOf("12 Garden Street", "21 Garden Street", "12 Berlin Street"), 0),
            )
        }
        Skill.LISTENING -> listOf(
            mc(skill, if (de) "Achtung am Gleis 4: Der Zug nach München fährt heute zehn Minuten später ab." else "Attention please: the train to Munich on platform 4 will leave ten minutes late today.",
                if (de) "Was ist mit dem Zug nach München?" else "What is happening with the train to Munich?",
                if (de) listOf("Er fällt aus.", "Er fährt später ab.", "Er fährt von Gleis 5.") else listOf("It is cancelled.", "It leaves late.", "It leaves from platform 5."), 1),
            ExamQuestion("", skill, QuestionType.FILL_IN, "Dictation", "", if (de) "Ich wohne seit zwei Jahren in Hamburg." else "I have lived in London for two years.",
                if (de) "Schreiben Sie den Satz, den Sie hören." else "Write the sentence you hear.", answer = if (de) "Ich wohne seit zwei Jahren in Hamburg." else "I have lived in London for two years.", maxMarks = 1),
            mc(skill, if (de) "Hallo Tom, hier ist Sara. Ich kann heute nicht ins Kino kommen, ich bin krank. Gehen wir am Freitag?" else "Hi Tom, it's Sara. I can't come to the cinema today, I'm ill. Shall we go on Friday?",
                if (de) "Warum ruft Sara an?" else "Why does Sara call?",
                if (de) listOf("Sie ist krank.", "Sie hat keine Zeit am Freitag.", "Das Kino ist geschlossen.") else listOf("She is ill.", "She is busy on Friday.", "The cinema is closed."), 0),
            mc(skill, if (de) "Der Supermarkt ist von Montag bis Samstag von 8 bis 20 Uhr geöffnet. Am Sonntag ist er geschlossen." else "The supermarket is open from Monday to Saturday, 8 am to 8 pm. It is closed on Sundays.",
                if (de) "Wann ist der Supermarkt geschlossen?" else "When is the supermarket closed?",
                if (de) listOf("Am Samstag", "Am Sonntag", "Am Montag") else listOf("On Saturday", "On Sunday", "On Monday"), 1),
        )
        Skill.WRITING -> listOf(
            ExamQuestion("", skill, QuestionType.WRITING, if (de) "E-Mail" else "Letter", if (de) "Schreiben Sie eine E-Mail." else "Write a letter.", "",
                if (de) "Ihre Freundin hat Sie zum Geburtstag eingeladen, aber Sie können nicht kommen. Schreiben Sie ihr: Entschuldigen Sie sich, nennen Sie einen Grund und machen Sie einen Vorschlag für ein Treffen."
                else "A friend has invited you to a birthday party, but you cannot go. Write to your friend: apologise, give a reason and suggest another time to meet.",
                criteria = "Apology, reason, suggestion; correct greeting and closing; clear sentences.", maxMarks = 10, minWords = 60),
            ExamQuestion("", skill, QuestionType.WRITING, if (de) "Meinung" else "Essay", if (de) "Schreiben Sie Ihre Meinung." else "Write an essay.", "",
                if (de) "Sollten Kinder ein eigenes Handy haben? Schreiben Sie Ihre Meinung mit Gründen und einem Beispiel."
                else "Should children have their own mobile phone? Give your opinion with reasons and an example.",
                criteria = "Clear opinion, reasons, example, conclusion; linked paragraphs.", maxMarks = 10, minWords = 80),
        )
        Skill.SPEAKING -> listOf(
            ExamQuestion("", skill, QuestionType.SPEAKING, if (de) "Sich vorstellen" else "Part 1", if (de) "Sprechen Sie." else "Speak.", "",
                if (de) "Stellen Sie sich vor: Name, Herkunft, Wohnort, Beruf oder Ausbildung und Hobbys." else "Introduce yourself: where you are from, where you live, your work or studies and your hobbies.",
                criteria = "Covers all points in full sentences.", maxMarks = 10),
            ExamQuestion("", skill, QuestionType.SPEAKING, if (de) "Über ein Thema sprechen" else "Part 2", if (de) "Sprechen Sie etwa eine Minute." else "Speak for about one minute.", "",
                if (de) "Beschreiben Sie Ihren letzten Urlaub: Wohin sind Sie gefahren, was haben Sie gemacht und wie hat es Ihnen gefallen?" else "Describe a place you visited recently: where it was, what you did there and why you liked it.",
                criteria = "Describes, gives details and reasons, uses past tense.", maxMarks = 10),
            ExamQuestion("", skill, QuestionType.SPEAKING, if (de) "Meinung äußern" else "Part 3", if (de) "Sprechen Sie." else "Speak.", "",
                if (de) "Ist es besser, in der Stadt oder auf dem Land zu wohnen? Begründen Sie Ihre Meinung." else "Is it better to live in a city or in the countryside? Explain your opinion.",
                criteria = "Clear opinion with reasons and examples.", maxMarks = 10),
        )
    }
    return all.take(count).mapIndexed { i, q -> q.copy(id = "$idPrefix${i + 1}") }
}

private fun mc(skill: Skill, passage: String, prompt: String, options: List<String>, correct: Int) =
    ExamQuestion("", skill, QuestionType.MULTIPLE_CHOICE, "Multiple choice", "", passage, prompt, options, options[correct], maxMarks = 1)
