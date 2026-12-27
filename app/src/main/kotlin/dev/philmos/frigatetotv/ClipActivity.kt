package dev.philmos.frigatetotv

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.SurfaceView
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.annotation.OptIn
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import dev.philmos.frigatetotv.core.Event
import dev.philmos.frigatetotv.core.EventTime
import dev.philmos.frigatetotv.core.FrigateClient
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * L'enregistrement d'un événement en plein écran. Se ferme à la fin de la lecture ; s'il n'y a pas
 * d'enregistrement, l'image de l'événement reste affichée.
 */
@OptIn(UnstableApi::class)
class ClipActivity : AlertActivity() {
    private lateinit var root: View
    private lateinit var video: SurfaceView
    private lateinit var image: ImageView
    private lateinit var info: View
    private lateinit var status: TextView
    private lateinit var progress: ProgressBar
    private lateinit var zoom: ZoomControl
    private lateinit var options: PlaybackOptions

    private var clip: String? = null
    private var player: ExoPlayer? = null
    private var position = 0L
    private var paused = false
    private var failed = false
    private var hideAt = 0L
    /** Réponse à une option, par exemple que la vidéo est gardée. */
    private var note: Int? = null
    private var ticker: Job? = null
    private lateinit var client: FrigateClient

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val client = app.client()
        if (client == null) {
            finish()
            return
        }
        this.client = client
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_clip)
        root = findViewById(R.id.root)
        video = findViewById(R.id.video)
        image = findViewById(R.id.image)
        info = findViewById(R.id.info)
        status = findViewById(R.id.status)
        progress = findViewById(R.id.progress)
        findViewById<TextView>(R.id.name).text = intent.getStringExtra(EXTRA_TITLE)
        clip = intent.getStringExtra(EXTRA_CLIP)
        zoom = ZoomControl(this, root, video, image)
        options = PlaybackOptions(this, zoom, { if (failed) retry() else pause(!paused); showInfo() }, ::keep, ::say, ::showInfo)
        options.canKeep = intent.hasExtra(EXTRA_FROM)
        if (savedInstanceState == null) intent.getStringExtra(EXTRA_UNSEEN)?.let(app::markSeen)
        position = savedInstanceState?.getLong(EXTRA_POSITION) ?: 0L
        lifecycleScope.launch {
            val bitmap = intent.getStringArrayExtra(EXTRA_IMAGES).orEmpty().firstNotNullOfOrNull { app.images.image(client, it) }
            image.setImageBitmap(bitmap)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putLong(EXTRA_POSITION, player?.currentPosition ?: position)
    }

    override fun onStart() {
        super.onStart()
        if (isFinishing) return
        clip?.let(::play)
        showInfo()
        ticker = lifecycleScope.launch {
            while (true) {
                updateInfo()
                delay(TICK_MS)
            }
        }
    }

    // Le décodeur est rendu à la télévision dès que l'écran n'est plus visible.
    override fun onStop() {
        super.onStop()
        ticker?.cancel()
        position = player?.currentPosition ?: position
        options.player = null
        player?.release()
        player = null
    }

    private fun play(url: String) {
        failed = false
        player = ExoPlayer.Builder(this).build().also {
            it.setVideoSurfaceView(video)
            it.playWhenReady = !paused
            it.addListener(object : Player.Listener {
                override fun onRenderedFirstFrame() {
                    image.visibility = View.GONE
                }

                override fun onVideoSizeChanged(size: VideoSize) {
                    if (size.width > 0 && size.height > 0) {
                        zoom.videoSize(size.width, size.height, size.pixelWidthHeightRatio)
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    failed = true
                    image.visibility = View.VISIBLE
                    showInfo()
                }

                override fun onPlaybackStateChanged(state: Int) {
                    if (state == Player.STATE_ENDED && !options.open) finish()
                }
            })
            it.setMediaSource(clipSource(client, url), position)
            it.prepare()
        }
        options.player = player
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        options.onKeyDown(event)?.let { return it }
        val first = event.repeatCount == 0
        note = null
        when (keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE ->
                if (first) if (failed) retry() else pause(!paused)
            KeyEvent.KEYCODE_MEDIA_PLAY -> pause(false)
            KeyEvent.KEYCODE_MEDIA_PAUSE -> pause(true)
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND -> move(-STEP_MS)
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> move(STEP_MS)
            KeyEvent.KEYCODE_DPAD_UP -> if (first) options.toggleSound()
            KeyEvent.KEYCODE_DPAD_DOWN -> Unit
            else -> return super.onKeyDown(keyCode, event)
        }
        showInfo()
        return true
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent) = options.onKeyUp(event) || super.onKeyUp(keyCode, event)

    private fun keep() {
        val camera = intent.getStringExtra(EXTRA_CAMERA) ?: return
        val from = intent.getDoubleExtra(EXTRA_FROM, 0.0)
        val name = "${intent.getStringExtra(EXTRA_TITLE)} · ${EventTime.stamp(from)}"
        options.keep(camera, from, intent.getDoubleExtra(EXTRA_TO, 0.0), name)
    }

    private fun say(message: Int?) {
        note = message
        showInfo()
    }

    private fun retry() {
        failed = false
        player?.prepare()
    }

    private fun pause(value: Boolean) {
        paused = value
        player?.playWhenReady = !value
    }

    private fun move(step: Long) {
        val player = player ?: return
        if (failed || player.duration <= 0) return
        player.seekTo((player.currentPosition + step).coerceIn(0, player.duration))
    }

    private fun showInfo() {
        // La vidéo a fini pendant que les options étaient ouvertes.
        if (!options.open && player?.playbackState == Player.STATE_ENDED) finish()
        hideAt = System.nanoTime() / 1_000_000 + INFO_MS
        updateInfo()
    }

    private fun updateInfo() {
        val player = player
        val duration = player?.duration?.takeIf { it > 0 } ?: 0L
        val state = when {
            note != null -> getString(note!!)
            clip == null -> getString(R.string.clip_none)
            failed -> getString(R.string.clip_failed)
            duration == 0L -> getString(R.string.clip_loading)
            else -> listOfNotNull(
                (if (paused) "❚❚ " else "") + "${clock(player!!.currentPosition)} / ${clock(duration)}",
                options.speedName,
                getString(if (app.sound) R.string.sound_on else R.string.sound_off),
            ).joinToString("   ·   ")
        }
        status.text = listOf(intent.getStringExtra(EXTRA_DETAILS), state).joinToString("   ·   ")
        progress.max = duration.toInt()
        progress.progress = player?.currentPosition?.toInt() ?: 0
        // Rien à regarder dessous tant que la vidéo ne tourne pas : le bandeau reste.
        val stay = paused || options.open || failed || duration == 0L
        info.visibility = if (zoom.active) View.GONE else if (stay || System.nanoTime() / 1_000_000 < hideAt) View.VISIBLE else View.GONE
    }

    private fun clock(ms: Long) = String.format(Locale.ROOT, "%d:%02d", ms / 60_000, ms / 1000 % 60)

    companion object {
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_DETAILS = "details"
        private const val EXTRA_CLIP = "clip"
        private const val EXTRA_IMAGES = "images"
        /** La partie à garder, absente s'il n'y a pas d'enregistrement ou s'il est déjà gardé. */
        private const val EXTRA_CAMERA = "camera"
        private const val EXTRA_FROM = "from"
        private const val EXTRA_TO = "to"
        /** L'alerte à marquer comme vue. */
        private const val EXTRA_UNSEEN = "unseen"
        private const val EXTRA_POSITION = "position"
        private const val STEP_MS = 5_000L
        private const val TICK_MS = 250L
        private const val INFO_MS = 4_000L

        fun intent(context: Context, client: FrigateClient, event: Event, cameraName: String): Intent {
            val intent = Intent(context, ClipActivity::class.java)
                // Le nom d'un enregistrement gardé contient déjà la caméra.
                .putExtra(EXTRA_TITLE, if (event.video != null) event.title else "$cameraName · ${event.title}")
                .putExtra(EXTRA_DETAILS, EventTime.day(event.start))
                .putExtra(EXTRA_CLIP, if (event.hasClip) client.clipUrl(event) else null)
                .putExtra(EXTRA_UNSEEN, event.id.takeIf { event.unseen })
                .putExtra(EXTRA_IMAGES, listOfNotNull(event.picture, event.thumbnail).toTypedArray())
            if (event.hasClip && event.video == null) {
                val (from, to) = client.clipRange(event)
                intent.putExtra(EXTRA_CAMERA, event.camera).putExtra(EXTRA_FROM, from).putExtra(EXTRA_TO, to)
            }
            return intent
        }
    }
}
