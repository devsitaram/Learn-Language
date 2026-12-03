package com.learn.deutsch.tts

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import java.util.Random
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/** Background chosen for a story's topic. [CALM] is music only. */
enum class SoundMood {
    OCEAN, RAIN, FOREST, SPACE, CALM;

    companion object {
        /** The AI's "ocean", "Rain", … ; anything unknown becomes [CALM]. */
        fun from(name: String) = entries.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) } ?: CALM
    }
}

/**
 * Peaceful background music played quietly under a story, plus a nature layer that fits the
 * topic. Everything is synthesized ([Synth]), so no audio file ships with the app.
 */
class AmbientSound {
    @Volatile private var playing = false

    fun start(mood: SoundMood) {
        if (playing) return
        playing = true
        thread(name = "ambient-sound", isDaemon = true) { play(Synth(mood)) }
    }

    fun stop() {
        playing = false
    }

    private fun play(synth: Synth) {
        val buffer = ShortArray(SAMPLE_RATE / 10) // 100 ms per write
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(SAMPLE_RATE)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(buffer.size * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        track.play()
        while (playing) {
            for (i in buffer.indices) buffer[i] = (synth.next() * Short.MAX_VALUE).toInt().toShort()
            track.write(buffer, 0, buffer.size)
        }
        // Half-second fade-out instead of a hard click.
        val fade = SAMPLE_RATE / 2
        var j = 0
        while (j < fade) {
            val n = min(buffer.size, fade - j)
            for (i in 0 until n) buffer[i] = (synth.next() * (1.0 - (j + i).toDouble() / fade) * Short.MAX_VALUE).toInt().toShort()
            track.write(buffer, 0, n)
            j += n
        }
        track.stop()
        track.release()
    }
}

internal const val SAMPLE_RATE = 22_050

/**
 * Generates the music one sample at a time (-1..1), separate from AudioTrack so it can be tested.
 *
 * - Pad: warm, slightly detuned chords C – G – Am – F (an uplifting progression), 4 s each,
 *   cross-faded smoothly.
 * - Melody: a soft music-box arpeggio over the current chord, one note every half second.
 * - Echo: a short feedback delay that makes it sound spacious (longer for [SoundMood.SPACE]).
 * - Nature layer for the mood: waves, rain, wind with birdsong, or nothing.
 */
internal class Synth(private val mood: SoundMood, private val rate: Int = SAMPLE_RATE) {
    private val random = Random()
    private var n = 0L
    private var brown = 0.0
    private var rain = 0.0
    private val echo = DoubleArray((rate * if (mood == SoundMood.SPACE) 0.45 else 0.33).toInt())
    private var echoIndex = 0
    private var nextChirp = rate * 2L
    private var chirpStart = -rate * 10L

    // Root-position triads, low octave. Space keeps them low and dreamy; the rest one octave up.
    private val chords = listOf(
        doubleArrayOf(130.81, 164.81, 196.00), // C
        doubleArrayOf(98.00, 123.47, 146.83),  // G
        doubleArrayOf(110.00, 130.81, 164.81), // Am
        doubleArrayOf(87.31, 110.00, 130.81),  // F
    ).map { c -> if (mood == SoundMood.SPACE) c else DoubleArray(c.size) { c[it] * 2 } }

    fun next(): Double {
        val t = n.toDouble() / rate
        val music = pad(t) * 0.10 + melody(t) * 0.07
        val delayed = echo[echoIndex]
        echo[echoIndex] = music + delayed * 0.45
        echoIndex = (echoIndex + 1) % echo.size
        val wet = music + delayed * if (mood == SoundMood.SPACE) 0.5 else 0.3
        val fadeIn = min(1.0, t / 3.0)
        n++
        return ((wet + nature()) * fadeIn).coerceIn(-1.0, 1.0)
    }

    private fun pad(t: Double): Double {
        val chord = (t / CHORD_SECONDS).toInt()
        val x = min(1.0, (t - chord * CHORD_SECONDS) / 1.5)
        val w = x * x * (3 - 2 * x) // smooth cross-fade from the previous chord
        return w * chordTone(chords[chord % 4], t) + (1 - w) * chordTone(chords[(chord + 3) % 4], t)
    }

    private fun chordTone(freqs: DoubleArray, t: Double) =
        freqs.sumOf { f -> sin(TAU * f * t) + 0.5 * sin(TAU * f * 1.004 * t) } / (freqs.size * 1.5)

    private fun melody(t: Double): Double {
        val step = (t / NOTE_SECONDS).toInt()
        val local = t - step * NOTE_SECONDS
        val chord = chords[(step * NOTE_SECONDS / CHORD_SECONDS).toInt() % 4]
        val f = when (step % 4) { 0 -> chord[0]; 1 -> chord[1]; 2 -> chord[2]; else -> chord[0] * 2 } * 2
        val envelope = min(1.0, local * 200) * exp(-local * 7)
        return (sin(TAU * f * t) + 0.3 * sin(TAU * 2 * f * t)) * envelope
    }

    private fun nature(): Double {
        val white = random.nextGaussian()
        return when (mood) {
            SoundMood.OCEAN -> {
                brown = (brown + white * 0.02) * 0.998
                val swell = 0.55 + 0.45 * sin(TAU * n / (rate * 8.0))
                brown * swell * 0.30
            }
            SoundMood.RAIN -> {
                rain += 0.25 * (white - rain) // soft low-pass: a gentle hiss, not static
                rain * 0.05
            }
            SoundMood.FOREST -> {
                brown = (brown + white * 0.02) * 0.998
                brown * 0.12 + birdsong()
            }
            SoundMood.SPACE, SoundMood.CALM -> 0.0
        }
    }

    /** Every 2–5 s a bird sings three short rising chirps. */
    private fun birdsong(): Double {
        if (n >= nextChirp) {
            chirpStart = n
            nextChirp = n + (rate * (2.0 + random.nextDouble() * 3.0)).toLong()
        }
        val local = (n - chirpStart).toDouble() / rate
        if (local >= 0.36) return 0.0
        val c = local % 0.12
        if (c >= 0.08) return 0.0
        val phase = 2800 * c + 1500 * c * c / 0.16 // frequency sweeps 2.8 → 4.3 kHz
        return sin(TAU * phase) * sin(PI * c / 0.08) * 0.05
    }

    private companion object {
        const val TAU = 2 * PI
        const val CHORD_SECONDS = 4.0
        const val NOTE_SECONDS = 0.5
    }
}
