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
 */
@Serializable
data class AiChatReply(
    val reply: String = "",
    val translation: String = "",
    val correction: String = "",
)

class AiException(
    text: UiText,
    cause: Throwable? = null,
    val retryAfterSeconds: Int? = null,
) : AppException(text, cause)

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
    ): AiChatReply {
        val messages = buildList {
            add(ChatMessage("system", conversationPrompt(practiceLanguage)))
            addAll(history.takeLast(12))
            add(ChatMessage("user", userMessage))
        }
        val content = completeChat(messages, temperature = 0.5)
        return parseChatReply(content, json)
    }

    private suspend fun completeChat(messages: List<ChatMessage>, temperature: Double): String {
        val s = settings.settings.first()
        val url = endpointUrl(s.aiBaseUrl, "chat/completions")
            ?: throw AiException(uiText(R.string.error_invalid_url, s.aiBaseUrl))
        val authHeader = s.aiApiKey.takeIf { it.isNotBlank() }?.let { "Bearer $it" }
        val request = ChatRequest(
            model = s.aiModel,
            messages = messages,
            temperature = temperature,
        )
        val content = try {
            api.chat(url, authHeader, request).choices.firstOrNull()?.message?.content
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpException) {
            // The free service answers 402 (or 429) when its per-IP limit is hit: extract cooldown.
            if (e.code() == 402 || e.code() == 429) {
                val retrySeconds = e.response()?.headers()?.get("Retry-After")?.toIntOrNull()
                    ?: parseRetrySeconds(try { e.response()?.errorBody()?.string() } catch (_: Exception) { null })
                    ?: 45
                throw AiException(
                    uiText(R.string.error_ai_rate_limit_seconds, retrySeconds),
                    e,
                    retryAfterSeconds = retrySeconds,
                )
            }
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
}

private val retryRegex = Regex("""(?:retry after|wait)\s+(\d+)\s*s?""", RegexOption.IGNORE_CASE)

internal fun parseRetrySeconds(body: String?): Int? {
    if (body.isNullOrBlank()) return null
    return retryRegex.find(body)?.groupValues?.getOrNull(1)?.toIntOrNull()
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
