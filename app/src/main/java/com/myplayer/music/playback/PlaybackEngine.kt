package com.myplayer.music.playback

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import java.nio.ByteBuffer

/**
 * Process-wide audio player. Owned by the application so the foreground
 * playback service and the UI (including a recreated Activity) share one
 * ExoPlayer instance. All methods must be called from the main thread.
 */
class PlaybackEngine(context: Context) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private var player: ExoPlayer? = null

    val spectrum = Spectrum()

    var onPlaybackState: (() -> Unit)? = null
    var onEnded: (() -> Unit)? = null
    var onError: ((PlaybackException) -> Unit)? = null

    var currentUrl: String? = null
        private set
    var volume: Float = 0.75f
        set(value) {
            field = value.coerceIn(0f, 1f)
            player?.volume = field
        }

    private fun ensurePlayer(): ExoPlayer {
        player?.let { return it }
        val created = ExoPlayer.Builder(appContext, renderers()).build()
        created.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build(),
            true,
        )
        created.setHandleAudioBecomingNoisy(true)
        created.volume = volume
        created.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) onEnded?.invoke()
                onPlaybackState?.invoke()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                onPlaybackState?.invoke()
            }

            override fun onPlayerError(error: PlaybackException) {
                onError?.invoke(error)
                onPlaybackState?.invoke()
            }
        })
        player = created
        return created
    }

    private fun renderers() = object : DefaultRenderersFactory(appContext) {
        override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink {
            val tee = TeeAudioProcessor(object : TeeAudioProcessor.AudioBufferSink {
                override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) = spectrum.reset(sampleRateHz, channelCount)
                override fun handleBuffer(buffer: ByteBuffer) = spectrum.write(buffer)
            })
            return DefaultAudioSink.Builder(context)
                .setEnableFloatOutput(enableFloatOutput)
                .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                .setAudioProcessors(arrayOf(tee))
                .build()
        }
    }

    fun load(url: String, positionMs: Long, playWhenReady: Boolean) {
        val p = ensurePlayer()
        currentUrl = url
        spectrum.baseMs = positionMs.coerceAtLeast(0L)
        p.setMediaItem(MediaItem.fromUri(url), positionMs.coerceAtLeast(0L))
        p.prepare()
        p.playWhenReady = playWhenReady
    }

    fun play() {
        val p = player ?: return
        if (p.playbackState == Player.STATE_IDLE || p.playbackState == Player.STATE_ENDED) {
            p.prepare()
        }
        p.playWhenReady = true
    }

    fun pause() {
        player?.playWhenReady = false
    }

    fun stop() {
        val p = player
        if (p != null) {
            p.stop()
            p.clearMediaItems()
        }
        currentUrl = null
    }

    fun seekTo(positionMs: Long) {
        spectrum.baseMs = positionMs.coerceAtLeast(0L)
        player?.seekTo(positionMs.coerceAtLeast(0L))
    }

    fun currentPosition(): Long = player?.currentPosition?.coerceAtLeast(0L) ?: 0L

    fun duration(): Long {
        val value = player?.duration ?: 0L
        return if (value > 0L) value else 0L
    }

    fun bufferedPosition(): Long = player?.bufferedPosition?.coerceAtLeast(0L) ?: 0L

    fun isPlaying(): Boolean = player?.isPlaying == true

    fun playWhenReady(): Boolean = player?.playWhenReady == true

    fun isBuffering(): Boolean = player?.playbackState == Player.STATE_BUFFERING

    fun hasError(): Boolean = player?.playerError != null

    fun release() {
        player?.release()
        player = null
        currentUrl = null
    }

    /** Runs a block on the main thread (service commands may arrive off-main). */
    fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else mainHandler.post(block)
    }
}
