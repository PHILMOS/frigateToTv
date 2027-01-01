package dev.philmos.frigatetotv

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.view.KeyEvent
import android.view.SurfaceView
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.TextView
import androidx.annotation.OptIn
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import dev.philmos.frigatetotv.core.AlertJump
import dev.philmos.frigatetotv.core.Camera
import dev.philmos.frigatetotv.core.Day
import dev.philmos.frigatetotv.core.EventTime
import dev.philmos.frigatetotv.core.FrigateClient
import dev.philmos.frigatetotv.core.Recording
import dev.philmos.frigatetotv.core.Timeline
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.IOException

/**
 * Remonte le temps sur une caméra. Une frise défile avec les heures, les alertes et le mouvement, au-dessus de la
 * journée entière. Gauche et droite avancent avec un aperçu, haut et bas passent d'une alerte à l'autre. Les enregistrements sont lus par tranches d'une demi-heure autour de l'heure demandée, et l'écran
 * se ferme en revenant au présent.
 */
@OptIn(UnstableApi::class)
class ReplayActivity : AlertActivity() {
    private lateinit var root: View
    private lateinit var video: SurfaceView
    private lateinit var info: View
    private lateinit var status: TextView
    private lateinit var dayView: DayView
    private lateinit var timelineView: TimelineView
    private lateinit var preview: View
    private lateinit var previewImage: ImageView
    private lateinit var previewTime: TextView
    private lateinit var client: FrigateClient
    private lateinit var camera: Camera

    private lateinit var zoom: ZoomControl
    private lateinit var options: PlaybackOptions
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
    private var marking: Job? = null
    private var marksReadAt = 0L
    private var jumping: Job? = null
    /** Gauche ou droite a été utilisée et la vidéo n'est pas encore là : l'aperçu la remplace. */
    private var scrubbing = false
    private var previewing: Job? = null
    /** Dernière heure dont il faut l'aperçu : celles dépassées entre-temps sont oubliées. */
    private val previewWanted = Channel<Double>(Channel.CONFLATED)
    /** Réponse à la dernière touche, par exemple qu'il n'y a pas d'autre alerte. */
    private var note: Int? = null

