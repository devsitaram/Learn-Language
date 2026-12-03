package com.learn.deutsch.ai

import com.learn.deutsch.R
import com.learn.deutsch.core.AppException
import com.learn.deutsch.core.Language
import com.learn.deutsch.core.UiText
import com.learn.deutsch.core.uiText
import com.learn.deutsch.data.SettingsRepository
import com.learn.deutsch.network.ChatMessage
import com.learn.deutsch.network.ChatRequest
import com.learn.deutsch.network.LinguaApi
import com.learn.deutsch.network.ResponseFormat
import com.learn.deutsch.network.endpointUrl
import com.learn.deutsch.translation.toTranslationException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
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
 * A documentary-style explanation: a catchy [title] line, the [text] paragraphs, the background
 * [mood] the model picked (ocean, rain, forest, space or calm) and the English Wikipedia
 * [wikiTitle] used to find a photo. [title] and [wikiTitle] may be empty.
 */
data class AiStory(val title: String, val text: String, val mood: String, val wikiTitle: String)

class AiException(text: UiText, cause: Throwable? = null) : AppException(text, cause)

/**
 * Language tutor backed by any OpenAI-compatible `/chat/completions` endpoint. By default that is
 * the free, keyless Pollinations.ai service (see DEFAULT_AI_BASE_URL); it can be switched to your
 * own proxy (which adds the API key) or a local Ollama in Settings. It is deliberately separate
 * from the translation engine, and the app itself never holds an API key.
 */
