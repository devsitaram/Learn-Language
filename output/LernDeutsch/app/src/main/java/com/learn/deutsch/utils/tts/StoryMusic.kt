package com.learn.deutsch.utils.tts

import android.media.AudioAttributes
import android.media.MediaPlayer
import com.learn.deutsch.network.MusicTrack

/**
 * AI Speech background music: a real track streamed quietly in a loop under the narration, or the
 * synthesized [AmbientSound] when there is none (offline, nothing found) or it can't be played.
 * [stop] pauses, so the next [start] with the same track continues where it was.
 * Call from the main thread.
 */
class StoryMusic {
    private val ambient = AmbientSound()
    private var player: MediaPlayer? = null
    private var playerUrl: String? = null
    private var prepared = false
    private var wanted = false

    fun start(track: MusicTrack?, mood: SoundMood) {
        wanted = true
        if (track == null) {
            ambient.start(mood)
            return
        }
        ambient.stop()
        if (playerUrl != track.url) open(track, mood)
        if (prepared) player?.start()
    }

    fun stop() {
        wanted = false
        ambient.stop()
        player?.takeIf { prepared && it.isPlaying }?.pause()
    }

    fun release() {
        stop()
        player?.release()
        player = null
        playerUrl = null
        prepared = false
    }

    private fun open(track: MusicTrack, mood: SoundMood) {
        player?.release()
        prepared = false
        playerUrl = track.url
        player = MediaPlayer().apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            isLooping = true
            setVolume(VOLUME, VOLUME) // quietly under the voice
            setOnPreparedListener {
                prepared = true
                if (wanted) it.start()
            }
            // Stream failed (connection lost, bad file): the synthesized music takes over.
            setOnErrorListener { mp, _, _ ->
                mp.release()
                if (player === mp) {
                    player = null
                    prepared = false
                }
                if (wanted) ambient.start(mood)
                true
            }
            runCatching {
                setDataSource(track.url)
                prepareAsync()
            }.onFailure { if (wanted) ambient.start(mood) }
        }
    }

    private companion object {
        const val VOLUME = 0.18f
    }
}
