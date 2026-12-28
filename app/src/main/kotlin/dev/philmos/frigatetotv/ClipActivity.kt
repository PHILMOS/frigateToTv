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
import androidx.core.content.IntentCompat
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
 *
 * Plusieurs alertes peuvent se suivre : la fin de l'une mène à la suivante, et une alerte sans
 * enregistrement montre son image quelques secondes.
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

    /** Ce qu'il y a à lire, décrit par les EXTRA ci-dessous. */
    private var clips: List<Bundle> = emptyList()
    private var index = 0
    private val current get() = clips[index]
    private val clip get() = current.getString(EXTRA_CLIP)
    private val several get() = clips.size > 1
    private var picture: Job? = null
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
        clips = IntentCompat.getParcelableArrayListExtra(intent, EXTRA_ALL, Bundle::class.java) ?: listOf(intent.extras ?: Bundle())
        if (several) findViewById<TextView>(R.id.help).setText(R.string.summary_help)
        zoom = ZoomControl(this, root, video, image)
        options = PlaybackOptions(this, zoom, { if (failed) retry() else pause(!paused); showInfo() }, ::keep, ::say, ::showInfo)
        position = savedInstanceState?.getLong(EXTRA_POSITION) ?: 0L
        index = savedInstanceState?.getInt(EXTRA_INDEX) ?: 0
        present(new = savedInstanceState == null)
    }

    /** Affiche le titre et l'image de l'enregistrement du moment, et le marque comme vu s'il est [new]. */
    private fun present(new: Boolean) {
        val shown = current
        findViewById<TextView>(R.id.name).text = shown.getString(EXTRA_TITLE)
        options.canKeep = shown.containsKey(EXTRA_FROM)
        if (new) shown.getString(EXTRA_UNSEEN)?.let(app::markSeen)
        picture?.cancel()
        image.setImageDrawable(null)
        image.visibility = View.VISIBLE
        picture = lifecycleScope.launch {
            val bitmap = shown.getStringArray(EXTRA_IMAGES).orEmpty().firstNotNullOfOrNull { app.images.image(client, it) }
            image.setImageBitmap(bitmap)
        }
    }

    /** Lit un autre enregistrement de la suite, depuis son début. L'écran se ferme après le dernier. */
    private fun open(other: Int) {
        if (other >= clips.size) return finish()
        stopPlayer()
        zoom.stop()
        index = other.coerceAtLeast(0)
        position = 0L
        paused = false
        failed = false
        note = null
        present(new = true)
        clip?.let(::play)
        showInfo()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putLong(EXTRA_POSITION, player?.currentPosition ?: position)
        outState.putInt(EXTRA_INDEX, index)
    }

    override fun onStart() {
        super.onStart()
        if (isFinishing) return
        clip?.let(::play)
        showInfo()
        ticker = lifecycleScope.launch {
            while (true) {
                updateInfo()
                // Rien à lire : l'image a été montrée assez longtemps.
                if (several && (failed || clip == null) && !paused && !options.open && !zoom.active && !shown()) open(index + 1)
                delay(TICK_MS)
            }
        }
    }

    // Le décodeur est rendu à la télévision dès que l'écran n'est plus visible.
    override fun onStop() {
        super.onStop()
        ticker?.cancel()
        position = player?.currentPosition ?: position
        stopPlayer()
    }

    private fun stopPlayer() {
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
                    if (state == Player.STATE_ENDED && !options.open) open(index + 1)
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
            KeyEvent.KEYCODE_DPAD_UP -> if (first) if (several) return next() else options.toggleSound()
            KeyEvent.KEYCODE_DPAD_DOWN -> if (first && several) open(index - 1)
            KeyEvent.KEYCODE_MEDIA_NEXT -> if (first && several) return next()
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> if (first && several) open(index - 1)
            else -> return super.onKeyDown(keyCode, event)
        }
        showInfo()
        return true
    }

    private fun next(): Boolean {
        open(index + 1)
        return true
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent) = options.onKeyUp(event) || super.onKeyUp(keyCode, event)

    private fun keep() {
        val camera = current.getString(EXTRA_CAMERA) ?: return
        val from = current.getDouble(EXTRA_FROM)
        val name = "${current.getString(EXTRA_TITLE)} · ${EventTime.stamp(from)}"
        options.keep(camera, from, current.getDouble(EXTRA_TO), name)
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
        if (!options.open && player?.playbackState == Player.STATE_ENDED) return open(index + 1)
        hideAt = System.nanoTime() / 1_000_000 + INFO_MS
        updateInfo()
    }

    /** Vrai pendant les quelques secondes qui suivent une touche ou un changement. */
    private fun shown() = System.nanoTime() / 1_000_000 < hideAt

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
        val place = if (several) "${index + 1} / ${clips.size}" else null
        status.text = listOfNotNull(place, current.getString(EXTRA_DETAILS), state).joinToString("   ·   ")
        progress.max = duration.toInt()
        progress.progress = player?.currentPosition?.toInt() ?: 0
        // Rien à regarder dessous tant que la vidéo ne tourne pas : le bandeau reste.
        val stay = paused || options.open || failed || duration == 0L
        info.visibility = if (zoom.active) View.GONE else if (stay || shown()) View.VISIBLE else View.GONE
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
        /** Les enregistrements à lire à la suite, chacun avec les EXTRA ci-dessus. */
        private const val EXTRA_ALL = "all"
        private const val EXTRA_POSITION = "position"
        private const val EXTRA_INDEX = "index"
        /** Android limite la taille de ce qui passe d'un écran à l'autre. */
        private const val MAX_CLIPS = 100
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

        /** Lit les [events] à la suite. Au-delà de [MAX_CLIPS], les derniers restent pour la fois suivante. */
        fun intent(context: Context, client: FrigateClient, events: List<Event>, cameraName: (Event) -> String): Intent =
            Intent(context, ClipActivity::class.java).putParcelableArrayListExtra(
                EXTRA_ALL, events.take(MAX_CLIPS).mapTo(ArrayList()) { intent(context, client, it, cameraName(it)).extras!! }
            )
    }
}
