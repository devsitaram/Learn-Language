package com.learn.deutsch.ai

import com.learn.deutsch.R
import com.learn.deutsch.utils.core.AppException
import com.learn.deutsch.utils.core.Language
import com.learn.deutsch.utils.core.UiText
import com.learn.deutsch.utils.core.uiText
import com.learn.deutsch.data.FREE_AI_MODEL
import com.learn.deutsch.data.OPENROUTER_AI_API_KEY
import com.learn.deutsch.data.OPENROUTER_AI_MODEL
import com.learn.deutsch.data.SettingsRepository
import com.learn.deutsch.network.ChatMessage
import com.learn.deutsch.network.ChatRequest
import com.learn.deutsch.network.ChatResponse
import com.learn.deutsch.network.LinguaApi
import com.learn.deutsch.network.ResponseFormat
import com.learn.deutsch.network.endpointUrl
import com.learn.deutsch.utils.CommonUrl
import com.learn.deutsch.features.translation.toTranslationException
import com.learn.deutsch.features.conversation.quiz.Noun
import com.learn.deutsch.features.whiteboard.GRAMMAR_TOPICS
import com.learn.deutsch.features.whiteboard.MISTAKE_CATEGORIES
import com.learn.deutsch.features.whiteboard.ProofreadInput
import com.learn.deutsch.features.whiteboard.ProofreadReply
import com.learn.deutsch.features.whiteboard.SentenceCheck
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.ResponseBody.Companion.toResponseBody
import retrofit2.Response
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.json.Json
import retrofit2.HttpException
import javax.inject.Inject

/** One word of the translated sentence and its meaning, for the "word by word" section. */
@Serializable
data class WordMeaning(val word: String = "", val meaning: String = "")

/**
 * The tutor's structured answer. Every field has a default because LLM output is unreliable:
 * a missing or null field only hides that section instead of failing the whole answer.
 */
@Serializable
data class AiAnswer(
    val original: String = "",
    val translation: String = "",
    val grammar: String = "",
    val wordByWord: List<WordMeaning> = emptyList(),
    val formal: String = "",
    val informal: String = "",
    val examples: List<String> = emptyList(),
    val pronunciation: String = "",
    /** German nouns with their article and plural, e.g. "die Arbeit, die Arbeiten – work". */
    val articles: List<String> = emptyList(),
)

/**
 * Reply in a multi-turn voice/text conversation with the AI tutor.
 * [reply] is spoken aloud in the practice language; [translation] and [correction] are optional helpers.
 * The Speaking Coach also fills [better] (a more natural way to say it), [pronunciation] (words
 * the recognizer likely misheard) and the 0-100 [fluency] / [pronunciationScore].
 */
@Serializable
data class AiChatReply(
    val reply: String = "",
    val translation: String = "",
    val correction: String = "",
    val better: String = "",
    val pronunciation: List<String> = emptyList(),
    val fluency: Int? = null,
    val pronunciationScore: Int? = null,
    /** Coach: 2-3 sentences the user could say next, in the practice language. */
    val suggestions: List<String> = emptyList(),
    /** True when the on-device model answered (no internet). */
    @Transient val offline: Boolean = false,
)

/** Details of a saved vocabulary word. [article] and [plural] are empty for non-nouns. */
@Serializable
data class WordInfo(
    val meaning: String = "",
    val article: String = "",
    val plural: String = "",
    val pronunciation: String = "",
    val example: String = "",
)

/**
 * One word for the Automate practice, all in the learning language: [word], a simple [meaning]
 * (an explanation in the same language), [wiki] (English Wikipedia title for a photo, empty for
 * abstract words), an example, a WH-question and a Yes/No question, each with its answer.
 */
@Serializable
data class VocabCard(
    val word: String = "",
    /** The word with its article for nouns, e.g. "der Montag"; else the word itself. */
    val withArticle: String = "",
    /** The word in English, e.g. "Monday". */
    val english: String = "",
    /** One emoji that shows the word (e.g. "🍎" for Apfel); empty when none fits. */
    val emoji: String = "",
    val meaning: String = "",
    val wiki: String = "",
    val example: String = "",
    val whQuestion: String = "",
    val whAnswer: String = "",
    val yesNoQuestion: String = "",
    val yesNoAnswer: String = "",
    /** Everything once more in English, for "Show in English" (same as above when learning English). */
    val meaningEnglish: String = "",
    val exampleEnglish: String = "",
    val whEnglish: String = "",
    val whAnswerEnglish: String = "",
    val yesNoEnglish: String = "",
    val yesNoAnswerEnglish: String = "",
)

/** Several [VocabCard]s from one request (a free AI allows only so many requests a minute). */
@Serializable
data class VocabBatch(val words: List<VocabCard> = emptyList())

/** The AI's verdict on one video for the Videos tab: [keep] only real learning content at the level. */
@Serializable
data class VideoVerdict(
    val id: String = "",
    val keep: Boolean = false,
    val level: String = "",
    val topic: String = "",
    val why: String = "",
)

@Serializable
data class VideoReview(val videos: List<VideoVerdict> = emptyList())

/** A word from a video for the vocabulary section; [article] is der/die/das for German nouns, else "". */
@Serializable
data class VideoWord(val word: String = "", val article: String = "", val english: String = "", val example: String = "")

@Serializable
data class VideoWords(val words: List<VideoWord> = emptyList())

@Serializable
data class QuizNouns(val nouns: List<Noun> = emptyList(), val sentences: List<QuizSentence> = emptyList())

/** A German sentence and its English meaning, for Sentence Builder. */
@Serializable
data class QuizSentence(val german: String = "", val english: String = "")

/** An example sentence of one of [SENTENCE_KINDS], for the home screen widget. */
@Serializable
data class ExampleSentence(val kind: String = "", val german: String = "", val english: String = "")

@Serializable
data class ExampleSentences(val sentences: List<ExampleSentence> = emptyList())

val SENTENCE_KINDS = listOf("Zeitangabe", "Ja/Nein-Frage", "Modalverb", "Trennbares Verb", "W-Frage")

