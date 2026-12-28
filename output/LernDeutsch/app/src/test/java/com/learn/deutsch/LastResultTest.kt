package com.learn.deutsch

import com.learn.deutsch.data.lastResult
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

/** Offline lists: the last good result comes back when fetching fails. */
class LastResultTest {
    @get:Rule val tmp = TemporaryFolder()
    private val json = Json
    private val list = ListSerializer(String.serializer())

    @Test
    fun offlineGivesTheLastResult() = runTest {
        val dir = tmp.newFolder()
        assertEquals(listOf("a", "b"), lastResult(dir, json, "feed", list) { listOf("a", "b") })
        assertEquals(listOf("a", "b"), lastResult(dir, json, "feed", list) { throw IOException("offline") })
        // A newer result replaces it; another key has nothing kept, so its error stays.
        lastResult(dir, json, "feed", list) { listOf("c") }
        assertEquals(listOf("c"), lastResult(dir, json, "feed", list) { throw IOException("offline") })
        assertThrows(IOException::class.java) {
            kotlinx.coroutines.runBlocking { lastResult(dir, json, "other", list) { throw IOException("offline") } }
        }
    }
}