    override fun announces(camera: String) = camera != this.camera.id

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
        dayView = findViewById(R.id.day)
        timelineView = findViewById(R.id.timeline)
        preview = findViewById(R.id.preview)
        previewImage = findViewById(R.id.preview_image)
        previewTime = findViewById(R.id.preview_time)
        zoom = ZoomControl(this, root, video)
        options = PlaybackOptions(this, zoom, { pause(!paused); showInfo() }, ::chooseWhatToKeep, ::say, ::showInfo)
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
            it.playWhenReady = !paused
            it.addListener(listener)
        }
        options.player = player
        goTo(time, forward = false, wait = 0)
        previewing = lifecycleScope.launch {
            val images = PreviewImages(client, camera.id)
            try {
                for (wanted in previewWanted) showPreview(images.at(wanted), wanted)
            } finally {
                images.release()
            }
        }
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
        jumping?.cancel()
        marking?.cancel()
        ticker?.cancel()
        previewing?.cancel()
        stopScrubbing()
        options.player = null
        player?.release()
        player = null
        timeline = null
    }

    private val listener = object : Player.Listener {
        override fun onVideoSizeChanged(size: VideoSize) {
            if (size.width > 0 && size.height > 0) zoom.videoSize(size.width, size.height, size.pixelWidthHeightRatio)
        }

        override fun onPlayerError(error: PlaybackException) {
            problem = R.string.clip_failed
            timeline = null
            showInfo()
        }

        override fun onPlaybackStateChanged(state: Int) {
            val end = timeline?.end ?: return
            // La tranche est finie : la suivante, ou le direct si l'on a rattrapé le présent.
            if (state == Player.STATE_ENDED) if (now() - end < LIVE_S) finish() else goTo(end + 0.1, forward = true, wait = 0, toLive = true)
        }
    }

    /**
     * Va à une heure donnée. [wait] laisse le temps d'appuyer plusieurs fois avant de charger. Avec [toLive], s'il n'y
     * a plus rien d'enregistré après cette heure, l'écran se ferme pour revenir au direct.
     */
    private fun goTo(wanted: Double, forward: Boolean, wait: Long = 350, toLive: Boolean = false) {
        jumping?.cancel()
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
                    time = wanted
                    target = null
                    return@launch
                }
            }
            try {
                val found = if (toLive) findNext(wanted) else find(wanted, forward)
                if (found == null) {
                    if (toLive) finish() else fail(R.string.replay_none)
                    return@launch
                }
                val (chunk, start) = found
                timeline = chunk
                player.setMediaSource(hlsSource(client, client.replayUrl(camera.id, chunk)), chunk.positionAt(start))
                player.prepare()
                // Si la lecture échoue tout de suite, on reste à l'heure demandée.
                time = start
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
        val near = read(wanted - BEFORE_S, wanted + AFTER_S)
        Timeline.snap(near, wanted, forward)?.let { return Timeline(near) to it }
        val far = read(wanted - FAR_S, wanted + FAR_S)
        val start = Timeline.snap(far, wanted, forward) ?: Timeline.snap(far, wanted, !forward) ?: return null
        return around(far, start) to start
    }

    /** Comme [find], mais seulement vers l'avant : sans mouvement, une caméra peut n'avoir rien enregistré pendant des jours. */
    private suspend fun findNext(wanted: Double): Pair<Timeline, Double>? {
        val near = read(wanted - BEFORE_S, wanted + AFTER_S)
        Timeline.snap(near, wanted, forward = true)?.let { return Timeline(near) to it }
        var from = wanted
        while (from < now()) {
            val far = read(from, from + FAR_S)
            Timeline.snap(far, wanted, forward = true)?.let { return around(far, it) to it }
            from += FAR_S
        }
        return null
    }

    private suspend fun read(from: Double, to: Double) = reading { client.recordings(camera.id, from, minOf(to, now())) }

    private fun around(recordings: List<Recording>, start: Double) =
        Timeline(recordings.filter { it.end > start - BEFORE_S && it.start < start + AFTER_S })

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        options.onKeyDown(event)?.let { return it }
        val first = event.repeatCount == 0
        note = null
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND -> move(event.repeatCount, forward = false)
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> move(event.repeatCount, forward = true)
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> if (first) pause(!paused)
            KeyEvent.KEYCODE_MEDIA_PLAY -> pause(false)
            KeyEvent.KEYCODE_MEDIA_PAUSE -> pause(true)
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_MEDIA_NEXT -> if (first) jump(forward = true)
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_MEDIA_PREVIOUS -> if (first) jump(forward = false)
            else -> return super.onKeyDown(keyCode, event)
        }
        showInfo()
        return true
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent) = options.onKeyUp(event) || super.onKeyUp(keyCode, event)

    /** Une touche maintenue va de plus en plus vite : 30 secondes, 5 minutes, puis 20 minutes à la fois. */
    private fun step(repeat: Int) = when {
        repeat < 15 -> STEP_S
        repeat < 45 -> STEP_S * 10
        else -> STEP_S * 40
    }

    private fun move(repeat: Int, forward: Boolean) {
        val step = step(repeat)
        val wanted = (target ?: time) + if (forward) step else -step
        if (forward && wanted > now() - LIVE_S / 2) {
            finish()
            return
        }
        scrubbing = true
        // Par pas de 20 minutes, une heure serait traversée en trois fois.
        timelineView.span = if (step > STEP_S * 10) WIDE_S else TimelineView.HOUR_S
        previewWanted.trySend(wanted)
        goTo(wanted, forward = forward, toLive = forward)
    }

    private fun showPreview(image: Bitmap?, shown: Double) {
        if (!scrubbing) return
        previewImage.setImageBitmap(image)
        previewTime.text = EventTime.precise(shown)
        preview.visibility = if (image == null) View.GONE else View.VISIBLE
    }

    private fun stopScrubbing() {
        if (!scrubbing) return
        scrubbing = false
        timelineView.span = TimelineView.HOUR_S
        preview.visibility = View.GONE
        previewImage.setImageBitmap(null)
    }

    /** Va à l'alerte voisine. Au-delà de la journée affichée, il faut la demander à Frigate. */
    private fun jump(forward: Boolean) {
        jumping?.cancel()
        stopScrubbing()
        val from = target ?: time
        val near = dayView.activities
        val known = if (forward) AlertJump.next(near, from) else AlertJump.previous(near, from)
        if (known != null) {
            goTo(AlertJump.startOf(known), forward = true)
            return
        }
        jumping = lifecycleScope.launch {
            try {
                val found = reading {
                    if (forward) AlertJump.next(client.activities(camera, from, now()), from)
                    else client.alerts(listOf(camera), before = AlertJump.previousLimit(from), limit = 1).firstOrNull()
                }
                if (found == null) note = if (forward) R.string.replay_no_next else R.string.replay_no_previous
                else goTo(AlertJump.startOf(found), forward = true)
            } catch (_: IOException) {
                note = R.string.events_failed
            }
            showInfo()
        }
    }

    /** Lit les alertes et le mouvement de la journée affichée, et les relit de temps en temps si elle n'est pas finie. */
    private fun keepMarks(shown: Double) {
        val day = Day.of(shown)
        val clock = System.nanoTime() / 1_000_000
        if (day == dayView.day && (now() !in day || clock - marksReadAt < MARKS_MS)) return
        if (day != dayView.day) dayView.show(day, emptyList())
        marksReadAt = clock
        marking?.cancel()
        marking = lifecycleScope.launch {
            // En remontant vite plusieurs jours, seul celui où l'on s'arrête est lu.
            delay(MARKS_WAIT_MS)
            // La frise déborde sur la veille et le lendemain.
            val from = day.start - WIDE_S / 2
            val to = day.end + WIDE_S / 2
            try {
                val activities = reading { client.activities(camera, from, to) }
                dayView.show(day, activities)
                timelineView.activities = dayView.activities
                timelineView.motion = reading { client.motion(camera.id, from, to) }
            } catch (_: IOException) {
                // La lecture marche sans la frise : nouvel essai au prochain changement de jour ou dans une minute.
            }
        }
    }

    /** Propose ce qui se passe à cette heure, ou une durée autour. */
    private fun chooseWhatToKeep() {
        val shown = target ?: time
        val current = dayView.activityAt(shown)
        val choices = listOfNotNull(
            current?.let { getString(R.string.keep_event, it.title) to client.clipRange(it) },
            *KEEP_MINUTES.map {
                resources.getQuantityString(R.plurals.keep_minutes, it, it) to (shown - it * 30 to minOf(now(), shown + it * 30))
            }.toTypedArray(),
        )
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.keep_title, EventTime.precise(shown)))
            .setItems(choices.map { it.first }.toTypedArray()) { _, i ->
                val (from, to) = choices[i].second
                val name = listOfNotNull(camera.name, current?.title?.takeIf { i == 0 }, EventTime.stamp(from))
                options.keep(camera.id, from, to, name.joinToString(" · "))
            }
            .show()
    }

    private fun say(message: Int?) {
        note = message
        showInfo()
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
        keepMarks(shown)
        dayView.time = shown
        timelineView.time = shown
        if (target == null && player.playbackState != Player.STATE_BUFFERING) stopScrubbing()
        status.text = listOfNotNull(
            (if (paused) "❚❚ " else "") + EventTime.precise(shown),
            options.speedName,
            EventTime.ago(shown),
            dayView.activityAt(shown)?.title,
            when {
                note != null -> getString(note!!)
                problem != null -> getString(problem!!)
                target != null || player.playbackState == Player.STATE_BUFFERING -> getString(R.string.clip_loading)
                else -> null
            },
        ).joinToString("   ·   ")
        val stay = paused || options.open || problem != null || target != null || player.playbackState != Player.STATE_READY
        info.visibility = if (zoom.active) View.GONE else if (stay || System.nanoTime() / 1_000_000 < hideAt) View.VISIBLE else View.GONE
    }

    private fun now() = System.currentTimeMillis() / 1000.0

    companion object {
        /** Durées proposées pour garder un enregistrement. */
        private val KEEP_MINUTES = listOf(1, 5, 30)
        private const val STATE_TIME = "time"
        private const val STEP_S = 30.0
        private const val BEFORE_S = 600
        private const val AFTER_S = 1200
        private const val FAR_S = 6 * 3600
        /** Frigate met une vingtaine de secondes à ranger un enregistrement. */
        private const val LIVE_S = 40.0
        /** Ce que montre la frise quand on avance très vite. */
        private const val WIDE_S = 4 * 3600.0
        private const val TICK_MS = 250L
        private const val MARKS_MS = 60_000L
        private const val MARKS_WAIT_MS = 300L
        private const val INFO_MS = 5_000L

        fun intent(context: Context, camera: Camera): Intent =
            Intent(context, ReplayActivity::class.java).putExtra(PlayerActivity.EXTRA_CAMERA, camera.id)
    }
}
