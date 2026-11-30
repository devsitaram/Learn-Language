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
        val s = settings.settings.first()
        val url = endpointUrl(s.aiBaseUrl, "chat/completions")
            ?: throw AiException(uiText(R.string.error_invalid_url, s.aiBaseUrl))
        val request = ChatRequest(
            model = s.aiModel,
            messages = listOf(ChatMessage("system", systemPrompt(target)), ChatMessage("user", question)),
        )
        val content = try {
            api.chat(url, request).choices.firstOrNull()?.message?.content
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpException) {
            // The free service answers 402 (or 429) when its per-IP limit is hit: say so plainly.
            if (e.code() == 402 || e.code() == 429) throw AiException(uiText(R.string.error_ai_rate_limit), e)
            throw AiException(e.toTranslationException().text, e)
        } catch (e: Exception) {
            throw AiException(e.toTranslationException().text, e)
        }
        if (content.isNullOrBlank()) throw AiException(uiText(R.string.error_ai_empty))
        return parseAnswer(content, json)
    }

    /** Instructions for the model. This is protocol text, not UI text, so it stays in code and in English. */
    private fun systemPrompt(target: Language) = """
        You are a friendly language tutor for English, German and Nepali learners.
        The user may write in English, German or Nepali (Devanagari). Work out the sentence they want
        to say and translate it into ${target.englishName} unless they clearly ask for another language.
        Reply ONLY with a JSON object with these keys:
        "original" (the sentence to translate, in its original language),
        "translation" (the translated sentence),
        "grammar" (short grammar explanation, written in the user's language),
        "wordByWord" (array of {"word","meaning"} for the translated sentence),
        "formal" and "informal" (alternatives; same sentence if no difference),
        "examples" (2-3 related example sentences in the target language, each with a translation in brackets),
        "pronunciation" (simple pronunciation guide using English-style spelling).
    """.trimIndent()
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