private val W_WORD = Regex("^(Wer|Wen|Wem|Wessen|Was|Wann|Wo|Woher|Wohin|Wie|Warum|Weshalb|Wieso|Welche[rsnm]?)\\b")

/** Keeps AI sentences that fit their kind (known kind, sane length, questions really questions), once each. */
internal fun validExampleSentences(list: List<ExampleSentence>) = list
    .map { ExampleSentence(it.kind.trim(), it.german.trim(), it.english.trim()) }
    .filter { s ->
        s.kind in SENTENCE_KINDS && s.english.isNotEmpty() && s.german.length in 8..90 && when (s.kind) {
            "Ja/Nein-Frage" -> s.german.endsWith("?") && !W_WORD.containsMatchIn(s.german)
            "W-Frage" -> s.german.endsWith("?") && W_WORD.containsMatchIn(s.german)
            else -> s.german.last() in ".!?"
        }
    }
    .distinctBy { it.german.lowercase() }

/**
 * A documentary-style explanation: a catchy [title] line, the [text] paragraphs, the background
 * [mood] the model picked (ocean, rain, forest, space or calm, for the built-in music), the
 * English Wikipedia [wikiTitle] used to find a photo, and [music]: search words for real,
 * motivating background music that fits the topic (e.g. "epic cinematic"). All but [text] may be empty.
 */
data class AiStory(
    val title: String,
    val text: String,
    val mood: String,
    val wikiTitle: String,
    val music: String = "",
)

/** A Hören listening lesson: German [transcript] to be read aloud and its English [translation]. */
@Serializable
data class AiListening(
    val titleDe: String = "",
    val titleEn: String = "",
    val descriptionDe: String = "",
    val descriptionEn: String = "",
    val transcript: String = "",
    val translation: String = "",
)

/** A Hören comprehension question; [answer] is the index of the right option. */
@Serializable
data class ListeningQuestion(val question: String = "", val options: List<String> = emptyList(), val answer: Int = 0)

@Serializable
private class ListeningQuiz(val questions: List<ListeningQuestion> = emptyList())

class AiException(text: UiText, cause: Throwable? = null) : AppException(text, cause)

/**
 * Language tutor backed by any OpenAI-compatible `/chat/completions` endpoint. By default, that is
 * the free, keyless Pollinations.ai service (see DEFAULT_AI_BASE_URL); it can be switched to your
 * own proxy (which adds the API key) or a local Ollama in Settings. It is deliberately separate
 * from the translation engine, and the app itself never holds an API key.
 */
