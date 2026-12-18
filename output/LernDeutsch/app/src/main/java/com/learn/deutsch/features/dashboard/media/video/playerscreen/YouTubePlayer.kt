package com.learn.deutsch.features.dashboard.media.video.playerscreen

import android.annotation.SuppressLint
import android.content.Context
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.PlayerConstants
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.YouTubePlayer
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.AbstractYouTubePlayerListener
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.options.IFramePlayerOptions
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.views.YouTubePlayerView

/**
 * The official YouTube IFrame player, through android-youtube-player
 * (https://github.com/PierfrancescoSoffritti/android-youtube-player), driven by the app's own
 * controls. YouTube streams the video itself: nothing is downloaded or extracted.
 */
class YouTubePlayerController(context: Context, language: String) {
    var playing by mutableStateOf(false)
        private set
    var buffering by mutableStateOf(false)
        private set

    /** False after [load] until the video first plays: the app shows the thumbnail meanwhile. */
    var started by mutableStateOf(false)
        private set
    var position by mutableFloatStateOf(0f)
        private set
    var duration by mutableFloatStateOf(0f)
        private set

    /** Share of the video already downloaded (0–1), for the seek bar's buffered part. */
    var loaded by mutableFloatStateOf(0f)
        private set

    /** Shorts: YouTube's own buttons take touches. Otherwise only the app's controls do. */
    var interactive = false

    /** Changes for every new video, so loop marks and similar UI state can reset. */
    var loads by mutableIntStateOf(0)
        private set

    /** Fullscreen players shown: while there is one, it holds [view], else the player screen. */
    var fullscreenHosts by mutableIntStateOf(0)

    /** The video last passed to [load] or [preload]. */
    var videoId by mutableStateOf("")
        private set

    /** [preload]ed and muted, until it stops on its first frame or [play] takes over. */
    private var preloading = false

    /** False right after [load] until the new video starts: late time reports are the old video's. */
    private var current = false
    private var lastTick = 0L

    var onTick: (videoId: String, positionSec: Int, durationSec: Int, playing: Boolean) -> Unit =
        { _, _, _, _ -> }
    var onEnded: () -> Unit = {}
    var onError: () -> Unit = {}

    private var player: YouTubePlayer? = null
    private val pending = mutableListOf<(YouTubePlayer) -> Unit>()

    /** Speed and captions: YouTube resets them for every video, so they are applied again on play. */
    private var rate = 1f
    private var captions: String? = null
    private var captionsApplied = false

    val view: YouTubePlayerView = YouTubePlayerView(context).apply {
        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        enableAutomaticInitialization = false
        // controls=0: the app's own controls; rel=0: related videos only from the same channel;
        // iv_load_policy=3: no annotations; fs=0: fullscreen via the app.
        val options = IFramePlayerOptions.Builder(context)
            .controls(0).rel(0).ivLoadPolicy(3).fullscreen(0).langPref(language)
            .build()
        initialize(Listener(), options)
    }

    /** Shows video [id] from [startSec]; plays at once when [play], else waits for Play. */
    fun load(id: String, startSec: Int, play: Boolean) {
        videoId = id
        current = false
        started = false
        captionsApplied = false
        position = startSec.toFloat()
        duration = 0f
        loaded = 0f
        loads++
        if (preloading) { preloading = false; run { it.unMute() } }
        run { if (play) it.loadVideo(id, startSec.toFloat()) else it.cueVideo(id, startSec.toFloat()) }
    }

    /**
     * Shorts: buffers video [id] muted and stops on its first frame, so a later [play] starts at
     * once with no spinner ([cueVideo][YouTubePlayer.cueVideo] alone downloads nothing).
     */
    fun preload(id: String) {
        load(id, 0, play = true)
        preloading = true
        run { it.mute() }
    }

    fun play() = run {
        if (preloading) { preloading = false; it.unMute() }
        it.play()
    }

    fun pause() = run { it.pause() }
//    fun toggle() = if (playing) pause() else play()