class AiAssistant @Inject constructor(
    private val api: LinguaApi,
    private val settings: SettingsRepository,
    private val json: Json,
) {
    suspend fun ask(question: String, target: Language): AiAnswer {
        val messages = listOf(ChatMessage("system", systemPrompt(target)), ChatMessage("user", question))
        val content = completeChat(messages, temperature = 0.3)
        return parseAnswer(content, json)
    }

    /** Multi-turn voice/text conversation turn that keeps recent [history] for context. */
    suspend fun converse(
        history: List<ChatMessage>,
        practiceLanguage: Language,
        userMessage: String,
        coach: Boolean = false,
    ): AiChatReply {
        val messages = buildList {
            add(ChatMessage("system", if (coach) coachPrompt(practiceLanguage) else conversationPrompt(practiceLanguage)))
            addAll(history.takeLast(12))
            add(ChatMessage("user", userMessage))
        }
        val content = completeChat(messages, temperature = 0.5)
        return parseChatReply(content, json)
    }

    /** Meaning, article, plural, pronunciation and an example for a word or phrase to learn. */
    suspend fun wordInfo(word: String, language: Language): WordInfo {
        val content = completeChat(
            listOf(ChatMessage("system", wordPrompt(language)), ChatMessage("user", word)),
            temperature = 0.2,
        )
        val start = content.indexOf('{')
        val end = content.lastIndexOf('}')
        if (start !in 0..<end) throw AiException(uiText(R.string.error_ai_format))
        return try {
            json.decodeFromString(WordInfo.serializer(), content.substring(start, end + 1))
        } catch (e: IllegalArgumentException) {
            throw AiException(uiText(R.string.error_ai_parse), e)
        }
    }

    /** A short, factual documentary-style explanation of [topic] in [language], written to be read aloud. */
    suspend fun story(topic: String, language: Language): AiStory = parseStory(
        completeChat(
            listOf(ChatMessage("system", storyPrompt(language)), ChatMessage("user", topic)),
            temperature = 0.4, // facts, not fiction
            jsonReply = false,
        )
    )

    private suspend fun completeChat(messages: List<ChatMessage>, temperature: Double, jsonReply: Boolean = true): String {
        val s = settings.settings.first()
        val url = endpointUrl(s.aiBaseUrl, "chat/completions")
            ?: throw AiException(uiText(R.string.error_invalid_url, s.aiBaseUrl))
        val authHeader = s.aiApiKey.takeIf { it.isNotBlank() }?.let { "Bearer $it" }
        val request = ChatRequest(
            model = s.aiModel,
            messages = messages,
            temperature = temperature,
            responseFormat = if (jsonReply) ResponseFormat() else null,
        )
        val content = try {
            api.chat(url, authHeader, request).choices.firstOrNull()?.message?.content
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpException) {
            // JSON mode: Groq (and others) answer 400 when the model's output is not valid JSON.
            // Ask once more without it; the parsers still find the JSON object in plain text.
            if (e.code() == 400 && jsonReply) return completeChat(messages, temperature, jsonReply = false)
            throw AiException(e.toTranslationException().text, e)
        } catch (e: Exception) {
            throw AiException(e.toTranslationException().text, e)
        }
        if (content.isNullOrBlank()) throw AiException(uiText(R.string.error_ai_empty))
        return content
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
        "pronunciation" (simple pronunciation guide using English-style spelling).
    """.trimIndent()

    private fun storyPrompt(language: Language) = """
        You are a friendly documentary narrator who explains topics to language learners (A2-B1).
        The user gives a topic: a word or short phrase in any language (a place, animal, food,
        festival, idea, ...). Explain what it really is, like a short nature or culture documentary,
        written in ${language.englishName}: what it is, where it is found or comes from, what makes
        it special, and what it means to people.
        Rules:
        - Facts only: no invented characters, no fiction. Leave out anything you are not sure about.
        - If the topic has a name in its own script (e.g. Nepali डाँफे), give it once in brackets.
        - Two short paragraphs, 120-180 words in total, clear sentences that sound good read aloud.
        - Plain text: no markdown, no lists, no emojis.
        Start your reply with exactly these three lines, then a blank line, then the two paragraphs:
        MOOD: the background sound that fits best: ocean, rain, forest, space or calm
        WIKI: the title of the English Wikipedia article about the topic (e.g. Himalayan monal)
        TITLE: one short, catchy sentence in ${language.englishName} saying what it is, ending with "!".
        It starts with the topic's own name, plus its own-script spelling in brackets if it has one,
        e.g. "Danphe (डाँफे) is Nepal's national bird!"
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

    private fun coachPrompt(language: Language) = """
        You are a ${language.englishName} speaking coach (A1-B2). The user practises speaking; each
        user message is a speech-recognizer transcript of what they said in ${language.englishName}.
        Words that look out of place, misspelled or nonsensical in context were probably mispronounced.
        For every user turn:
        1. "reply": continue the conversation naturally in ${language.englishName}, 1-2 sentences, ending with a simple question.
        2. "translation": English translation of "reply" ("" if ${language.englishName} is English).
        3. "correction": grammar or vocabulary mistakes in the user's sentence and why, in short simple English ("" if none).
        4. "better": a more natural way a native speaker would say the user's sentence, in ${language.englishName}.
        5. "pronunciation": array of short tips, one per probably mispronounced word, like "Arbeit: say AR-bite" ([] if none).
        6. "fluency": 0-100, how natural, complete and grammatical the user's sentence is.
        7. "pronunciationScore": 0-100, lower when words look misrecognized.
        Reply ONLY with a JSON object with these keys:
        {"reply":"","translation":"","correction":"","better":"","pronunciation":[],"fluency":0,"pronunciationScore":0}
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

private val storyHeader = Regex("""(MOOD|WIKI|TITLE)\s*:\s*(.*)""", RegexOption.IGNORE_CASE)

/**
 * Splits the leading "MOOD: / WIKI: / TITLE:" lines (any order, any subset) off the text. A model
 * that forgets them still gives a usable explanation: mood "calm", no title, no photo.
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
        title = headers["TITLE"].orEmpty(),
        text = lines.drop(i).joinToString("\n").trim(),
        mood = headers["MOOD"]?.lowercase()?.ifBlank { null } ?: "calm",
        wikiTitle = headers["WIKI"].orEmpty(),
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
