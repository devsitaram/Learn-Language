package com.learn.deutsch.features.translation

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import com.learn.deutsch.R
import com.learn.deutsch.ai.AiAssistant
import com.learn.deutsch.utils.core.Language
import com.learn.deutsch.utils.core.uiText
import com.learn.deutsch.data.SettingsRepository
import com.learn.deutsch.network.LinguaApi
import com.learn.deutsch.network.MyMemoryResponse
import com.learn.deutsch.network.ProxyTranslateRequest
import com.learn.deutsch.network.endpointUrl
import com.learn.deutsch.utils.CommonUrl
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.json.JsonPrimitive
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Free, keyless MyMemory API. Supports all six directions and is fine for development, but it
 * has a daily quota (about 5,000 characters anonymously) and a 500-byte limit per request.
 */
class MyMemoryProvider @Inject constructor(private val api: LinguaApi) : TranslationProvider {
    override val labelRes = R.string.provider_label_my_memory
    override val isOffline = false
    override suspend fun supports(from: Language, to: Language) = true

    override suspend fun translate(text: String, from: Language, to: Language): String =
        chunkForByteLimit(text).map { chunk ->
            // Sentence case: MyMemory's memory is case-sensitive, and lowercase input ("hello")
            // hits junk crowd entries far more often than "Hello" does.
            val query = chunk.sentenceCase()
            val r = api.myMemory(query, "${from.tag}|${to.tag}")
            if (r.quotaFinished == true) throw TranslationException(uiText(R.string.error_mymemory_quota))
            val status = (r.responseStatus as? JsonPrimitive)?.content?.toIntOrNull()
            val out = bestMatch(query, r, to)
                ?: r.responseData?.translatedText?.let(::repairMojibake)?.takeIf { fitsScript(it, to) && !isEcho(query, it) }
            if (status != 200) {
                val details = r.responseDetails?.takeIf { it.isNotBlank() }
                throw TranslationException(
                    if (details != null) uiText(R.string.error_mymemory_details, details)
                    else uiText(R.string.error_mymemory_status, status ?: 0),
                    retryable = status == 429 || (status ?: 0) >= 500,
                )
            }
            // Only junk (e.g. the input copied back): TranslationRepository then tries ML Kit and the AI.
            if (out.isNullOrBlank()) throw TranslationException(uiText(R.string.error_no_translation))
            // MyMemory often returns segments with a trailing space; keep the text fields tidy.
            out.trim()
        }.joinToString(" ")
}

private val WHITESPACE = Regex("\\s+")

/** For comparing segments: lower case, single spaces, no final punctuation ("Ich bin müde." = "ich bin müde"). */
private fun norm(s: String) =
    s.trim().trimEnd { it.isWhitespace() || it in ".!?।,;:…\"'“”" }.lowercase().replace(WHITESPACE, " ")

/**
 * A "translation" that is just the input again, e.g. "Ich bin müde" de→en = "Ich bin müde": junk
 * crowd entries do this, and English and German share a script, so [fitsScript] can't catch it.
 * A single word may really stay the same (names, "Hotel", "Computer"), so only 2+ words count.
 */
internal fun isEcho(query: String, translation: String): Boolean =
    norm(query).contains(' ') && norm(translation) == norm(query)

/**
 * Picks the most trustworthy MyMemory match for exactly this [query], or null if none is usable.
 *
 * MyMemory mixes its neural machine translation ("MT!") with crowd-sourced memory entries, and
 * crowd entries can be junk with a self-reported quality of 100 (real case: "hello" → en→ne
 * returned "c/नेपाली देखि नेवारी" and "eeddd"). So, in order:
 * 1. only matches for this exact segment (its top pick can be a fuzzy hit for another sentence,
 *    e.g. "Ich möchte Deutsch lernen" → "I also speak english.");
 *    A final ".", "!" or "?" doesn't matter: "Ich bin müde." → "I am tired." answers "Ich bin müde";
 * 2. only text in the target language's script (see [fitsScript]) that isn't the input copied back ([isEcho]);
 * 3. machine translation first, then the highest quality.
 */
internal fun bestMatch(query: String, r: MyMemoryResponse, target: Language): String? {
    val q = norm(query)
    return r.matches
        .filter { norm(it.segment) == q }
        .map { it to repairMojibake(it.translation).trim() }
        .filter { (_, text) -> text.isNotEmpty() && fitsScript(text, target) && !isEcho(query, text) }
        .maxWithOrNull(
            compareBy(
                { (m, _) -> m.createdBy == "MT!" },
                { (m, _) -> (m.quality as? JsonPrimitive)?.content?.toIntOrNull() ?: 0 },
            ),
        )
        ?.second
}

/**
 * Whether [text] is written in [target]'s script: Nepali must be mostly Devanagari, English and
 * German must contain none. Text without letters (numbers, punctuation) always fits.
 */
internal fun fitsScript(text: String, target: Language): Boolean {
    val letters = text.filter { it.isLetter() }
    if (letters.isEmpty()) return true
    val devanagari = letters.count { it in 'ऀ'..'ॿ' }
    return if (target == Language.NEPALI) devanagari * 2 >= letters.length else devanagari == 0
}

/** "hello there" → "Hello there". Scripts without case (Devanagari) are unchanged. */
internal fun String.sentenceCase(): String = replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }

/**
 * Some MyMemory memory entries are stored double-encoded: UTF-8 bytes read as Latin-1, so
 * "गुड बाइ" arrives as "à¤à¥…". Such text only contains chars ≤ U+00FF, and
 * re-encoding it as Latin-1 yields valid UTF-8. Anything else (plain ASCII, real German
 * umlauts, proper Devanagari) is returned unchanged, because it either has chars above U+00FF
 * or does not decode cleanly.
 */