    fun seekTo(sec: Float) {
        val to = sec.coerceIn(0f, duration.takeIf { it > 0 } ?: Float.MAX_VALUE)
        position = to
        run { it.seekTo(to) }
    }

    fun seekBy(sec: Float) = seekTo(position + sec)

    fun setSpeed(rate: Float) {
        this.rate = rate
        run { js("player.setPlaybackRate($rate)") }
    }

    /** Captions off, or on in [languageCode] ("de", "en"); kept for the following videos. */
    fun setCaptions(languageCode: String?) {
        captions = languageCode
        run { applyCaptions() }
    }

    fun destroy() = view.release()

    /** Commands sent before the player has loaded wait until it is ready. */
    private fun run(command: (YouTubePlayer) -> Unit) {
        player?.let(command) ?: pending.add(command)
    }

    // ponytail: the library has no captions API and only 5 fixed speeds; its page keeps the
    // IFrame player in the global `player`, so both go through JavaScript on its WebView.
    private fun js(code: String) = findWebView(view)?.evaluateJavascript(code, null)

    private fun applyCaptions() {
        captionsApplied = true
        js(
            captions?.let { "player.loadModule('captions');player.setOption('captions','track',{languageCode:'$it'})" }
                ?: "player.unloadModule('captions')"
        )
    }

    private fun findWebView(v: View): WebView? = when (v) {
        is WebView -> v
        is ViewGroup -> (0 until v.childCount).firstNotNullOfOrNull { findWebView(v.getChildAt(it)) }
        else -> null
    }

    private inner class Listener : AbstractYouTubePlayerListener() {
        @SuppressLint("ClickableViewAccessibility") // Blocks input on purpose; nothing to click.
        override fun onReady(youTubePlayer: YouTubePlayer) {
            player = youTubePlayer
            // Only the app's controls (unless [interactive]): a tap or mouse hover on YouTube's page shows its own buttons.
            findWebView(view)?.apply {
                setOnTouchListener { _, _ -> !interactive }
                setOnHoverListener { _, _ -> !interactive }
                setOnGenericMotionListener { _, _ -> !interactive }
            }
            pending.forEach { it(youTubePlayer) }
            pending.clear()
        }

        override fun onStateChange(youTubePlayer: YouTubePlayer, state: PlayerConstants.PlayerState) {
            // UNSTARTED / VIDEO_CUED: the video from the last load() has taken over.
            if (state == PlayerConstants.PlayerState.UNSTARTED || state == PlayerConstants.PlayerState.VIDEO_CUED) current = true
            playing = state == PlayerConstants.PlayerState.PLAYING
            buffering = state == PlayerConstants.PlayerState.BUFFERING
            if (playing && preloading) {
                // A preloaded Short: its first frame is showing and data is buffering; wait for play().
                preloading = false
                youTubePlayer.pause()
                youTubePlayer.seekTo(0f)
                youTubePlayer.unMute()
            }
            if (playing) {
                current = true
                started = true
                if (rate != 1f) js("player.setPlaybackRate($rate)")
                if (!captionsApplied) applyCaptions()
            }
            if (state == PlayerConstants.PlayerState.ENDED) onEnded()
        }

        override fun onVideoDuration(youTubePlayer: YouTubePlayer, duration: Float) {
            if (current) this@YouTubePlayerController.duration = duration
        }

        override fun onVideoLoadedFraction(youTubePlayer: YouTubePlayer, loadedFraction: Float) {
            if (current) loaded = loadedFraction
        }

        override fun onCurrentSecond(youTubePlayer: YouTubePlayer, second: Float) {
            if (!current) return
            position = second
            // Reported every 100 ms; progress is saved (and watch time counted) once a second.
            val now = SystemClock.elapsedRealtime()
            if (duration > 0 && now - lastTick >= 1000) {
                lastTick = now
                onTick(videoId, second.toInt(), duration.toInt(), playing)
            }
        }

        override fun onError(youTubePlayer: YouTubePlayer, error: PlayerConstants.PlayerError) {
            Log.w("YouTubePlayer", "error $error for $videoId")
            onError()
        }
    }
}
