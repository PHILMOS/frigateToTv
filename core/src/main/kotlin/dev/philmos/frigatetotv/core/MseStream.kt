package dev.philmos.frigatetotv.core

import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.io.InterruptedIOException

/**
 * Flux direct de go2rtc à travers Frigate : un WebSocket qui livre du MP4 fragmenté.
 * [read] présente les messages reçus comme une suite continue d'octets.
 */
class MseStream(http: OkHttpClient, url: HttpUrl, private val codecs: String) {
    private val lock = Object()
    private val chunks = ArrayDeque<ByteString>()
    private var offset = 0
    private var queued = 0L
    private var failure: IOException? = null
    private var closed = false

    private val socket: WebSocket =
        http.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send(JSONObject().put("type", "mse").put("value", codecs).toString())
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val message = try { JSONObject(text) } catch (_: JSONException) { return }
                if (message.optString("type") == "error") fail(IOException(message.optString("value")))
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                synchronized(lock) {
                    if (closed || failure != null) return
                    chunks.addLast(bytes)
                    queued += bytes.size
                    if (queued <= MAX_QUEUED_BYTES) {
                        lock.notifyAll()
                        return
                    }
                }
                fail(IOException("Lecture trop lente"))
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
                fail(IOException("Flux fermé par le serveur"))
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                fail(IOException(t.message ?: t.javaClass.simpleName, t))
            }
        })

    private fun fail(error: IOException) {
        synchronized(lock) {
            if (failure == null) failure = error
            lock.notifyAll()
        }
        socket.cancel()
    }

    /** Attend au moins un octet. Lève une exception si le flux est coupé ou muet trop longtemps. */
    @Throws(IOException::class)
    fun read(buffer: ByteArray, position: Int, length: Int): Int {
        if (length == 0) return 0
        synchronized(lock) {
            val deadline = System.nanoTime() + SILENCE_TIMEOUT_MS * 1_000_000
            while (chunks.isEmpty()) {
                failure?.let { throw IOException(it.message, it) }
                if (closed) throw IOException("Flux fermé")
                val remaining = (deadline - System.nanoTime()) / 1_000_000
                if (remaining <= 0) throw IOException("Aucune donnée reçue de la caméra")
                try {
                    lock.wait(remaining)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    throw InterruptedIOException()
                }
            }
            val chunk = chunks.first()
            val count = minOf(length, chunk.size - offset)
            chunk.copyInto(offset, buffer, position, count)
            offset += count
            queued -= count
            if (offset == chunk.size) {
                chunks.removeFirst()
                offset = 0
            }
            return count
        }
    }

    fun close() {
        synchronized(lock) {
            closed = true
            chunks.clear()
            lock.notifyAll()
        }
        socket.cancel()
    }

    companion object {
        const val SILENCE_TIMEOUT_MS = 10_000L
        private const val MAX_QUEUED_BYTES = 32L * 1024 * 1024
    }
}
