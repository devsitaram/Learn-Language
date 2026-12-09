package com.learn.deutsch.presentation.video

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.learn.deutsch.utils.CommonUrl

/**
 * The official YouTube IFrame player (https://developers.google.com/youtube/iframe_api_reference)
 * in a WebView, driven by the app's own controls. YouTube streams the video itself: nothing is
 * downloaded or extracted. Links out of the player (e.g. the YouTube logo) open in the YouTube
 * app or browser, never inside the learning screen.
 */
@SuppressLint("SetJavaScriptEnabled")
class YouTubePlayerController(context: Context, language: String) {
    var playing by mutableStateOf(false)
        private set
    var buffering by mutableStateOf(false)
        private set
    var position by mutableFloatStateOf(0f)
        private set
    var duration by mutableFloatStateOf(0f)
        private set

    /** Changes for every new video, so loop marks and similar UI state can reset. */
    var loads by mutableIntStateOf(0)
        private set

    /** The video last passed to [load]; time reports from any other video are ignored. */
    private var videoId = ""

    var onTick: (videoId: String, positionSec: Int, durationSec: Int, playing: Boolean) -> Unit =
        { _, _, _, _ -> }
    var onEnded: () -> Unit = {}
    var onError: () -> Unit = {}

    private var ready = false
    private val pending = mutableListOf<String>()

    val webView: WebView = WebView(context).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.mediaPlaybackRequiresUserGesture = false
        setBackgroundColor(android.graphics.Color.BLACK)
        addJavascriptInterface(Bridge(), "Android")
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest
            ): Boolean {
                try {
                    context.startActivity(
                        Intent(
                            Intent.ACTION_VIEW,
                            request.url
                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                } catch (_: ActivityNotFoundException) {
                }
                return true
            }
        }
        // YouTube requires an identifiable embedding origin (else "error 153"): the app's package.
        val origin = "https://${context.packageName}"
        loadDataWithBaseURL(origin, html(origin, language), "text/html", "utf-8", null)
    }

    /** Shows video [id] from [startSec]; plays at once when [play], else waits for Play. */
    fun load(id: String, startSec: Int, play: Boolean) {
        videoId = id
        position = startSec.toFloat()
        duration = 0f
        loads++
        run("load('$id',$startSec,$play)")
    }

    fun play() = run("player.playVideo()")
    fun pause() = run("player.pauseVideo()")
    fun toggle() = if (playing) pause() else play()

    fun seekTo(sec: Float) {
        val to = sec.coerceIn(0f, duration.takeIf { it > 0 } ?: Float.MAX_VALUE)
        position = to
        run("player.seekTo($to,true)")
    }

    fun seekBy(sec: Float) = seekTo(position + sec)
    fun setSpeed(rate: Float) = run("setRate($rate)")

    /** Captions off, or on in [languageCode] ("de", "en"); kept for the following videos. */
    fun setCaptions(languageCode: String?) =
        run(if (languageCode == null) "setCc(null)" else "setCc('$languageCode')")

    fun destroy() {
        webView.removeJavascriptInterface("Android")
        webView.destroy()
    }

    /** Commands sent before the player has loaded wait until it is ready. */
    private fun run(js: String) {
        if (ready) webView.evaluateJavascript(js, null) else pending += js
    }

    /** Called by the page's JavaScript (on a background thread): handled on the main thread. */
    private inner class Bridge {
        @JavascriptInterface
        fun ready() = webView.post {
            ready = true
            pending.forEach { webView.evaluateJavascript(it, null) }
            pending.clear()
        }

        @JavascriptInterface
        fun state(state: Int) = webView.post {
            playing = state == PLAYING
            buffering = state == BUFFERING
            if (state == ENDED) onEnded()
        }

        @JavascriptInterface
        fun time(id: String, current: Double, total: Double) = webView.post {
            // Right after load() the old video still reports its time: never count it for the new one.
            if (id != videoId) return@post
            position = current.toFloat()
            duration = total.toFloat()
            if (total > 0) onTick(id, current.toInt(), total.toInt(), playing)
        }

        @JavascriptInterface
        fun error(code: Int) = webView.post {
            // 2 bad id, 5 HTML5 player, 100 removed/private, 101/150 embedding blocked, 152/153 player config.
            android.util.Log.w("YouTubePlayer", "error $code for $videoId")
            onError()
        }
    }

    private companion object {
        const val ENDED = 0
        const val PLAYING = 1
        const val BUFFERING = 3

        /**
         * controls=0: the app's own controls; rel=0: related videos only from the same channel;
         * iv_load_policy=3: no annotations; fs=0/disablekb=1: fullscreen and keys via the app.
         * Speed and captions are set again whenever a video starts, as YouTube resets them.
         */
        fun html(origin: String, language: String) = """
            <!DOCTYPE html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
            <style>html,body{margin:0;padding:0;width:100%;height:100%;background:#000;overflow:hidden}
            #p{position:absolute;top:0;left:0;width:100%;height:100%}</style></head>
            <body><div id="p"></div><script>
            var player, rate = 1, cc = null, ccDone = false, cur = '';
            function applyCc() {
              if (cc) { player.loadModule('captions'); player.setOption('captions', 'track', {languageCode: cc}); }
              else { player.unloadModule('captions'); }
              ccDone = true;
            }
            function setRate(r) { rate = r; player.setPlaybackRate(r); }
            function setCc(l) { cc = l; applyCc(); }
            function load(id, s, play) {
              ccDone = false; cur = id;
              if (play) player.loadVideoById({videoId: id, startSeconds: s});
              else player.cueVideoById({videoId: id, startSeconds: s});
            }
            function onYouTubeIframeAPIReady() {
              player = new YT.Player('p', {width: '100%', height: '100%',
                playerVars: {controls: 0, playsinline: 1, rel: 0, iv_load_policy: 3, fs: 0, disablekb: 1,
                  hl: '$language', cc_lang_pref: '$language', origin: '$origin'},
                events: {
                  onReady: function () { Android.ready(); },
                  onStateChange: function (e) {
                    if (e.data == 1) { if (player.getPlaybackRate() != rate) player.setPlaybackRate(rate); if (!ccDone) applyCc(); }
                    Android.state(e.data);
                  },
                  onError: function (e) { Android.error(e.data); }
                }});
              setInterval(function () {
                if (player && player.getCurrentTime) Android.time(cur, player.getCurrentTime() || 0, player.getDuration() || 0);
              }, 1000);
            }
            </script><script src="${CommonUrl.YOUTUBE_IFRAME_API}"></script></body></html>
        """.trimIndent()
    }
}
