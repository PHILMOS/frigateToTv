package dev.philmos.frigatetotv

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.SurfaceView
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import dev.philmos.frigatetotv.core.Camera
import dev.philmos.frigatetotv.core.FrigateClient
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Une caméra en plein écran. Les images fixes s'affichent tout de suite, puis laissent la place au
 * direct dès sa première image ; elles reviennent si le direct se coupe.
 */
class PlayerActivity : ComponentActivity() {
    private lateinit var root: FrameLayout
    private lateinit var video: SurfaceView
    private lateinit var image: ImageView
    private lateinit var info: View
    private lateinit var name: TextView
    private lateinit var status: TextView
    private lateinit var help: TextView
    private lateinit var client: FrigateClient

    private var cameras: List<Camera> = emptyList()
    private var index = 0
    private var stream = 0
    private var live: LivePlayer? = null
    private var pictures: Job? = null
    private var hideInfo: Job? = null
    private var mode = R.string.mode_connecting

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
        setResult(RESULT_OK, Intent().putExtra(EXTRA_CAMERA, cameras[index].id))
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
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
        live?.release()
        live = null
    }

    private fun open() {
        val camera = cameras[index]
        setResult(RESULT_OK, Intent().putExtra(EXTRA_CAMERA, camera.id))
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
        val ratio = width * pixelRatio / height
        val fitWidth = minOf(root.width.toFloat(), root.height * ratio)
        video.layoutParams =
            FrameLayout.LayoutParams(fitWidth.roundToInt(), (fitWidth / ratio).roundToInt(), Gravity.CENTER)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val first = event.repeatCount == 0
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_CHANNEL_DOWN -> if (first) moveCamera(-1)
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_CHANNEL_UP -> if (first) moveCamera(1)
            KeyEvent.KEYCODE_DPAD_UP -> if (first) moveStream(-1)
            KeyEvent.KEYCODE_DPAD_DOWN -> if (first) moveStream(1)
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> if (first) toggleSound()
            else -> return super.onKeyDown(keyCode, event)
        }
        return true
    }

    private fun moveCamera(step: Int) {
        if (cameras.size > 1) {
            index = (index + step).mod(cameras.size)
            stream = 0
            open()
        } else {
            showInfo()
        }
    }

    private fun moveStream(step: Int) {
        val count = cameras[index].streams.size
        if (count > 1) {
            stream = (stream + step).mod(count)
            open()
        } else {
            showInfo()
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
        status.text = listOfNotNull(
            getString(mode),
            camera.streams.getOrNull(stream)?.label?.takeIf { camera.streams.size > 1 },
            getString(if (app.sound) R.string.sound_on else R.string.sound_off),
        ).joinToString("   ·   ")
        help.setText(if (camera.streams.size > 1) R.string.player_help_streams else R.string.player_help)
    }

    private fun showInfo() {
        updateInfo()
        info.visibility = View.VISIBLE
        hideInfo?.cancel()
        hideInfo = lifecycleScope.launch {
            delay(INFO_MS)
            info.visibility = View.GONE
        }
    }

    companion object {
        const val EXTRA_CAMERA = "camera"
        private const val PICTURE_MS = 500L
        private const val INFO_MS = 5_000L
    }
}
