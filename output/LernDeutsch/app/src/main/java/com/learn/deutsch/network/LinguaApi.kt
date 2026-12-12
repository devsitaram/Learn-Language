package com.learn.deutsch.network

import com.learn.deutsch.utils.CommonUrl
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Query
import retrofit2.http.Url

/**
 * All HTTP endpoints. MyMemory has a fixed base URL; the proxy and AI endpoints are configured
 * by the user in Settings, so their absolute URL is passed in with @Url.
 */
interface LinguaApi {
    @GET(CommonUrl.MY_MEMORY_GET)
    suspend fun myMemory(
        @Query(CommonUrl.QUERY_TEXT) q: String,
        @Query(CommonUrl.QUERY_LANG_PAIR) langPair: String,
    ): MyMemoryResponse

    @POST
    suspend fun proxyTranslate(@Url url: String, @Body body: ProxyTranslateRequest): ProxyTranslateResponse

    @POST
    suspend fun chat(
        @Url url: String,
        @Header("Authorization") authHeader: String?,
        @Body body: ChatRequest,
    ): ChatResponse
}

/**
 * `{base}/{path}` as an absolute http(s) URL, or null when [base] isn't one.
 *
 * Retrofit resolves a relative @Url against [CommonUrl.MY_MEMORY_BASE], so without this check a
 * typo such as "my-proxy.dev" would silently send the user's text to the wrong server.
 * A [base] that already ends in [path] (a full endpoint copied from API docs) is not doubled.
 */
fun endpointUrl(base: String, path: String): String? =
    "${base.trim().trimEnd('/').removeSuffix("/$path")}/$path".toHttpUrlOrNull()?.toString()

/** MyMemory response. Everything is optional because error responses leave most fields out. */
@Serializable
data class MyMemoryResponse(
    val responseData: MyMemoryData? = null,
    // MyMemory returns this as a number or a quoted string depending on the error.
    val responseStatus: JsonElement? = null,
    val responseDetails: String? = null,
    val quotaFinished: Boolean? = null,
    val matches: List<MyMemoryMatch> = emptyList(),
)

/**
 * One translation-memory match. [quality] is a number or a quoted string depending on its source.
 * [createdBy] is "MT!" for MyMemory's own machine translation of the query; anything else is a
 * crowdsourced entry, whose self-reported quality cannot be trusted.
 */
@Serializable
data class MyMemoryMatch(
    val segment: String = "",
    val translation: String = "",
    val quality: JsonElement? = null,
    @SerialName("created-by") val createdBy: String? = null,
)

@Serializable
data class MyMemoryData(val translatedText: String? = null)

@Serializable
data class ProxyTranslateRequest(val q: String, val source: String, val target: String)

@Serializable
data class ProxyTranslateResponse(val translatedText: String)

/**
 * OpenAI-compatible chat request. `response_format` asks the model for a pure JSON reply; null
 * leaves it out for plain-text replies (providers such as Groq reject JSON mode unless the prompt
 * asks for JSON).
 */
@Serializable
data class ChatRequest(
    val model: String,
    val messages: List<ChatMessage>,
    val temperature: Double = 0.3,
    @SerialName("response_format") val responseFormat: ResponseFormat? = ResponseFormat(),
    /** True: the reply comes in pieces (server-sent events) while it is written; null: left out. */
    val stream: Boolean? = null,
)

@Serializable
data class ResponseFormat(val type: String = "json_object")

/** Used in both directions. In a response [content] can be null, e.g. for a refusal. */
@Serializable
data class ChatMessage(val role: String = "", val content: String? = null)

@Serializable
data class ChatResponse(val choices: List<ChatChoice> = emptyList())

@Serializable
data class ChatChoice(val message: ChatMessage? = null)
