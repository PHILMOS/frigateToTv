package dev.philmos.frigatetotv

import android.content.Context
import android.view.SurfaceView
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import dev.philmos.frigatetotv.core.Camera
import dev.philmos.frigatetotv.core.FrigateClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Une caméra en direct dans une petite surface, sans le son et avec son flux le plus léger. Si la
 * télévision n'a plus de décodeur libre, elle montre des images à la place.
 */
class LivePane(private val context: Context, private val scope: CoroutineScope, val view: View) {
    private val video: SurfaceView = view.findViewById(R.id.video)
    private val image: ImageView = view.findViewById(R.id.image)
    private val name: TextView = view.findViewById(R.id.name)
    private var live: LivePlayer? = null
    private var pictures: Job? = null

    var camera: Camera? = null
        private set

    fun play(client: FrigateClient, camera: Camera) {
        stop()
        this.camera = camera
        name.text = camera.name
        view.contentDescription = camera.name
        image.setImageBitmap(context.app.images.last(camera)?.bitmap)
        showPictures(client, camera)
        val stream = camera.lightStream ?: return
        live = LivePlayer(
            context, scope, video,
            onState = { if (it == LivePlayer.State.PLAYING) hidePictures() else showPictures(client, camera) },
            onSize = { width, height, ratio -> video.fitIn(view, width, height, ratio) },
        ).also {
            it.sound = false
            it.play(client, stream.source)
        }
    }

    fun stop() {
        live?.release()
        live = null
        pictures?.cancel()
        pictures = null
        camera = null
    }

    private fun showPictures(client: FrigateClient, camera: Camera) {
        image.visibility = View.VISIBLE
        if (pictures?.isActive == true) return
        pictures = scope.launch {
            while (true) {
                context.app.images.load(client, camera, view.height.takeIf { it > 0 } ?: 360)
                    ?.let { image.setImageBitmap(it.bitmap) }
                delay(1_000)
            }
        }
    }

    private fun hidePictures() {
        pictures?.cancel()
        image.visibility = View.GONE
    }
}