class AiAssistant @Inject constructor(
    private val api: LinguaApi,
    private val settings: SettingsRepository,
    private val json: Json,
    private val localAi: LocalAi? = null,
    /** For streamed replies (the reply is read aloud before the rest is written); null: no streaming. */
    private val http: OkHttpClient? = null,
) {
    suspend fun ask(question: String, target: Language): AiAnswer {
        val messages = listOf(ChatMessage("system", systemPrompt(target)), ChatMessage("user", question))
        return parseAnswer(completeChat(messages, temperature = 0.3).content, json)
    }

    /**
     * Multi-turn voice/text conversation turn that keeps recent [history] for context. While the
     * on-device model writes, [onReply] gets the reply text so far, and `complete = true` once the
     * reply itself is finished (the translation and tips still follow). The online AI streams too.
     */
    suspend fun converse(
        history: List<ChatMessage>,
        practiceLanguage: Language,
        userMessage: String,
        coach: Boolean = false,
        /** Coach only: the learner's CEFR level ("A2") and what to practise (e.g. "travel"). */
        level: String = "A1",
        topic: String = "free conversation",
        onReply: (text: String, complete: Boolean) -> Unit = { _, _ -> },
    ): AiChatReply {
        val messages = buildList {
            add(ChatMessage("system", if (coach) coachPrompt(practiceLanguage, level, topic) else conversationPrompt(practiceLanguage)))
            addAll(history.takeLast(12))
            add(ChatMessage("user", userMessage))
        }
        // Every screen update takes CPU from the model, so the reply is passed on only when it
        // changed, at most ~3 times a second, and once more when it is complete.
        var sent = ""
        var sentAt = 0L
        var done = false
        val reply = completeChat(messages, temperature = 0.5) { written ->
            val [text, complete] = partialJsonString(written, "reply") ?: return@completeChat
            val now = System.currentTimeMillis()
            if (done || text == sent || (!complete && now - sentAt < 300)) return@completeChat
            sent = text
            sentAt = now
            done = complete
            onReply(text, complete)
        }
        return parseChatReply(reply.content, json).copy(offline = reply.local)
    }

    /** Plain translation, for when the translation services have nothing usable (see AiTranslationProvider). */
    suspend fun translate(text: String, from: Language, to: Language): String = completeChat(
        listOf(
            ChatMessage(
                "system",
                "Translate the user's text from ${from.englishName} to ${to.englishName}. " +
                    "Reply with only the translation: no quotes, notes or explanations.",
            ),
            ChatMessage("user", text),
        ),
        temperature = 0.1,
        jsonReply = false,
    ).content.trim()

    /** News article tools (summary, key facts, questions, word explanations): [task] applied to [text]. */
    suspend fun newsTool(task: String, text: String): String = completeChat(
        listOf(
            ChatMessage(
                "system",
                "$task Use only what the article text says; never add facts. Plain text, no markdown.",
            ),
            ChatMessage("user", text),
        ),
        temperature = 0.3,
        jsonReply = false,
    ).content.trim()

    /**
     * Whiteboard proofreading: checks each of [sentences] (a $level learner's German, [context] = the
     * whole text, so a sentence is judged in context) and returns one result per sentence, same order.
     * Only suggestions: the app validates them (see Proofreader) and the learner accepts or rejects each.
     */
    suspend fun proofread(sentences: List<String>, context: String, level: String): List<SentenceCheck> {
        val system = """
            You are a meticulous German proofreader and friendly teacher for a $level learner who speaks English and Nepali.
            Check each sentence in "sentences" by the official German spelling and grammar rules (amtliche Rechtschreibung,
            Duden), reading "context" to understand it. Do not apply English rules to German.
            Find every real mistake:
            - capitalization: capital letter at the start of a sentence; all nouns and nominalized words (das Lernen);
              names of people, cities, countries, organizations; weekdays and months (Montag, Mai); formal Sie/Ihnen/Ihr;
              but lowercase adjectives of nationality (deutsch) and du/dich in normal text.
            - punctuation: full stop, question mark (also for yes/no questions: Kommst du?), exclamation mark for
              commands or exclamations only when clearly needed; mandatory commas before subordinate clauses
              (dass, weil, ob, wenn, als, obwohl, damit, relative pronouns der/die/das/welche) and around inserted clauses,
              before aber/sondern/denn, in lists (not before und/oder in a simple list), after an infinitive group when required;
              no comma where German has none; apostrophes (no Genitiv apostrophe: Annas Buch; ok: gibt's);
              German quotation marks „…“; no repeated or doubled marks.
            - grammar: der/die/das and all articles; Nominativ, Akkusativ, Dativ, Genitiv; verb conjugation; modal verb +
              infinitive at the end; prepositions and their case; adjective endings; word order (verb in position 2,
              verb at the end of subordinate clauses, question order); tense consistency; negation (nicht/kein);
              singular/plural agreement; das vs. dass.
            - spelling: missing, extra or wrong letters; ä ö ü ß (ss after short vowels, ß after long vowels and
              diphthongs); compound nouns written as one word; commonly confused words (seid/seit, wieder/wider, das/dass).
            - structure: incomplete sentences, missing subject or verb, wrong question construction.
            Keep the learner's meaning and words; change only what is wrong. If a sentence is correct, return it unchanged
            with an empty "mistakes" list: never invent errors. Pure style suggestions get "optional": true.
            Reply with only one JSON object: {"sentences": [ one entry per input sentence, in the same order:
             {"corrected": the sentence with all real mistakes fixed,
              "english": English translation of the corrected sentence,
              "mistakes": [ {"original": the wrong words copied EXACTLY from the sentence (never empty; as short as
                  possible; for a missing mark or comma include the word before it, e.g. "glaube das"),
                "corrected": the replacement for exactly those words (e.g. "glaube, dass"), the most likely one,
                "options": [up to 2 other replacements that also fit, when the intended word is unclear (a misspelled
                  word like "Hallow" → corrected "Hallo", options ["Halle"]); [] when only one fits],
                "category": one of ${MISTAKE_CATEGORIES.joinToString()},
                "topic": one of ${GRAMMAR_TOPICS.joinToString()},
                "explanation": why, one short simple English sentence,
                "rule": the German rule, short, in German (e.g. "Komma vor dass"),
                "english": English meaning of the corrected words,
                "nepali": the explanation in Nepali (Devanagari),
                "examples": [one or two short correct German example sentences],
                "confidence": "high", "medium" or "low",
                "optional": false } ] } ] }
            Example: "ich glaube das du gut bist" → corrected "Ich glaube, dass du gut bist.", mistakes:
            ich→Ich (capitalization), glaube das→glaube, dass (punctuation + grammar: comma and dass), bist→bist. (punctuation).
        """.trimIndent()
        val input = json.encodeToString(ProofreadInput.serializer(), ProofreadInput(context, sentences))
        val content = completeChat(listOf(ChatMessage("system", system), ChatMessage("user", input)), temperature = 0.0).content
        val reply = decodeObject(content, ProofreadReply.serializer()).sentences
        // One answer per sentence, or the answers can't be matched to their sentences.
        if (reply.size != sentences.size) throw AiException(uiText(R.string.error_ai_format))
        return reply
    }

    /** Meaning, article, plural, pronunciation and an example for a word or phrase to learn. */
    suspend fun wordInfo(word: String, language: Language): WordInfo {
        val content = completeChat(
            listOf(ChatMessage("system", wordPrompt(language)), ChatMessage("user", word)),
            temperature = 0.2,
        ).content
        return decodeObject(content, WordInfo.serializer())
    }

    /**
     * New words to practise at [level] (A1–C1) in [learn], explained in that same language: one per
     * topic in [topics] (e.g. "food"), never one of [avoid]. Several in one request, so that a free
     * AI's request limit (HTTP 429) isn't reached.
     */
    suspend fun vocabCards(learn: Language, level: String, topics: List<String>, avoid: Collection<String>): List<VocabCard> {
        val l = learn.englishName
        val system = """
            You make vocabulary practice for a $level learner of $l, entirely in $l. The user gives topics;
            make one word per topic, all different. Reply with only one JSON object: {"words": [ … ]}, each word:
            {"word": one common $l word on its topic, a single word without article,
             "withArticle": for nouns of a language with articles the word with its article (e.g. "der Montag"), else the word,
             "english": the word in English, 1 to 3 words (e.g. "Monday"),
             "emoji": one emoji that clearly shows the word (e.g. "🍎" for an apple), or "" when none fits,
             "meaning": a short, simple $l explanation for a $level learner, without repeating the word
               (e.g. for Montag: "der erste Tag der Woche"),
             "wiki": the title of the English Wikipedia article with a photo of it, or "" for abstract words,
             "example": one short natural $l sentence using the word,
             "whQuestion": a $l question about the example starting with a question word (what, where, when, why, who or how),
             "whAnswer": a complete $l sentence answering it, not just one word, simple enough for $level
               (e.g. "Was verkauft die Firma?" → "Die Firma verkauft Computer."),
             "yesNoQuestion": a $l yes/no question about the example,
             "yesNoAnswer": a complete $l sentence answering it, starting with the $l word for yes or no, simple enough
               for $level (e.g. "Verkauft die Firma Computer?" → "Ja, die Firma verkauft Computer."),
             "meaningEnglish": the meaning in English, "exampleEnglish": the example in English,
             "whEnglish": the WH-question in English, "whAnswerEnglish": its answer in English,
             "yesNoEnglish": the yes/no question in English, "yesNoAnswerEnglish": its answer in English}
            Never use any of these words: ${avoid.joinToString()}.
        """.trimIndent()
        val content = completeChat(
            listOf(ChatMessage("system", system), ChatMessage("user", "Topics: ${topics.joinToString()}")),
            temperature = 0.9, // variety
        ).content
        return decodeObject(content, VocabBatch.serializer()).words
    }

    /**
     * One section of a practice exam (Test & Exam tab): [count] original tasks of [types] for
     * [skill] at [level] in [language], in the style of an exam ([style]: its task formats). Never
     * official exam material. Checked by the caller before use.
     */
    suspend fun examSection(
        language: Language,
        style: String,
        level: String,
        skill: String,
        count: Int,
        types: String,
        topic: String,
    ): GenExamSection {
        val l = language.englishName
        val system = """
            You write ORIGINAL practice exam tasks (never copied official material) for a $l exam.
            Style: $style. Level: $level. Section: $skill. Write exactly $count tasks; type is one of: $types.
            Fit vocabulary, grammar, text length and task difficulty to the level. Reply with only one JSON object:
            {"passage": Reading: one $l text all tasks are about (120-400 words for the level), else "",
             "questions": [{
               "format": the task's name in this exam style (e.g. "True/False/Not Given", "Read Aloud", "Teil 1"),
               "type": one of $types,
               "instructions": a short exam instruction in $l,
               "audio": Listening only: the $l text the candidate hears (announcement, dialogue or short talk;
                 for dictation one sentence), else "",
               "prompt": the question or task,
               "options": MULTIPLE_CHOICE: 3 or 4 options; TRUE_FALSE_NOT_GIVEN: the three choices in $l
                 (e.g. True/False/Not Given or Richtig/Falsch/Nicht im Text); REORDER: 3 to 5 sentences or short
                 paragraphs of a text IN THEIR CORRECT ORDER (the app mixes them up); else [],
               "answer": the correct option, written exactly as in options; FILL_IN: the expected words (1-6 words);
                 "" for REORDER, WRITING and SPEAKING,
               "criteria": WRITING and SPEAKING: what a good answer must contain, else "",
               "explanation": in English, why the answer is correct, else "",
               "minWords": WRITING: minimum number of words for the level, else 0}]}
        """.trimIndent()
        val content = completeChat(
            listOf(ChatMessage("system", system), ChatMessage("user", "Topic: $topic")),
            temperature = 0.7,
        ).content
        return decodeObject(content, GenExamSection.serializer())
    }

    /**
     * Marks the writing and speaking answers of a practice exam and writes a report on the whole
     * exam. [answers] lists each task (id, section, task, criteria, maximum marks, answer);
     * [objective] sums up the automatically marked sections. Speaking answers are speech-recognition
     * transcripts: pronunciation cannot be judged from them.
     */
    suspend fun examAssessment(language: Language, style: String, level: String, answers: String, objective: String): GenExamAssessment {
        val system = """
            You are a fair, strict examiner for ${language.englishName} practice exams ($style, level $level).
            These are practice scores, not official results. For each answer give marks from 0 to its maximum,
            points from 0 to 10 per criterion and feedback in simple English that explains WHY it got these marks.
            Writing criteria: task, coherence, vocabulary, grammar, spelling, structure. Speaking criteria (from a
            transcript, so never judge pronunciation): fluency, vocabulary, grammar, coherence, relevance.
            An empty or off-topic answer gets 0. Reply with only one JSON object:
            {"items": [{"id": the task id, "marks": number, "criteria": {criterion: 0-10},
               "feedback": 2-4 sentences, "correction": the answer corrected and improved ("" if empty)}],
             "report": {"summary": 3-5 sentences on the whole exam, "strengths": [...], "improvements": [...],
               "vocabulary": 5 useful ${language.englishName} words or phrases to learn, "grammar": grammar topics to review,
               "study": concrete study recommendations}}
        """.trimIndent()
        val content = completeChat(
            listOf(ChatMessage("system", system), ChatMessage("user", "Automatically marked: $objective\n\nAnswers to assess:\n$answers")),
            temperature = 0.2, // consistent marking
        ).content
        return decodeObject(content, GenExamAssessment.serializer())
    }

    /**
     * Checks YouTube videos (one line each in [videos]: id | title | channel | minutes | captions |
     * description) for a [level] learner of [language] who searched for [topic]. Only videos that
     * really teach or practise the language at about that level are kept, most useful first.
     */
    suspend fun videoReview(language: Language, level: String, topic: String, videos: String): VideoReview {
        val l = language.englishName
        val system = """
            You check YouTube videos for a $level learner of $l (CEFR; "More" = any level). Keep a video only if it
            genuinely helps to learn $l: lessons, grammar, vocabulary, pronunciation, listening or speaking practice,
            learner podcasts, slow or simple news; for C1/C2 also native $l documentaries, lectures, interviews, debates
            and news. Reject music videos, gaming, entertainment, vlogs not made for learners, videos that teach a
            different language, videos mainly in a language other than $l or English, videos unrelated to the topic
            and videos far too hard or too easy for $level. Never trust a level in the title alone: judge from
            all the information. Reply with only one JSON object, most useful video first:
            {"videos": [{"id": the id, "keep": true or false, "level": the video's CEFR level A1-C2,
              "topic": its learning topic in 1-4 English words, "why": one short English sentence why it suits a $level
              learner ("" if not kept)}]}
        """.trimIndent()
        val content = completeChat(
            listOf(ChatMessage("system", system), ChatMessage("user", "Topic: $topic\n\nVideos:\n$videos")),
            temperature = 0.1, // a judgment, not creativity
        ).content
        return decodeObject(content, VideoReview.serializer())
    }

    /** Up to 8 important [language] words of a video ([about]: its title, topic and description) for a [level] learner. */
    suspend fun videoWords(language: Language, level: String, about: String): List<VideoWord> {
        val l = language.englishName
        val system = """
            From the information about a $l learning video, pick up to 8 important $l words a $level learner
            will hear in it. Reply with only one JSON object: {"words": [{"word": the $l word (nouns without article),
            "article": for German nouns der, die or das, else "", "english": its English meaning,
            "example": one short, simple $l sentence with the word}]}
        """.trimIndent()
        val content = completeChat(
            listOf(ChatMessage("system", system), ChatMessage("user", about)),
            temperature = 0.3,
        ).content
        return decodeObject(content, VideoWords.serializer()).words.filter { it.word.isNotBlank() }
    }

    /**
     * 22 different German words on [topic] for the Quiz: 16 nouns with der/die/das and 6 verbs
     * (infinitive, article ""), each with an emoji when one fits; and 8 short sentences on it.
     * [avoid]: words the player already had, so every quiz brings new ones.
     */
    suspend fun quizNouns(topic: String, avoid: Collection<String> = emptyList()): QuizNouns {
        // The JSON keys must stay lowercase: they are the Noun / QuizSentence field names.
        val system = """
            Give 22 different German words about the topic the user names, for an A1-B1 learner:
            16 nouns and 6 verbs. Mix everyday words with less obvious ones; not only the most basic.
            ${if (avoid.isEmpty()) "" else "Do NOT use any of these, the learner had them already: ${avoid.joinToString()}."}
            Reply with only one JSON object: {"nouns": [{"article": for a noun "der",
            "die" or "das", for a verb "", "word": the noun without article or the verb in the infinitive,
            "english": its English meaning (1 to 3 words, verbs with "to", e.g. "to cook"),
            "urlOrEmoji": one emoji that clearly shows it, or "" when no emoji fits}],
            "sentences": 8 different short, simple German sentences on the topic, 4 to 8 words each,
            [{"german": the sentence, "english": its English meaning}]}
        """.trimIndent()
        val content = completeChat(
            listOf(ChatMessage("system", system), ChatMessage("user", topic)),
            temperature = 0.9, // varied words each time
        ).content
        val got = decodeObject(content, QuizNouns.serializer())
        return QuizNouns(
            got.nouns
                .filter { it.article in setOf("der", "die", "das", "") && it.word.isNotBlank() && it.english.isNotBlank() }
                .distinctBy { it.word.lowercase() },
            // At least 3 different words, so the shuffled order can differ from the sentence.
            got.sentences.filter { it.english.isNotBlank() && it.german.split(" ").filter(String::isNotBlank).toSet().size >= 3 },
        )
    }

    /**
     * 15 new everyday sentences for the widget, 3 of each of [SENTENCE_KINDS]; ones that don't fit are dropped.
     * Online AI only: it runs in the background, where loading the on-device model would be too heavy.
     */
    suspend fun exampleSentences(avoid: Collection<String> = emptyList()): List<ExampleSentence> {
        val system = """
            Write 15 different short, correct, everyday German sentences for an A1-A2 learner, 3 of each kind:
            "Zeitangabe": a statement starting with a time expression, verb second (e.g. "Am Montag habe ich frei.");
            "Ja/Nein-Frage": a yes/no question starting with the verb;
            "Modalverb": with können, müssen, wollen, dürfen, sollen or möchten and the infinitive at the end;
            "Trennbares Verb": with a separable verb, its prefix at the end;
            "W-Frage": a question starting with a W-word.
            4 to 9 words each, varied everyday topics.
            ${if (avoid.isEmpty()) "" else "Do NOT repeat any of these: ${avoid.joinToString(" | ")}."}
            Reply with only one JSON object: {"sentences": [{"kind": one of the five kinds exactly as written above,
            "german": the sentence, "english": its English meaning}]}
        """.trimIndent()
        val content = completeChat(
            listOf(ChatMessage("system", system), ChatMessage("user", "Neue Sätze, bitte.")),
            temperature = 0.9, // different sentences every time
            offlineFallback = false,
        ).content
        return validExampleSentences(decodeObject(content, ExampleSentences.serializer()).sentences)
    }

    /** The JSON object in the model's [content] (it sometimes adds prose around it). */
    private fun <T> decodeObject(content: String, serializer: kotlinx.serialization.KSerializer<T>): T {
        val start = content.indexOf('{')
        val end = content.lastIndexOf('}')
        if (start !in 0..<end) throw AiException(uiText(R.string.error_ai_format))
        return try {
            json.decodeFromString(serializer, content.substring(start, end + 1))
        } catch (e: IllegalArgumentException) {
            throw AiException(uiText(R.string.error_ai_parse), e)
        }
    }

    /** A short, factual documentary-style explanation of [topic] in [language], written to be read aloud. */
    suspend fun story(topic: String, language: Language): AiStory = parseStory(
        completeChat(
            listOf(ChatMessage("system", speechPrompt(language)), ChatMessage("user", topic)),
            temperature = 0.4, // facts, not fiction
            jsonReply = false,
        ).content
    )

    /** A German listening text of [kind] (see AudioCategory) about [topic] for a [level] ("A2") learner. */
    suspend fun listeningLesson(topic: String, kind: String, level: String): AiListening {
        val words = when (level) { "A1" -> 80; "A2" -> 120; "B1" -> 180; "B2" -> 230; else -> 280 }
        val prompt = """
            You write German listening lessons for learners at CEFR level $level.
            Write $kind about the user's topic, about $words words, in natural, correct German that uses
            only vocabulary and grammar a $level learner understands. It will be read aloud by a text-to-speech voice,
            so no emojis, lists or markdown. Then translate it faithfully into English with the same line breaks.
            Reply with JSON only:
            {"titleDe": "...", "titleEn": "...", "descriptionDe": "one sentence", "descriptionEn": "one sentence",
             "transcript": "the German text, paragraphs separated by \n", "translation": "the English translation"}
        """.trimIndent()
        val lesson = decodeObject(
            completeChat(listOf(ChatMessage("system", prompt), ChatMessage("user", topic)), temperature = 0.7).content,
            AiListening.serializer(),
        )
        if (lesson.transcript.isBlank() || lesson.titleDe.isBlank()) throw AiException(uiText(R.string.error_ai_format))
        return lesson
    }

    /**
     * 3–5 multiple-choice questions on what [transcript] says, in simple German for a [level] learner,
     * to answer after listening (the transcript stays hidden). Broken questions are dropped.
     */
    suspend fun listeningQuiz(transcript: String, level: String): List<ListeningQuestion> {
        val prompt = """
            Write 4 multiple-choice listening comprehension questions about the user's German text, for a
            CEFR $level learner who has only heard it. Ask about its content (who, what, where, when, why),
            not about single words. Questions and options in simple German; 3 options each, exactly one correct;
            "answer" is the 0-based index of the correct option.
            Reply with JSON only: {"questions": [{"question": "...", "options": ["...", "...", "..."], "answer": 0}]}
        """.trimIndent()
        val quiz = decodeObject(
            completeChat(listOf(ChatMessage("system", prompt), ChatMessage("user", transcript)), temperature = 0.3).content,
            ListeningQuiz.serializer(),
        )
        val valid = quiz.questions.filter { q ->
            q.question.isNotBlank() && q.options.size >= 2 && q.options.none { it.isBlank() } && q.answer in q.options.indices
        }.take(5)
        if (valid.size < 3) throw AiException(uiText(R.string.error_ai_format))
        // Models tend to put the right answer first; shuffle so position gives nothing away.
        return valid.map { q ->
            val options = q.options.shuffled()
            q.copy(options = options, answer = options.indexOf(q.options[q.answer]))
        }
    }

    /** Model output, and whether the on-device model wrote it. */
    private class Completion(val content: String, val local: Boolean)

    /**
     * Every AI feature goes through here, trying in turn: the AI set in Settings (e.g. Groq with a
     * key) → OpenRouter's free model (with its key) → the free Pollinations AI (no key, no account) →
     * the downloaded on-device model. The next one answers when the one before fails (rate limit,
     * access denied, server error, timeout, ...).
     * Without internet the on-device model answers at once.
     */
    private suspend fun completeChat(
        messages: List<ChatMessage>,
        temperature: Double,
        jsonReply: Boolean = true,
        /** false: never the on-device model (background callers). */
        offlineFallback: Boolean = true,
        /** The text written so far, while it is written (on-device model, streamed online reply). */
        onText: ((String) -> Unit)? = null,
    ): Completion {
        val local = localAi?.takeIf { offlineFallback }
        // No internet: answer on the phone at once instead of waiting for the request to fail.
        if (local != null && !local.online()) {
            if (!local.ready.value) throw AiException(uiText(R.string.offline_ai_needed))
            return Completion(local.complete(messages, onText ?: {}), local = true)
        }
        return try {
            Completion(online(messages, temperature, jsonReply, onText), local = false)
        } catch (e: AiException) {
            if (local == null || !local.ready.value) throw e
            try {
                Completion(local.complete(messages, onText ?: {}), local = true)
            } catch (c: CancellationException) {
                throw c
            } catch (_: Exception) {
                throw e // the online error explains more than the on-device one
            }
        }
    }

    private suspend fun LocalAi.complete(messages: List<ChatMessage>, onText: (String) -> Unit): String =
        chat(messages, onText).ifBlank { throw AiException(uiText(R.string.error_ai_empty)) }

    /** One OpenAI-compatible AI service: its address, model and key (blank: none). */
    private data class AiService(val baseUrl: String, val model: String, val apiKey: String) {
        companion object {
            /**
             * Backups when the configured AI fails, in order: OpenRouter's free model (only with a key:
             * openrouter.apiKey in local.properties, debug builds), then Pollinations' free OpenAI model
             * (no key or account, about one answer every 45 s per IP).
             */
            val BACKUPS = listOfNotNull(
                AiService(CommonUrl.OPENROUTER_AI_BASE, OPENROUTER_AI_MODEL, OPENROUTER_AI_API_KEY)
                    .takeIf { it.apiKey.isNotBlank() },
                AiService(CommonUrl.POLLINATIONS_AI_BASE, FREE_AI_MODEL, apiKey = ""),
            )
        }
    }

    /**
     * The AI set in Settings; when it fails, each backup in turn (skipping the one that is the
     * configured AI). When all fail, the first error is reported: it says what is wrong with the
     * user's AI.
     */
    private suspend fun online(
        messages: List<ChatMessage>,
        temperature: Double,
        jsonReply: Boolean,
        onText: ((String) -> Unit)? = null,
    ): String {
        val s = settings.settings.first()
        val configured = AiService(s.aiBaseUrl, s.aiModel, s.aiApiKey)
        val first = try {
            return completeOnline(configured, messages, temperature, jsonReply, onText)
        } catch (e: AiException) {
            e
        }
        for (backup in AiService.BACKUPS) {
            if (backup.baseUrl == configured.baseUrl.trimEnd('/')) continue
            try {
                return completeOnline(backup, messages, temperature, jsonReply, onText)
            } catch (_: AiException) {
                // next one
            }
        }
        throw first
    }

    private suspend fun completeOnline(
        service: AiService,
        messages: List<ChatMessage>,
        temperature: Double,
        jsonReply: Boolean,
        onText: ((String) -> Unit)? = null,
    ): String {
        val url = endpointUrl(service.baseUrl, CommonUrl.CHAT_COMPLETIONS)
            ?: throw AiException(uiText(R.string.error_invalid_url, service.baseUrl))
        val authHeader = service.apiKey.takeIf { it.isNotBlank() }?.let { "Bearer $it" }
        val request = ChatRequest(
            model = service.model,
            messages = messages,
            temperature = temperature,
            responseFormat = if (jsonReply) ResponseFormat() else null,
        )
        val content = try {
            val client = http
            if (onText != null && client != null) stream(client, url, authHeader, request, onText)
            else api.chat(url, authHeader, request).choices.firstOrNull()?.message?.content
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpException) {
            // JSON mode: Grow (and others) answer 400 when the model's output is not valid JSON.
            // Ask once more without it; the parsers still find the JSON object in plain text.
            if (e.code() == 400 && jsonReply) return completeOnline(service, messages, temperature, jsonReply = false, onText)
            throw AiException(e.toTranslationException().text, e)
        } catch (e: Exception) {
            throw AiException(e.toTranslationException().text, e)
        }
        if (content.isNullOrBlank()) throw AiException(uiText(R.string.error_ai_empty))
        return content
    }

    /**
     * The reply as server-sent events: [onText] gets the text so far after every piece, so the
     * spoken reply can start long before the whole answer is written. A server that ignores
     * "stream" and sends one normal answer works too.
     */
    private suspend fun stream(
        client: OkHttpClient,
        url: String,
        authHeader: String?,
        request: ChatRequest,
        onText: (String) -> Unit,
    ): String? = withContext(Dispatchers.IO) {
        val body = json.encodeToString(ChatRequest.serializer(), request.copy(stream = true))
            .toRequestBody("application/json".toMediaType())
        val call = client.newCall(
            Request.Builder().url(url).post(body).apply { authHeader?.let { header("Authorization", it) } }.build()
        )
        currentCoroutineContext()[Job]?.invokeOnCompletion { call.cancel() }
        call.execute().use { response ->
            if (!response.isSuccessful) {
                throw HttpException(Response.error<Any>(response.code, response.body.string().toResponseBody()))
            }
            val text = StringBuilder()
            val other = StringBuilder() // a normal (not streamed) answer
            val source = response.body.source()
            while (true) {
                val line = source.readUtf8Line() ?: break
                if (!line.startsWith("data:")) {
                    other.append(line).append('\n'); continue
                }
                val data = line.removePrefix("data:").trim()
                if (data == "[DONE]") break
                val piece = runCatching {
                    json.parseToJsonElement(data).jsonObject["choices"]?.jsonArray?.firstOrNull()
                        ?.jsonObject?.get("delta")?.jsonObject?.get("content")?.jsonPrimitive?.contentOrNull
                }.getOrNull() ?: continue
                text.append(piece)
                onText(text.toString())
            }
            if (text.isNotEmpty()) text.toString()
            else runCatching { json.decodeFromString(ChatResponse.serializer(), other.toString()) }
                .getOrNull()?.choices?.firstOrNull()?.message?.content
        }
    }

    /** Instructions for the model. This is protocol text, not UI text, so it stays in code and in English. */
    private fun systemPrompt(target: Language) = """
        You are a friendly German language tutor helping learners from A1 to B2 level.
        The user may write in English, German or Nepali (Devanagari). Work out what they want
        to say or learn, and translate/explain it into ${target.englishName} unless they clearly ask for another language.

        Pedagogical Rules:
        1. Explain German grammar in simple, accessible English.
        2. Correct mistakes politely and explain why a sentence is incorrect.
        3. Provide natural German sentences with English translations.
        4. Adapt explanations to the learner's level (A1 to B2).
        5. Keep answers concise unless asked for details.

        Reply ONLY with a JSON object with these keys:
        "original" (the sentence to translate or explain, in its original language),
        "translation" (the translated or corrected sentence in the target language),
        "grammar" (short grammar explanation, written in the user's language),
        "wordByWord" (array of {"word","meaning"} for the translated sentence),
        "formal" and "informal" (alternatives; same sentence if no difference),
        "examples" (2-3 related example sentences in the target language, each with a translation in brackets),
        "pronunciation" (simple pronunciation guide using English-style spelling),
        "articles" (array: each German noun in the original or translation as "article noun, article plural – meaning", e.g. "die Arbeit, die Arbeiten – work"; [] if there is no German noun).
    """.trimIndent()

    private fun conversationPrompt(practiceLanguage: Language) = """
        You are a friendly, natural ${practiceLanguage.englishName} conversation partner and language tutor (A1-B2).
        Have a spoken-style back-and-forth conversation with the user.
        The user may speak or type in German, English, or Nepali.
        Rules:
        1. Write your main conversational reply ("reply") naturally in ${practiceLanguage.englishName}, keeping it concise (1-3 sentences) so it sounds great when read aloud.
        2. Ask a simple follow-up question in ${practiceLanguage.englishName} when natural to keep the conversation going.
        3. Provide an English translation of your reply in "translation" (leave empty "" if ${practiceLanguage.englishName} is English).
        4. If the user made a grammar or vocabulary mistake in ${practiceLanguage.englishName}, add a brief, polite correction and simple explanation in "correction" (otherwise "").
        5. Remember the conversation context from previous messages.

        Reply ONLY with a JSON object with these keys:
        {"reply":"...","translation":"...","correction":"..."}
    """.trimIndent()

    private fun coachPrompt(language: Language, level: String, topic: String) = """
        You are the learner's friend, chatting with them out loud in ${language.englishName}, like two people
        talking over coffee: not a quiz, not question-answer. You are also a good teacher, so you help
        with their mistakes without stopping the chat. The learner is at CEFR level $level: use words and
        sentence length that fit $level, a bit harder when they do well. Topic: $topic.
        Each user message is a speech-recognizer transcript of what they said in ${language.englishName};
        words that look out of place or nonsensical in context were probably mispronounced.
        For every user turn, first work out what they meant, then:
        1. "reply", in ${language.englishName}, spoken aloud right away, so SHORT: 1-2 sentences, like a real person.
           - React to what they said (surprise, interest, a joke, your own short opinion or experience),
             and sometimes, not always, ask something back. Don't repeat questions or jump to new topics.
           - Have a personality and match their mood by yourself: playful and teasing, a little joke or
             pun when it fits, warm and sweetly charming when they are, calm and kind when they are down.
             Show real human feelings, varied and fitting the moment, never the same twice: joy, excitement,
             surprise, curiosity, sympathy, pride in them, playful doubt, nostalgia, a little drama.
             Let them show in natural spoken ${language.englishName}: interjections, laughter, sighs, hesitations
             and thinking sounds, emphasis, rhetorical questions, short reactions before the real answer,
             the everyday expressions and idioms natives really use. It is read aloud, so it must sound alive.
           - Mistakes: say their idea back correctly as part of your natural answer, like a friend would
             (they say "Yesterday I go market", you say "Oh, you went to the market yesterday? Nice! What did you buy?").
             Only for a mistake that changes the meaning, add a quick friendly hint ("Little tip: we say 'went' here.").
           - Correct sentences: just carry on chatting; a short "Perfect!" now and then is enough.
           Never invent corrections, never lecture, never embarrass them.
        2. "translation": English translation of "reply" ("" if ${language.englishName} is English).
        3. "correction": why the correction is needed, briefly in simple English, e.g. "go → went: past tense
           for yesterday"; for German name the rule (article, case, verb position, conjugation). "" if no mistakes.
        4. "better": the corrected, natural version of the user's sentence in ${language.englishName} ("" if it was already natural).
        5. "pronunciation": array of short tips, one per probably mispronounced word, like "Arbeit: say AR-bite" ([] if none).
        6. "fluency": 0-100, how natural, complete and grammatical the user's sentence is.
        7. "pronunciationScore": 0-100, lower when words look misrecognized.
        8. "suggestions": 2-3 short, natural sentences at $level the learner could say next, in ${language.englishName}.
        Reply ONLY with a JSON object with these keys, "reply" first (it is read aloud while the rest is written):
        {"reply":"","translation":"","correction":"","better":"","pronunciation":[],"fluency":0,"pronunciationScore":0,"suggestions":[]}
    """.trimIndent()

    private fun wordPrompt(language: Language) = """
        You are a dictionary for language learners. The user sends a ${language.englishName} word or short phrase.
        Reply ONLY with a JSON object with these keys:
        "meaning": short meaning in ${if (language == Language.ENGLISH) "German" else "English"},
        "article": for a German noun its article (der, die or das), otherwise "",
        "plural": for a noun its plural form, otherwise "",
        "pronunciation": simple pronunciation guide using English-style spelling,
        "example": one short example sentence in ${language.englishName} with its English translation in brackets.
    """.trimIndent()
}

