package dev.philmos.frigatetotv

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import dev.philmos.frigatetotv.core.Camera
import dev.philmos.frigatetotv.core.Event
import dev.philmos.frigatetotv.core.FrigateClient
import dev.philmos.frigatetotv.core.mergeEvents
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.IOException

/**
 * Une caméra en plein écran. Les images fixes s'affichent tout de suite, puis laissent la place au
 * direct dès sa première image ; elles reviennent si le direct se coupe. Les événements récents de la
 * caméra s'affichent en bas : la touche bas y entre, OK mène aux options, et retour en sort. Pendant la
 * ronde, les caméras défilent seules. Une alerte peut aussi ouvrir sa caméra pour un moment.
 */
class PlayerActivity : AlertActivity() {
    private lateinit var root: FrameLayout
    private lateinit var video: SurfaceView
    private lateinit var image: ImageView
    private lateinit var info: ViewGroup
    private lateinit var name: TextView
    private lateinit var status: TextView
    private lateinit var help: TextView
    private lateinit var client: FrigateClient

    private var cameras: List<Camera> = emptyList()
    private var index = 0
    private var stream = 0
    private var live: LivePlayer? = null
    private var controls: CameraControls? = null
    private var pictures: Job? = null
    private var hideInfo: Job? = null
    private var mode = R.string.mode_connecting
    /** Réponse à [markMoment], à la place de l'état de la caméra. */
    private var note: String? = null
    private var hideNote: Job? = null
    private var marking = false

    private lateinit var zoom: ZoomControl
    private var touring = false
    private var tour: Job? = null

    /** Ce qu'annonce l'alerte qui a ouvert cette caméra d'elle-même, tant que personne n'a pris la télécommande. */
    private var visiting: String? = null
    private var visit: Job? = null
    /** La caméra et le flux à retrouver ensuite, ou null pour revenir à l'écran précédent. */
    private var visitedFrom: Pair<String, Int>? = null

    private lateinit var actions: View
    private lateinit var tourAction: TextView
    private lateinit var soundAction: TextView
    private lateinit var qualityAction: TextView
    private lateinit var eventList: RecyclerView
    private lateinit var eventMessage: TextView
    private lateinit var eventAdapter: EventAdapter
    private var events: List<Event> = emptyList()
    private var eventsCamera: String? = null
    private var eventsComplete = false
    private var recentEvents: Job? = null
    private var olderEvents: Job? = null