internal fun repairMojibake(text: String): String {
    if (text.none { it.code in 0x80..0xFF } || text.any { it.code > 0xFF }) return text
    val bytes = text.toByteArray(Charsets.ISO_8859_1)
    val decoder = Charsets.UTF_8.newDecoder() // REPORT by default: throws on invalid UTF-8
    return try {
        decoder.decode(ByteBuffer.wrap(bytes)).toString()
    } catch (_: CharacterCodingException) {
        text
    }
}

/**
 * Last resort, used by [TranslationRepository] only when the chosen provider (and offline ML Kit)
 * has nothing usable: the app's free AI tutor model translates the text.
 */
class AiTranslationProvider @Inject constructor(private val assistant: AiAssistant) : TranslationProvider {
    override val labelRes = R.string.provider_label_ai
    override val isOffline = false
    override suspend fun supports(from: Language, to: Language) = true

    override suspend fun translate(text: String, from: Language, to: Language): String =
        assistant.translate(text, from, to).takeIf { it.isNotBlank() && fitsScript(it, to) && !isEcho(text, it) }
            ?: throw TranslationException(uiText(R.string.error_no_translation))
}

/**
 * Production provider: your backend proxy forwards to Google Cloud Translation and holds the
 * API key, so the key never ships inside the APK.
 */
class ProxyTranslationProvider @Inject constructor(
    private val api: LinguaApi,
    private val settings: SettingsRepository,
) : TranslationProvider {
    override val labelRes = R.string.provider_label_proxy
    override val isOffline = false
    override suspend fun supports(from: Language, to: Language) = true

    override suspend fun translate(text: String, from: Language, to: Language): String {
        val base = settings.settings.first().proxyUrl
        if (base.isBlank()) throw TranslationException(uiText(R.string.error_proxy_not_set))
        val url = endpointUrl(base, CommonUrl.PROXY_TRANSLATE) ?: throw TranslationException(uiText(R.string.error_invalid_url, base))
        return api.proxyTranslate(url, ProxyTranslateRequest(text, from.tag, to.tag)).translatedText.trim()
    }
}

/**
 * On-device ML Kit translation. It works offline once the models are downloaded, but ML Kit has
 * no Nepali model, so only English ↔ German is possible. [supports] asks ML Kit itself instead
 * of hard-coding that, so a future Nepali model would simply start working.
 */
@Singleton
class MlKitProvider @Inject constructor() : TranslationProvider {
    override val labelRes = R.string.provider_label_mlkit
    override val isOffline = true

    /** One client per language pair; creating a Translator loads a model, so they are reused. */
    private val clients = ConcurrentHashMap<Pair<String, String>, Translator>()
    private val models = RemoteModelManager.getInstance()

    fun mlCode(lang: Language): String? = TranslateLanguage.fromLanguageTag(lang.tag)

    suspend fun downloadedLanguages(): Set<Language> {
        val tags = models.getDownloadedModels(TranslateRemoteModel::class.java).await().map { it.language }.toSet()
        return Language.entries.filter { mlCode(it) in tags }.toSet()
    }

    suspend fun download(lang: Language, wifiOnly: Boolean) {
        val code = mlCode(lang)
            ?: throw TranslationException(uiText(R.string.error_mlkit_language, uiText(lang.nameRes)))
        val conditions = DownloadConditions.Builder().apply { if (wifiOnly) requireWifi() }.build()
        models.download(TranslateRemoteModel.Builder(code).build(), conditions).await()
    }

    suspend fun delete(lang: Language) {
        val code = mlCode(lang) ?: return
        models.deleteDownloadedModel(TranslateRemoteModel.Builder(code).build()).await()
    }

    override suspend fun supports(from: Language, to: Language): Boolean {
        return !(mlCode(from) == null || mlCode(to) == null) && downloadedLanguages().containsAll(listOf(from, to))
    }

    override suspend fun translate(text: String, from: Language, to: Language): String {
        val src = mlCode(from)
        val dst = mlCode(to)
        if (src == null || dst == null) {
            throw TranslationException(uiText(R.string.error_mlkit_pair, uiText(from.nameRes), uiText(to.nameRes)))
        }
        // Checked first so ML Kit never starts an implicit model download in the middle of typing.
        if (!supports(from, to)) throw TranslationException(uiText(R.string.error_mlkit_model_missing))
        val client = clients.getOrPut(src to dst) {
            Translation.getClient(TranslatorOptions.Builder().setSourceLanguage(src).setTargetLanguage(dst).build())
        }
        return client.translate(text).await()
    }
}

private val SENTENCE_END = Regex("(?<=[.!?।])\\s+")

/**
 * Splits [text] so that every chunk fits MyMemory's 500-byte request limit (450 leaves a safety
 * margin). It splits on sentence ends first, including the Devanagari danda "।", then on spaces
 * for sentences that are still too long. The limit is in UTF-8 bytes, not characters, because a
 * Devanagari character takes three bytes.
 */
internal fun chunkForByteLimit(text: String, maxBytes: Int = 450): List<String> {
    fun bytes(s: String) = s.toByteArray(Charsets.UTF_8).size
    if (bytes(text) <= maxBytes) return listOf(text)
    val pieces = text.split(SENTENCE_END).flatMap { sentence ->
        if (bytes(sentence) <= maxBytes) listOf(sentence) else sentence.split(WHITESPACE)
    }
    val chunks = mutableListOf<String>()
    val current = StringBuilder()
    for (p in pieces) {
        if (current.isNotEmpty() && bytes("$current $p") > maxBytes) {
            chunks += current.toString()
            current.clear()
        }
        if (current.isNotEmpty()) current.append(' ')
        current.append(p)
    }
    if (current.isNotEmpty()) chunks += current.toString()
    return chunks
}