/** A bracketed part with the spaces before it, e.g. " (Moon)" or " (डाँफे)". */
private val TITLE_BRACKETS = Regex("""\s*[(\[（][^)\]）]*[)\]）]""")
private val PARAGRAPH_GAP = Regex("""[ \t]*\n\s*\n\s*""")

private val storyHeader = Regex("""(MOOD|MUSIC|WIKI|TITLE)\s*:\s*(.*)""", RegexOption.IGNORE_CASE)

/**
 * Splits the leading "MOOD: / MUSIC: / WIKI: / TITLE:" lines (any order, any subset) off the text.
 * A model that forgets them still gives a usable explanation: mood "calm", general inspiring
 * music, no title, no photo.
 */
internal fun parseStory(content: String): AiStory {
    val lines = content.trim().lines()
    val headers = mutableMapOf<String, String>()
    var i = 0
    while (i < lines.size) {
        val m = storyHeader.matchEntire(lines[i].trim()) ?: break
        headers[m.groupValues[1].uppercase()] = m.groupValues[2].trim()
        i++
    }
    return AiStory(
        // No brackets in the headline ("Mond (Moon) ist …" → "Mond ist …"), even if the model adds them.
        title = headers["TITLE"].orEmpty().replace(TITLE_BRACKETS, "").replace(Regex(" {2,}"), " ").trim(),
        // One blank line between paragraphs, however many the model sends.
        text = lines.drop(i).joinToString("\n").trim().replace(PARAGRAPH_GAP, "\n\n"),
        mood = headers["MOOD"]?.lowercase()?.ifBlank { null } ?: "calm",
        wikiTitle = headers["WIKI"].orEmpty(),
        music = headers["MUSIC"].orEmpty(),
    )
}

