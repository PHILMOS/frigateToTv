package dev.philmos.frigatetotv

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.SurfaceView
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import androidx.annotation.OptIn
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import dev.philmos.frigatetotv.core.Camera
import dev.philmos.frigatetotv.core.EventTime
import dev.philmos.frigatetotv.core.FrigateClient
import dev.philmos.frigatetotv.core.Timeline
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import java.io.IOException

/**
 * Remonte le temps sur une caméra. Les enregistrements sont lus par tranches d'une demi-heure autour de
 * l'heure demandée, et l'écran se ferme en revenant au présent.
 */
@OptIn(UnstableApi::class)
class ReplayActivity : AlertActivity() {
    private lateinit var root: View
    private lateinit var video: SurfaceView
    private lateinit var info: View
    private lateinit var status: TextView
    private lateinit var client: FrigateClient
    private lateinit var camera: Camera

    private var player: ExoPlayer? = null
    private var timeline: Timeline? = null
    /** Heure demandée mais pas encore à l'écran. */
    private var target: Double? = null
    private var time = 0.0
    private var paused = false
    private var problem: Int? = null
    private var loading: Job? = null
    private var ticker: Job? = null
    private var hideAt = 0L

    override val watchedCamera get() = camera.id

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val client = app.client()
        val camera = app.cameras.find { it.id == intent.getStringExtra(PlayerActivity.EXTRA_CAMERA) }
        if (client == null || camera == null) {
            finish()
            return
        }
        this.client = client
        this.camera = camera
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_replay)
        root = findViewById(R.id.root)
        video = findViewById(R.id.video)
        info = findViewById(R.id.info)
        status = findViewById(R.id.status)
        findViewById<TextView>(R.id.name).text = getString(R.string.replay_title, camera.name)
        time = savedInstanceState?.getDouble(STATE_TIME) ?: (now() - STEP_S)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putDouble(STATE_TIME, time)
    }

    override fun onStart() {
        super.onStart()
        if (isFinishing) return
        player = ExoPlayer.Builder(this).build().also {
            it.setVideoSurfaceView(video)
            it.volume = if (app.sound) 1f else 0f
            it.playWhenReady = !paused
            it.addListener(listener)
        }
        goTo(time, forward = false, wait = 0)
        ticker = lifecycleScope.launch {
            while (true) {
                updateInfo()
                delay(TICK_MS)
            }
        }
    }

    override fun onStop() {
        super.onStop()
        loading?.cancel()
        ticker?.cancel()
        player?.release()
        player = null
        timeline = null
    }

    private val listener = object : Player.Listener {
        override fun onVideoSizeChanged(size: VideoSize) {
            if (size.width > 0 && size.height > 0) video.fitIn(root, size.width, size.height, size.pixelWidthHeightRatio)
        }

        override fun onPlayerError(error: PlaybackException) {
            problem = R.string.clip_failed
            timeline = null
            showInfo()
        }

        override fun onPlaybackStateChanged(state: Int) {
            val end = timeline?.end ?: return
            // La tranche est finie : la suivante, ou le direct si l'on a rattrapé le présent.
            if (state == Player.STATE_ENDED) if (now() - end < LIVE_S) finish() else goTo(end + 0.1, forward = true, wait = 0)
        }
    }

    /** Va à une heure donnée. [wait] laisse le temps d'appuyer plusieurs fois avant de charger. */
    private fun goTo(wanted: Double, forward: Boolean, wait: Long = 350) {
        target = wanted
        showInfo()
        loading?.cancel()
        loading = lifecycleScope.launch {
            delay(wait)
            problem = null
            val player = player ?: return@launch
            timeline?.let {
                if (wanted >= it.start && wanted < it.end - 2) {
                    player.seekTo(it.positionAt(wanted))
                    target = null
                    return@launch
                }
            }
            try {
                val found = find(wanted, forward)
                if (found == null) {
                    fail(R.string.replay_none)
                    return@launch
                }
                val (chunk, start) = found
                timeline = chunk
                player.setMediaSource(hlsSource(client.replayUrl(camera.id, chunk)), chunk.positionAt(start))
                player.prepare()
                target = null
            } catch (_: IOException) {
                fail(R.string.clip_failed)
            }
        }
    }

    private fun fail(message: Int) {
        player?.stop()
        timeline = null
        time = target ?: time
        target = null
        problem = message
        showInfo()
    }

    /** La tranche à lire et l'heure de départ, en franchissant s'il le faut une interruption. */
    private suspend fun find(wanted: Double, forward: Boolean): Pair<Timeline, Double>? {
        suspend fun read(from: Double, to: Double) =
            runInterruptible(Dispatchers.IO) { client.recordings(camera.id, from, minOf(to, now())) }

        val near = read(wanted - BEFORE_S, wanted + AFTER_S)
        Timeline.snap(near, wanted, forward)?.let { return Timeline(near) to it }
        val far = read(wanted - FAR_S, wanted + FAR_S)
        val start = Timeline.snap(far, wanted, forward) ?: Timeline.snap(far, wanted, !forward) ?: return null
        val around = far.filter { it.end > start - BEFORE_S && it.start < start + AFTER_S }
        return Timeline(around) to start
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val first = event.repeatCount == 0
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND -> move(-step(event.repeatCount))
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> move(step(event.repeatCount))
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> if (first) pause(!paused)
            KeyEvent.KEYCODE_MEDIA_PLAY -> pause(false)
            KeyEvent.KEYCODE_MEDIA_PAUSE -> pause(true)
            KeyEvent.KEYCODE_DPAD_UP -> if (first) {
                app.sound = !app.sound
                player?.volume = if (app.sound) 1f else 0f
            }
            KeyEvent.KEYCODE_DPAD_DOWN -> Unit
            else -> return super.onKeyDown(keyCode, event)
        }
        showInfo()
        return true
    }

    /** Une touche maintenue va de plus en plus vite : 30 secondes, 5 minutes, puis 20 minutes à la fois. */
    private fun step(repeat: Int) = when {
        repeat < 15 -> STEP_S
        repeat < 45 -> STEP_S * 10
        else -> STEP_S * 40
    }

    private fun move(seconds: Double) {
        val wanted = (target ?: time) + seconds
        if (seconds > 0 && wanted > now() - LIVE_S / 2) finish() else goTo(wanted, forward = seconds > 0)
    }

    private fun pause(value: Boolean) {
        paused = value
        player?.playWhenReady = !value
    }

    private fun showInfo() {
        hideAt = System.nanoTime() / 1_000_000 + INFO_MS
        updateInfo()
    }

    private fun updateInfo() {
        val player = player ?: return
        if (target == null) timeline?.let { time = it.timeAt(player.currentPosition) }
        val shown = target ?: time
        status.text = listOfNotNull(
            (if (paused) "❚❚ " else "") + EventTime.precise(shown),
            EventTime.ago(shown),
            when {
                problem != null -> getString(problem!!)
                target != null || player.playbackState == Player.STATE_BUFFERING -> getString(R.string.clip_loading)
                else -> null
            },
            getString(if (app.sound) R.string.sound_on else R.string.sound_off),
        ).joinToString("   ·   ")
        val stay = paused || problem != null || target != null || player.playbackState != Player.STATE_READY
        info.visibility = if (stay || System.nanoTime() / 1_000_000 < hideAt) View.VISIBLE else View.GONE
    }

    private fun now() = System.currentTimeMillis() / 1000.0

    companion object {
        private const val STATE_TIME = "time"
        private const val STEP_S = 30.0
        private const val BEFORE_S = 600
        private const val AFTER_S = 1200
        private const val FAR_S = 6 * 3600
        /** Frigate met une vingtaine de secondes à ranger un enregistrement. */
        private const val LIVE_S = 40.0
        private const val TICK_MS = 250L
        private const val INFO_MS = 5_000L

        fun intent(context: Context, camera: Camera): Intent =
            Intent(context, ReplayActivity::class.java).putExtra(PlayerActivity.EXTRA_CAMERA, camera.id)
    }
}
