package dev.philmos.frigatetotv.core

import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/** Ce que l'on peut couper ou remettre en marche sur une caméra, avec son nom dans les messages de Frigate. */
enum class CameraSwitch(internal val topic: String) {
    DETECTION("detect") {
        override fun isOn(camera: Camera) = camera.detecting
        override fun set(camera: Camera, on: Boolean) = camera.copy(detecting = on)
    },
    RECORDING("recordings") {
        override fun isOn(camera: Camera) = camera.recording
        override fun set(camera: Camera, on: Boolean) = camera.copy(recording = on)
    };

    abstract fun isOn(camera: Camera): Boolean
    abstract fun set(camera: Camera, on: Boolean): Camera

    /**
     * Passe par le WebSocket de la page web de Frigate, le même depuis la version 0.14. Frigate annonce chaque
     * changement à tous, mais ne dit rien quand il le refuse : sans annonce, c'est un échec.
     */
    internal fun send(http: OkHttpClient, url: HttpUrl, camera: String, on: Boolean, timeoutMs: Long) {
        val done = CompletableFuture<Unit>()
        val value = if (on) "ON" else "OFF"
        val socket = http.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send(JSONObject().put("topic", "$camera/$topic/set").put("payload", value).toString())
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val message = try { JSONObject(text) } catch (_: JSONException) { return }
                if (message.optString("topic") == "$camera/$topic/state" && message.optString("payload") == value) done.complete(Unit)
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                done.completeExceptionally(IOException("Fermé par le serveur"))
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                done.completeExceptionally(t)
            }
        })
        try {
            done.get(timeoutMs, TimeUnit.MILLISECONDS)
            socket.close(1000, null)
        } catch (e: TimeoutException) {
            throw IOException("Sans réponse de Frigate", e)
        } catch (e: ExecutionException) {
            throw IOException(e.cause)
        } finally {
            if (!done.isDone || done.isCompletedExceptionally) socket.cancel()
        }
    }
}
