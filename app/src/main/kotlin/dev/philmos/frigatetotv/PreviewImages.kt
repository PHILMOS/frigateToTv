package dev.philmos.frigatetotv

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaDataSource
import android.media.MediaMetadataRetriever
import android.util.LruCache
import dev.philmos.frigatetotv.core.FrigateClient
import dev.philmos.frigatetotv.core.Preview
import kotlinx.coroutines.CancellationException
import java.io.IOException

/**
 * Les images d'une caméra à n'importe quelle heure, pour s'y repérer avant que la vidéo soit prête. Frigate garde
 * une petite vidéo par heure, et des images seules pour l'heure en cours. À utiliser un appel après l'autre.
 */
class PreviewImages(private val client: FrigateClient, private val camera: String) {
    /** Une heure d'aperçu ouverte, ou illisible si [reader] est null. */
    private class Hour(val reader: MediaMetadataRetriever?)

    private val hours = object : LruCache<String, Hour>(2) {
        override fun entryRemoved(evicted: Boolean, key: String, old: Hour, new: Hour?) {
            old.reader?.release()
        }
    }
    private var clips: List<Preview> = emptyList()
    private var clipsAround = Double.NaN
    private var clipsReadAt = 0L
    private var frames: List<Preview> = emptyList()
    private var framesReadAt: Long? = null

    /** Null si Frigate n'a pas d'aperçu de cette heure, ou ne répond pas. */
    suspend fun at(time: Double): Bitmap? = try {
        val clip = clipAt(time)
        if (clip != null) hour(clip).reader?.let { reader ->
            // Les images sont rares et irrégulières : il faut la plus proche, et pas seulement une image clé.
            reading { reader.getFrameAtTime(((time - clip.start) * 1_000_000).toLong(), MediaMetadataRetriever.OPTION_CLOSEST) }
        }
        else if (System.currentTimeMillis() / 1000.0 - time < FRAMES_S) frameAt(time)?.let { frame ->
            reading {
                val bytes = client.image(frame.path)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }
        }
        else null
    } catch (_: IOException) {
        null
    } catch (e: CancellationException) {
        throw e
    } catch (_: RuntimeException) {
        // Certains décodeurs refusent une image au lieu de n'en donner aucune.
        null
    }

    fun release() = hours.evictAll()

    private suspend fun clipAt(time: Double): Preview? {
        // La vidéo d'une heure n'apparaît qu'à sa fin : une heure absente est redemandée de temps en temps.
        fun known() = clips.find { time >= it.start && time <= it.end }
        val near = Math.abs(time - clipsAround) < AROUND_S
        known()?.let { return it }
        if (near && clock() - clipsReadAt < AGAIN_MS) return null
        clips = reading { client.previews(camera, time - AROUND_S, time + AROUND_S) }
        clipsAround = time
        clipsReadAt = clock()
        return known()
    }

    private suspend fun frameAt(time: Double): Preview? {
        if (framesReadAt.let { it == null || clock() - it > AGAIN_MS }) {
            val now = System.currentTimeMillis() / 1000.0
            frames = reading { client.previewFrames(camera, now - FRAMES_S, now) }
            framesReadAt = clock()
        }
        return Preview.frameAt(frames, time)
    }

    private suspend fun hour(clip: Preview): Hour = hours[clip.path] ?: run {
        // Quelques Mo au plus. Passer par la connexion à Frigate garde son mot de passe et son certificat.
        val bytes = reading { client.image(clip.path) }
        reading { Hour(open(bytes)) }.also { hours.put(clip.path, it) }
    }

    private fun open(bytes: ByteArray): MediaMetadataRetriever? {
        val reader = MediaMetadataRetriever()
        return try {
            reader.setDataSource(Bytes(bytes))
            reader
        } catch (_: RuntimeException) {
            reader.release()
            null
        }
    }

    private fun clock() = System.nanoTime() / 1_000_000

    private class Bytes(private val bytes: ByteArray) : MediaDataSource() {
        override fun getSize() = bytes.size.toLong()

        override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
            if (position >= bytes.size) return -1
            val count = minOf(size.toLong(), bytes.size - position).toInt()
            bytes.copyInto(buffer, offset, position.toInt(), position.toInt() + count)
            return count
        }

        override fun close() = Unit
    }

    private companion object {
        /** Les listes sont lues pour une demi-journée de chaque côté. */
        const val AROUND_S = 12 * 3600.0
        /** Les images seules couvrent l'heure en cours, et la précédente pendant que Frigate en fait la vidéo. */
        const val FRAMES_S = 2 * 3600.0
        const val AGAIN_MS = 30_000L
    }
}
