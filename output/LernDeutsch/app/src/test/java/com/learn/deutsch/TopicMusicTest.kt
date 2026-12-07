package com.learn.deutsch

import com.learn.deutsch.ai.parseStory
import com.learn.deutsch.di.AppModule
import com.learn.deutsch.network.parseMusic
import org.junit.Assert.assertEquals
import org.junit.Test

/** AI Speech background music: the AI's search words and the Open verse tracks. */
class TopicMusicTest {
    /** Trimmed real Open verse audio response (2026-12-05), plus entries that must be skipped. */
    private val response = """
        {"result_count":193,"results":[
          {"title":"Motivation","creator":"Alumo","source":"jamendo","license":"by-sa","license_version":"3.0",
           "duration":226000,"filetype":"mp32","url":"https://prod-1.storage.jamendo.com/?trackid=1299754&format=mp32",
           "genres":["filmscore"],"tags":[{"name":"instrumental"},{"name":"speed_medium"}]},
          {"title":"Song","creator":"S","source":"jamendo","license":"by","license_version":"3.0",
           "duration":200000,"filetype":"mp32","url":"https://example.com/vocals.mp3","genres":["pop"],"tags":[{"name":"vocal"}]},
          {"title":"Fast","creator":"F","source":"jamendo","license":"by","license_version":"3.0",
           "duration":200000,"filetype":"mp32","url":"https://example.com/fast.mp3","genres":["filmscore"],
           "tags":[{"name":"instrumental"},{"name":"speed_high"}]},
          {"title":"Loud","creator":"L","source":"jamendo","license":"by","license_version":"3.0",
           "duration":200000,"filetype":"mp32","url":"https://example.com/loud.mp3","genres":["dubstep"],
           "tags":[{"name":"instrumental"}]},
          {"title":"Gloom","creator":"G","source":"jamendo","license":"by","license_version":"3.0",
           "duration":200000,"filetype":"mp32","url":"https://example.com/dark.mp3","genres":["filmscore"],
           "tags":[{"name":"instrumental"},{"name":"dark"}]},
          {"title":"Rise","creator":"R","source":"jamendo","license":"by","license_version":"3.0",
           "duration":200000,"filetype":"mp32","url":"https://example.com/epic.mp3","genres":["filmscore"],
           "tags":[{"name":"instrumental"},{"name":"epic"},{"name":"uplifting"}]},
          {"title":"Jingle","creator":"X","source":"jamendo","license":"by","license_version":"4.0",
           "duration":20000,"filetype":"mp32","url":"https://example.com/short.mp3"},
          {"title":"Wave","creator":"Y","source":"wikimedia_audio","license":"cc0",
           "duration":200000,"filetype":"ogg","url":"https://example.com/track.ogg"}
        ]}
    """.trimIndent()

    @Test
    fun playableTracksWithCredit() {
        val tracks = parseMusic(response, AppModule.json())
        // Skipped: vocals, fast, loud genre, gloomy, the 20 s jingle, the OGG file.
        // The motivating one (epic, uplifting) comes first although Open verse listed it later.
        assertEquals(listOf("https://example.com/epic.mp3", "https://prod-1.storage.jamendo.com/?trackid=1299754&format=mp32"), tracks.map { it.url })
        assertEquals(2, tracks[0].motivating)
        assertEquals("«Motivation» – Alumo · Jamendo · CC BY-SA 3.0", tracks[1].credit)
    }

    @Test
    fun aiPicksMusicSearchWords() {
        val story = parseStory("MOOD: space\nMUSIC: cinematic\nWIKI: Moon\nTITLE: Der Mond!\n\nText")
        assertEquals("cinematic", story.music)
        assertEquals("", parseStory("TITLE: Der Mond!\n\nText").music) // forgotten: general inspiring music
    }
}
