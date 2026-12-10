package com.learn.deutsch

import com.learn.deutsch.utils.core.Language.ENGLISH
import com.learn.deutsch.utils.core.Language.GERMAN
import com.learn.deutsch.utils.core.Language.NEPALI
import com.learn.deutsch.data.AppSettings
import com.learn.deutsch.data.ProviderMode
import com.learn.deutsch.features.translation.TranslationException
import com.learn.deutsch.features.translation.TranslationRepository
import com.learn.deutsch.features.translation.chunkForByteLimit
import com.learn.deutsch.features.translation.toTranslationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException
import kotlin.time.Duration.Companion.milliseconds

class TranslationRepositoryTest {
    // Distinct fake label resource IDs so tests can tell which provider answered.
    private val online = FakeProvider(labelRes = 1)
    private val offline = FakeProvider(labelRes = 2, isOffline = true)
    private val settings = MutableStateFlow(AppSettings())
    private val repo = TranslationRepository(
        mapOf(ProviderMode.MYMEMORY to online, ProviderMode.OFFLINE to offline), settings, retryDelay = 1.milliseconds,
    )

    @Test
    fun usesConfiguredProvider() = runTest {
        val r = repo.translate("I want to learn German.", ENGLISH, GERMAN)
        assertEquals("Ich möchte Deutsch lernen.", r.text)
        assertFalse(r.offline)
        assertEquals(1, online.calls.size)
        assertTrue(offline.calls.isEmpty())
    }

    @Test
    fun cachesDuplicateRequests() = runTest {
        repeat(3) { repo.translate("I want to learn German.", ENGLISH, GERMAN) }
        assertEquals(1, online.calls.size)
    }

    @Test
    fun retriesTransientFailure() = runTest {
        online.failures += transient()
        assertEquals("Ich möchte Deutsch lernen.", repo.translate("I want to learn German.", ENGLISH, GERMAN).text)
        assertEquals(2, online.calls.size)
    }

    @Test
    fun doesNotRetryPermanentFailure() = runTest {
        online.failures += permanent()
        settings.value = AppSettings(offlineFallback = false)
        try {
            repo.translate("x", ENGLISH, GERMAN); fail()
        } catch (e: TranslationException) {
            assertEquals(1, online.calls.size)
        }
    }

    /** MyMemory has no usable translation and ML Kit isn't allowed: the AI translates it. */
    @Test
    fun aiTranslatesWhenOnlineAndOfflineCannot() = runTest {
        val ai = FakeProvider(labelRes = 3)
        val withAi = TranslationRepository(
            mapOf(ProviderMode.MYMEMORY to online, ProviderMode.OFFLINE to offline), settings,
            retryDelay = 1.milliseconds, aiFallback = ai,
        )
        online.failures += permanent()
        settings.value = AppSettings(offlineFallback = false)
        val r = withAi.translate("I want to learn German.", ENGLISH, GERMAN)
        assertEquals(3, r.providerLabel)
        assertEquals(1, ai.calls.size)
        assertTrue(offline.calls.isEmpty())
    }

    @Test
    fun fallsBackToOfflineWhenOnlineFails() = runTest {
        repeat(2) { online.failures += transient() }
        val r = repo.translate("I want to learn German.", ENGLISH, GERMAN)
        assertTrue(r.offline)
        assertEquals(2, r.providerLabel)
    }

    @Test
    fun offlineFallbackIsNotCached() = runTest {
        repeat(2) { online.failures += transient() }
        assertTrue(repo.translate("I want to learn German.", ENGLISH, GERMAN).offline)
        // Network is back: the next identical request goes online again.
        assertFalse(repo.translate("I want to learn German.", ENGLISH, GERMAN).offline)
    }

    @Test
    fun noOfflineFallbackForUnsupportedPair() = runTest {
        repeat(2) { online.failures += transient() }
        offline.supported = false // e.g. Nepali: no ML Kit model
        try {
            repo.translate("I want to learn German.", ENGLISH, NEPALI); fail()
        } catch (e: TranslationException) {
            assertTrue(offline.calls.isEmpty())
        }
    }

    @Test
    fun noFallbackWhenDisabled() = runTest {
        settings.value = AppSettings(offlineFallback = false)
        repeat(2) { online.failures += transient() }
        try {
            repo.translate("x", ENGLISH, GERMAN); fail()
        } catch (_: TranslationException) {
        }
        assertTrue(offline.calls.isEmpty())
    }

    @Test
    fun emptyAndSameLanguageInputsSkipApi() = runTest {
        assertEquals("", repo.translate("   ", ENGLISH, GERMAN).text)
        assertEquals("hallo", repo.translate("hallo", GERMAN, GERMAN).text)
        assertTrue(online.calls.isEmpty())
    }

    @Test
    fun networkErrorsAreRetryable() {
        assertTrue(IOException().toTranslationException().retryable)
        assertFalse(IllegalStateException("x").toTranslationException().retryable)
    }

    @Test
    fun longDevanagariIsChunkedUnderByteLimit() {
        val sentence = "म जर्मनी जान चाहन्छु। "
        val text = sentence.repeat(40).trim()
        val chunks = chunkForByteLimit(text)
        assertTrue(chunks.size > 1)
        assertTrue(chunks.all { it.toByteArray().size <= 450 })
        assertEquals(text.split(Regex("\\s+")), chunks.joinToString(" ").split(Regex("\\s+")))
        assertEquals(listOf("short"), chunkForByteLimit("short"))
    }
}