    /** Actif quand la télécommande parcourt le panneau du bas, et non les caméras. */
    private val browsing = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = leavePanel()
    }

    /** Actif quand une alerte a pris la place d'une autre caméra : retour la retrouve tout de suite. */
    private val visitedCamera = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = endVisit()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val client = app.client()
        cameras = app.cameras
        val wanted = savedInstanceState?.getString(EXTRA_CAMERA) ?: intent.getStringExtra(EXTRA_CAMERA)
        index = cameras.indexOfFirst { it.id == wanted }
        if (client == null || index < 0) {
            finish()
            return
        }
        this.client = client
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_player)
        root = findViewById(R.id.root)
        video = findViewById(R.id.video)
        image = findViewById(R.id.image)
        info = findViewById(R.id.info)
        name = findViewById(R.id.name)
        status = findViewById(R.id.status)
        help = findViewById(R.id.help)
        actions = findViewById(R.id.actions)
        tourAction = findViewById(R.id.action_tour)
        soundAction = findViewById(R.id.action_sound)
        qualityAction = findViewById(R.id.action_quality)
        findViewById<View>(R.id.action_replay).setOnClickListener {
            // Beaucoup de télévisions n'ont qu'un décodeur : le direct le libère avant la lecture.
            live?.stop()
            startActivity(ReplayActivity.intent(this, cameras[index]))
        }
        findViewById<View>(R.id.action_mark).setOnClickListener { markMoment() }
        findViewById<View>(R.id.action_zoom).setOnClickListener { startZoom() }
        tourAction.setOnClickListener { toggleTour() }
        soundAction.setOnClickListener { toggleSound() }
        qualityAction.setOnClickListener { nextStream() }
        findViewById<View>(R.id.action_controls).setOnClickListener { openControls() }
        eventList = findViewById(R.id.events)
        eventMessage = findViewById(R.id.events_message)
        eventAdapter = EventAdapter(this, { it.title }, ::onEventFocused, ::openEvent)
        eventList.layoutManager = LinearLayoutManager(this, RecyclerView.HORIZONTAL, false)
        eventList.itemAnimator = null
        eventList.adapter = eventAdapter
        onBackPressedDispatcher.addCallback(this, browsing)
        onBackPressedDispatcher.addCallback(this, visitedCamera)
        zoom = ZoomControl(this, root, video, image)
        touring = cameras.size > 1 && (savedInstanceState ?: intent.extras)?.getBoolean(EXTRA_TOUR) == true
        setResult(RESULT_OK, Intent().putExtra(EXTRA_CAMERA, cameras[index].id))
        if (savedInstanceState == null) intent.getStringExtra(EXTRA_ALERT)?.let(::startVisit)
    }

    /** La ronde se regarde sans être interrompue. */
    override fun announces(camera: String) = !touring && (visiting != null || camera != cameras.getOrNull(index)?.id)

    override val givesWay get() = !browsing.isEnabled && !zoom.active

    override fun visit(camera: Camera, alert: Event) {
        val current = cameras[index]
        if (visiting == null) {
            visitedFrom = current.id to stream
            visitedCamera.isEnabled = true
        }
        startVisit(alert.title)
        // Une nouvelle alerte de la même caméra la garde seulement plus longtemps.
        if (camera.id == current.id) showInfo() else show(camera.id)
    }

    private fun startVisit(alert: String) {
        visiting = alert
        visit?.cancel()
        visit = lifecycleScope.launch {
            delay(app.alertOpenSeconds * 1_000L)
            endVisit()
        }
    }

    private fun endVisit() {
        val from = visitedFrom
        stay()
        if (from == null) finish() else show(from.first, from.second)
    }

    /** La caméra ouverte par une alerte devient une caméra ouverte comme une autre. */
    private fun stay() {
        visit?.cancel()
        visiting = null
        visitedFrom = null
        visitedCamera.isEnabled = false
    }

    private fun show(camera: String, stream: Int = 0) {
        cameras = app.cameras
        index = cameras.indexOfFirst { it.id == camera }
        if (index < 0) {
            finish()
            return
        }
        this.stream = stream
        if (live != null) open()
    }

    /** Une alerte demande une autre caméra alors que le plein écran existe déjà. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val wanted = intent.getStringExtra(EXTRA_CAMERA) ?: return
        if (app.cameras.none { it.id == wanted }) return
        touring = false
        stay()
        controls?.dialog?.dismiss()
        leavePanel()
        show(wanted)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(EXTRA_TOUR, touring)
        cameras.getOrNull(index)?.let { outState.putString(EXTRA_CAMERA, it.id) }
    }

    // Le décodeur est rendu à la télévision dès que l'écran n'est plus visible.
    override fun onStart() {
        super.onStart()
        if (isFinishing) return
        live = LivePlayer(this, lifecycleScope, video, ::onLiveState, ::fitVideo).also { it.sound = app.sound }
        open()
    }

    override fun onStop() {
        super.onStop()
        pictures?.cancel()
        recentEvents?.cancel()
        olderEvents?.cancel()
        tour?.cancel()
        controls?.dialog?.dismiss()
        live?.release()
        live = null
    }

    private fun open() {
        val camera = cameras[index]
        setResult(RESULT_OK, Intent().putExtra(EXTRA_CAMERA, camera.id))
        zoom.stop()
        say(null)
        stream = stream.coerceIn(0, (camera.streams.size - 1).coerceAtLeast(0))
        image.setImageBitmap(app.images.last(camera)?.bitmap)
        showPictures()
        live?.stop()
        val source = camera.streams.getOrNull(stream)
        if (source == null) {
            mode = R.string.mode_no_stream
        } else {
            mode = R.string.mode_connecting
            live?.play(client, source.source)
        }
        keepEventsFresh()
        keepTouring()
        showInfo()
    }

    private fun onLiveState(state: LivePlayer.State) {
        mode = when (state) {
            LivePlayer.State.CONNECTING -> R.string.mode_connecting
            LivePlayer.State.PLAYING -> R.string.mode_live
            LivePlayer.State.FAILED -> R.string.mode_images
        }
        if (state == LivePlayer.State.PLAYING) {
            pictures?.cancel()
            pictures = null
            image.visibility = View.GONE
        } else {
            showPictures()
        }
        updateInfo()
    }

    private fun showPictures() {
        image.visibility = View.VISIBLE
        pictures?.cancel()
        val camera = cameras[index]
        pictures = lifecycleScope.launch {
            while (true) {
                app.images.load(client, camera, resources.displayMetrics.heightPixels)
                    ?.let { image.setImageBitmap(it.bitmap) }
                delay(PICTURE_MS)
            }
        }
    }

    private fun fitVideo(width: Int, height: Int, pixelRatio: Float) {
        zoom.videoSize(width, height, pixelRatio)
    }

    private fun keepEventsFresh() {
        val camera = cameras[index]
        olderEvents?.cancel()
        if (eventsCamera != camera.id) {
            eventsCamera = camera.id
            showEvents(emptyList())
            eventMessage.setText(R.string.events_loading)
        }
        recentEvents?.cancel()
        recentEvents = lifecycleScope.launch {
            while (true) {
                try {
                    val recent = reading { client.events(camera) }
                    val merged = mergeEvents(events, recent)
                    if (merged === recent) eventsComplete = recent.size < FrigateClient.EVENTS_PAGE
                    showEvents(merged)
                    eventMessage.setText(R.string.events_none)
                } catch (_: IOException) {
                    eventMessage.setText(R.string.events_failed)
                }
                delay(EVENTS_MS)
            }
        }
    }

    private fun showEvents(list: List<Event>) {
        if (list.isEmpty() && eventList.hasFocus()) leavePanel()
        events = list
        eventAdapter.show(list)
        eventList.visibility = if (list.isEmpty()) View.GONE else View.VISIBLE
        eventMessage.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
    }

    /** Charge la suite quand on approche de la fin de la bande. */
    private fun onEventFocused(position: Int) {
        if (eventsComplete || olderEvents?.isActive == true || position < events.size - EVENTS_AHEAD) return
        val camera = cameras[index]
        olderEvents = lifecycleScope.launch {
            try {
                val before = events.last().start
                val older = reading { client.events(camera, before) }
                eventsComplete = older.size < FrigateClient.EVENTS_PAGE
                showEvents((events + older).distinctBy { it.id })
            } catch (_: IOException) {
                // Nouvel essai au prochain déplacement dans la bande.
            }
        }
    }

    private fun enterEvents() {
        if (events.isNotEmpty()) {
            enterPanel()
            eventList.scrollToPosition(0)
            eventList.post {
                eventList.findViewHolderForAdapterPosition(0)?.itemView?.requestFocus()
                updateInfo()
            }
        }
        showInfo()
    }

    private fun enterActions() {
        enterPanel()
        showInfo()
        actions.requestFocus()
        updateInfo()
    }

    private fun enterPanel() {
        browsing.isEnabled = true
        actions.visibility = View.VISIBLE
        info.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
    }

    private fun leavePanel() {
        if (!browsing.isEnabled) return
        browsing.isEnabled = false
        info.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        info.clearFocus()
        actions.visibility = View.GONE
        eventList.scrollToPosition(0)
        showInfo()
    }

    private fun openEvent(event: Event) {
        live?.stop()
        startActivity(ClipActivity.intent(this, client, event, cameras[index].name))
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        // Retour et le volume sont des touches du système : le volume ne retient pas la caméra.
        if (visiting != null && !event.isSystem) stay()
        if (zoom.onKey(event)) return true
        val first = event.repeatCount == 0
        when (keyCode) {
            KeyEvent.KEYCODE_CHANNEL_DOWN -> if (first) moveCamera(-1)
            KeyEvent.KEYCODE_CHANNEL_UP -> if (first) moveCamera(1)
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
                if (browsing.isEnabled) {
                    if (keyCode == KeyEvent.KEYCODE_DPAD_UP && actions.hasFocus()) {
                        if (first) leavePanel()
                        return true
                    }
                    // Android déplace le focus après cet appel : l'aide affichée le suit.
                    info.post(::updateInfo)
                    return false
                }
                if (first) when (keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> moveCamera(-1)
                    KeyEvent.KEYCODE_DPAD_RIGHT -> moveCamera(1)
                    KeyEvent.KEYCODE_DPAD_UP -> enterActions()
                    else -> enterEvents()
                }
            }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> if (first && !browsing.isEnabled) enterActions()
            else -> return super.onKeyDown(keyCode, event)
        }
        return true
    }

    private fun moveCamera(step: Int) {
        leavePanel()
        if (cameras.size > 1) {
            index = (index + step).mod(cameras.size)
            stream = 0
            open()
        } else {
            showInfo()
        }
    }

    private fun nextStream() {
        val count = cameras[index].streams.size
        if (count > 1) {
            stream = (stream + 1) % count
            open()
        } else {
            showInfo()
        }
    }

    /** Demande à Frigate de garder ce qui se passe maintenant. */
    private fun markMoment() {
        if (marking) return
        marking = true
        val camera = cameras[index]
        say(getString(R.string.keep_asking))
        // La demande va à son terme même si l'on quitte la caméra.
        app.scope.launch {
            val answer = try {
                // Frigate accepte aussi sans enregistrement, mais ne garde alors qu'une image.
                if (reading { client.cameras() }.find { it.id == camera.id }?.recording == false) R.string.mark_no_recording
                else {
                    reading { client.mark(camera) }
                    R.string.mark_done
                }
            } catch (_: IOException) {
                R.string.mark_failed
            }
            marking = false
            val text = app.localized().getString(answer, FrigateClient.MARK_S)
            if (live != null && cameras.getOrNull(index)?.id == camera.id) say(text)
            else Toast.makeText(app, "${camera.name} : $text", Toast.LENGTH_LONG).show()
        }
    }

    private fun say(text: String?) {
        hideNote?.cancel()
        note = text
        if (text == null) return
        showInfo()
        hideNote = lifecycleScope.launch {
            delay(NOTE_MS)
            note = null
            updateInfo()
        }
    }

    private fun openControls() {
        controls = CameraControls(this, client, cameras[index].id) {
            // L'ordre et le nombre des caméras ne bougent pas sous la télécommande : seul leur état est repris.
            cameras = cameras.map { old -> app.allCameras.find { it.id == old.id } ?: old }
            updateInfo()
        }.also { it.show() }
    }

    private fun startZoom() {
        leavePanel()
        hideInfo?.cancel()
        info.visibility = View.GONE
        zoom.start()
    }

    private fun toggleTour() {
        touring = !touring
        keepTouring()
        leavePanel()
    }

    /** Passe à la caméra suivante au bout de la durée choisie, sauf si l'on est occupé sur celle-ci. */
    private fun keepTouring() {
        tour?.cancel()
        if (!touring) return
        tour = lifecycleScope.launch {
            var left = app.tourSeconds
            while (left > 0) {
                delay(1_000)
                left = if (browsing.isEnabled || zoom.active) app.tourSeconds else left - 1
            }
            moveCamera(1)
        }
    }

    private fun toggleSound() {
        app.sound = !app.sound
        live?.sound = app.sound
        showInfo()
    }

    private fun updateInfo() {
        val camera = cameras[index]
        name.text = camera.name
        status.text = note ?: listOfNotNull(
            getString(mode),
            switchedOff(camera),
            camera.streams.getOrNull(stream)?.label?.takeIf { camera.streams.size > 1 },
            getString(if (app.sound) R.string.sound_on else R.string.sound_off),
            if (touring) getString(R.string.tour_status, app.tourSeconds) else null,
            visiting?.let { getString(R.string.alert_status, it) },
        ).joinToString("   ·   ")
        tourAction.visibility = if (cameras.size > 1) View.VISIBLE else View.GONE
        tourAction.setText(if (touring) R.string.action_tour_stop else R.string.action_tour)
        soundAction.setText(if (app.sound) R.string.sound_on else R.string.sound_off)
        qualityAction.visibility = if (camera.streams.size > 1) View.VISIBLE else View.GONE
        qualityAction.text = camera.streams.getOrNull(stream)?.let { getString(R.string.action_quality, it.label) }
        help.setText(
            when {
                eventList.hasFocus() -> R.string.player_help_events
                browsing.isEnabled -> R.string.player_help_actions
                else -> R.string.player_help
            }
        )
    }

    private fun showInfo() {
        updateInfo()
        if (zoom.active) return
        info.visibility = View.VISIBLE
        hideInfo?.cancel()
        hideInfo = lifecycleScope.launch {
            delay(if (touring) TOUR_INFO_MS else INFO_MS)
            if (!browsing.isEnabled) info.visibility = View.GONE
        }
    }

    companion object {
        const val EXTRA_CAMERA = "camera"
        /** Vrai pour commencer la ronde tout de suite. */
        const val EXTRA_TOUR = "tour"

        /** Titre de l'alerte qui ouvre la caméra pour un moment. */
        private const val EXTRA_ALERT = "alert"

        fun visit(context: Context, camera: Camera, alert: Event): Intent = Intent(context, PlayerActivity::class.java)
            .putExtra(EXTRA_CAMERA, camera.id)
            .putExtra(EXTRA_ALERT, alert.title)

        /** Pour ouvrir une caméra depuis n'importe quel écran. */
        fun intent(context: Context, camera: String): Intent = Intent(context, PlayerActivity::class.java)
            .putExtra(EXTRA_CAMERA, camera)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

        private const val NOTE_MS = 15_000L
        private const val PICTURE_MS = 500L
        private const val INFO_MS = 8_000L
        private const val TOUR_INFO_MS = 3_000L
        private const val EVENTS_MS = 30_000L
        private const val EVENTS_AHEAD = 10
    }
}
