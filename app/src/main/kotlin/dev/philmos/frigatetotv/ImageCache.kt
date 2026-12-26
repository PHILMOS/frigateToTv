package dev.philmos.frigatetotv

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import dev.philmos.frigatetotv.core.Camera
import dev.philmos.frigatetotv.core.FrigateClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.IOException

class Picture(val bitmap: Bitmap, val offline: Boolean)

/** Charge les images de Frigate et garde la dernière de chaque caméra, dans une limite de mémoire. */
class ImageCache {
    private val cache = object : LruCache<String, Picture>((Runtime.getRuntime().maxMemory() / 6).toInt()) {
        override fun sizeOf(key: String, value: Picture) = value.bitmap.allocationByteCount
    }
    private val slots = Semaphore(6)

    fun last(camera: Camera): Picture? = cache[camera.id]

    fun clear() = cache.evictAll()

    /** Renvoie null si l'image n'a pas pu être obtenue. */
    suspend fun load(client: FrigateClient, camera: Camera, height: Int): Picture? = slots.withPermit {
        try {
            runInterruptible(Dispatchers.IO) {
                val snapshot = client.snapshot(camera, height)
                BitmapFactory.decodeByteArray(snapshot.jpeg, 0, snapshot.jpeg.size)
                    ?.let { Picture(it, snapshot.offline) }
            }?.also { cache.put(camera.id, it) }
        } catch (_: IOException) {
            null
        }
    }
}