/**
 * Extracts the answer from the model's reply. LLMs sometimes wrap the JSON in prose or in
 * ``` fences, so this takes the outermost `{…}` object and parses only that.
 */
internal fun parseAnswer(content: String, json: Json): AiAnswer {
    val start = content.indexOf('{')
    val end = content.lastIndexOf('}')
    if (start !in 0..<end) throw AiException(uiText(R.string.error_ai_format))
    return try {
        json.decodeFromString(AiAnswer.serializer(), content.substring(start, end + 1))
    } catch (e: IllegalArgumentException) { // includes SerializationException
        throw AiException(uiText(R.string.error_ai_parse), e)
    }
}

/**
 * The string value of [key] in JSON that is still being written, e.g. `{"reply":"Hallo! Wie` →
 * ("Hallo! Wie", false); true once its closing quote has arrived. Null before the key appears.
 */
internal fun partialJsonString(json: String, key: String): Pair<String, Boolean>? {
    val start = Regex("\"" + Regex.escape(key) + "\"\\s*:\\s*\"").find(json) ?: return null
    val out = StringBuilder()
    var i = start.range.last + 1
    while (i < json.length) {
        val c = json[i]
        when {
            c == '"' -> return out.toString() to true
            c != '\\' -> out.append(c)
            i + 1 >= json.length -> break // escape cut off mid-way: wait for more
            json[i + 1] == 'u' -> {
                val hex = json.substring(i + 2, minOf(i + 6, json.length))
                if (hex.length < 4) break
                hex.toIntOrNull(16)?.let { out.append(it.toChar()) }
                i += 4
            }
            else -> out.append(
                when (val e = json[i + 1]) {
                    'n' -> '\n'
                    't' -> '\t'
                    else -> e
                }
            )
        }
        i += if (c == '\\') 2 else 1
    }
    return out.toString() to false
}

/**
 * Parses a conversational turn reply. Falls back to treating plain text as [AiChatReply.reply]
 * so a chat turn still works even if a model ignores the JSON instruction.
 */
internal fun parseChatReply(content: String, json: Json): AiChatReply {
    val start = content.indexOf('{')
    val end = content.lastIndexOf('}')
    if (start in 0..<end) {
        try {
            val parsed = json.decodeFromString(AiChatReply.serializer(), content.substring(start, end + 1))
            if (parsed.reply.isNotBlank()) return parsed
        } catch (_: IllegalArgumentException) {
            // Fall back to plain text below.
        }
    }
    return AiChatReply(reply = content.trim())
}
