package com.learn.deutsch

import com.learn.deutsch.utils.core.Language
import com.learn.deutsch.network.LinguaApi
import com.learn.deutsch.features.translation.MyMemoryProvider
import com.learn.deutsch.utils.CommonUrl
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

/**
 * Hits the real free MyMemory API for all six directions. Skipped unless LIVE_TRANSLATION=1:
 *   LIVE_TRANSLATION=1 ./gradlew :app:testDebugUnitTest --tests '*LiveTranslationTest'
 */
class LiveTranslationTest {
    @Test
    fun allSixDirectionsAgainstRealApi() = runTest {
        assumeTrue(System.getenv("LIVE_TRANSLATION") == "1")
        val api = Retrofit.Builder().baseUrl(CommonUrl.MY_MEMORY_BASE).client(OkHttpClient())
            .addConverterFactory(Json { ignoreUnknownKeys = true }.asConverterFactory("application/json".toMediaType()))
            .build().create(LinguaApi::class.java)
        val provider = MyMemoryProvider(api)
        val sample = PHRASES[1]
        for (from in Language.entries) for (to in from.others) {
            val out = provider.translate(sample.getValue(from), from, to)
            println("$from → $to: ${sample.getValue(from)}  ⇒  $out")
            assertTrue("$from→$to empty", out.isNotBlank())
            // Meaning check: "I want to learn German" must mention German / learning in the target language.
            val keyword = when (to) {
                Language.ENGLISH -> "german"
                Language.GERMAN -> "deutsch"
                Language.NEPALI -> "जर्मन"
            }
            assertTrue("$from→$to lost meaning: $out", out.lowercase().contains(keyword))
        }
    }
}
