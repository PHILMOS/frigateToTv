package dev.philmos.frigatetotv

import android.content.Context
import android.view.SurfaceView
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.mp4.FragmentedMp4Extractor
import androidx.media3.extractor.text.SubtitleParser
import dev.philmos.frigatetotv.core.FrigateClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Lit le direct d'une caméra à la fois, reste proche du temps réel et se reconnecte seul. */
@OptIn(UnstableApi::class)
class LivePlayer(
    context: Context,
    private val scope: CoroutineScope,
    surface: SurfaceView,
    private val onState: (State) -> Unit,
    private val onSize: (width: Int, height: Int, pixelRatio: Float) -> Unit,
    /** Ne décode pas le son : à plusieurs, chaque décodeur compte. */
    silent: Boolean = false,
) {
    enum class State { CONNECTING, PLAYING, FAILED }

    private var client: FrigateClient? = null
    private var source: String? = null
    private var failures = 0
    private var retry: Job? = null
    private var lastProgress = 0L
    private var lastPosition = -1L
    private var playing = false
    private val watcher: Job

    private val player = ExoPlayer.Builder(context)
        .setLoadControl(
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(MAX_BUFFER_MS, MAX_BUFFER_MS, START_BUFFER_MS, START_BUFFER_MS)
                .setPrioritizeTimeOverSizeThresholds(true)
                .build()
        )
        .build()

    init {
        player.setVideoSurfaceView(surface)
        player.playWhenReady = true
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, silent).build()
        player.addListener(object : Player.Listener {
            override fun onRenderedFirstFrame() {
                playing = true
                failures = 0
                onState(State.PLAYING)
            }

            override fun onVideoSizeChanged(size: VideoSize) {
                if (size.width > 0 && size.height > 0) onSize(size.width, size.height, size.pixelWidthHeightRatio)
            }

            override fun onPlayerError(error: PlaybackException) = reconnect()

            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) reconnect()
            }
        })
        watcher = scope.launch {
            while (true) {
                delay(500)
                watch()
            }
        }
    }

    var sound: Boolean
        get() = player.volume > 0f
        set(value) { player.volume = if (value) 1f else 0f }

    fun play(client: FrigateClient, source: String) {
        this.client = client
        this.source = source
        failures = 0
        connect()
    }

    fun stop() {
        source = null
        retry?.cancel()
        retry = null
        playing = false
        player.stop()
        player.clearMediaItems()
    }

    fun release() {
        stop()
        watcher.cancel()
        player.release()
    }

    private fun connect() {
        val client = client ?: return
        val source = source ?: return
        retry?.cancel()
        retry = null
        playing = false
        lastPosition = -1
        lastProgress = now()
        onState(if (failures == 0) State.CONNECTING else State.FAILED)
        val extractors = ExtractorsFactory { arrayOf(FragmentedMp4Extractor(SubtitleParser.Factory.UNSUPPORTED)) }
        val media = ProgressiveMediaSource.Factory(MseDataSource.Factory(client, source), extractors)
            // Une coupure remonte tout de suite : c'est reconnect() qui décide de la suite.
            .setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(0))
            .createMediaSource(MediaItem.fromUri("frigate://live"))
        player.setPlaybackSpeed(1f)
        player.setMediaSource(media)
        player.prepare()
    }

    private fun reconnect() {
        if (source == null || retry?.isActive == true) return
        playing = false
        player.stop()
        failures++
        onState(State.FAILED)
        val wait = (1_000L shl (failures - 1).coerceAtMost(5)).coerceAtMost(30_000L)
        retry = scope.launch {
            delay(wait)
            retry = null
            connect()
        }
    }

    /** Rattrape le retard en accélérant un peu, et relance un flux figé. */
    private fun watch() {
        if (source == null || retry != null) return
        val position = player.currentPosition
        if (position != lastPosition) {
            lastPosition = position
            lastProgress = now()
        } else if (now() - lastProgress > STALL_MS) {
            reconnect()
            return
        }
        if (!playing) return
        val delay = player.totalBufferedDuration
        when {
            delay > TOO_LATE_MS -> connect()
            delay > LATE_MS && player.playbackParameters.speed == 1f -> player.setPlaybackSpeed(1.1f)
            delay < ON_TIME_MS && player.playbackParameters.speed != 1f -> player.setPlaybackSpeed(1f)
        }
    }

    private fun now() = System.nanoTime() / 1_000_000

    private companion object {
        const val START_BUFFER_MS = 300
        const val MAX_BUFFER_MS = 30_000
        const val ON_TIME_MS = 700L
        const val LATE_MS = 1_500L
        const val TOO_LATE_MS = 10_000L
        const val STALL_MS = 12_000L
    }
}
