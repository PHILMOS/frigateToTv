package dev.philmos.frigatetotv.core

import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.ByteString.Companion.toByteString
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class CoreTest {
    private val server = MockWebServer()
    private val http = FrigateClient.defaultHttp()
    private fun client() = FrigateClient(server.url("/"), http)

    @After fun stop() {
        server.shutdown()
        http.dispatcher.executorService.shutdown()
        http.connectionPool.evictAll()
    }

    @Test fun addresses() {
        fun p(s: String) = ServerAddress.parse(s)?.toString()
        assertEquals("http://192.168.1.10:5000/", p(" 192.168.1.10 "))
        assertEquals("http://192.168.1.10:80/".replace(":80", ""), p("192.168.1.10:80"))
        assertEquals("http://frigate.local:8971/", p("frigate.local:8971/"))
        assertEquals("https://nvr.lan/frigate/", p("https://nvr.lan/frigate?x=1"))
        assertNull(p(""))
        assertNull(p("192.168 1.10"))
        assertNull(p("http://"))
    }

    @Test fun parsesConfig() {
        val list = CameraParser.parse(
            """{"cameras":{
              "porte":{"enabled":true,"friendly_name":"Porte d'entrée","ui":{"order":2,"dashboard":true},"detect":{"height":720},
                       "live":{"streams":{"HD":"porte_main","absent":"inconnu"}}},
              "jardin_nord":{"friendly_name":null,"ui":{"order":1},"live":{"streams":{"jardin_nord":"jardin_nord"}}},
              "garage":{"enabled":true,"ui":{"order":3},"live":{"streams":{"garage":"garage"}}},
              "off":{"enabled":false},
              "cachee":{"ui":{"dashboard":false}}},
              "go2rtc":{"streams":{"porte_main":["x"],"jardin_nord":["x"]}}}"""
        )
        assertEquals(listOf("jardin_nord", "porte", "garage"), list.map { it.id })
        assertEquals(listOf("Jardin nord", "Porte d'entrée", "Garage"), list.map { it.name })
        assertEquals(listOf(LiveStream("HD", "porte_main")), list[1].streams)
        assertTrue(list[2].streams.isEmpty())
    }

    @Test fun noCameraLimit() {
        val cams = (1..500).joinToString(",") { "\"cam$it\":{\"ui\":{\"order\":$it}}" }
        assertEquals(500, CameraParser.parse("{\"cameras\":{$cams}}").size)
    }

    @Test fun errorsAreExplained() {
        fun reason(r: MockResponse): FrigateException.Reason {
            server.enqueue(r)
            return assertThrows(FrigateException::class.java) { client().cameras() }.reason
        }
        assertEquals(FrigateException.Reason.LOGIN_REQUIRED, reason(MockResponse().setResponseCode(401)))
        assertEquals(FrigateException.Reason.NOT_FRIGATE, reason(MockResponse().setBody("<html>")))
        assertEquals(FrigateException.Reason.NOT_FRIGATE, reason(MockResponse().setBody("{}")))
        val c = client()
        server.shutdown()
        assertEquals(FrigateException.Reason.UNREACHABLE,
            assertThrows(FrigateException::class.java) { c.cameras() }.reason)
    }

    @Test fun snapshotNeverUpscales() {
        server.enqueue(MockResponse().setBody("jpg").setHeader("X-Frigate-Offline", "true"))
        val s = client().snapshot(Camera("a b", "A", 360, emptyList()), 540)
        assertTrue(s.offline)
        assertEquals("/api/a%20b/latest.jpg?height=360", server.takeRequest().path)
    }

    @Test fun liveStreamIsContinuousThenReportsClose() {
        val received = LinkedBlockingQueue<String>()
        server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                received.add(text)
                webSocket.send("""{"type":"mse","value":"video/mp4"}""")
                webSocket.send(byteArrayOf(1, 2, 3).toByteString())
                webSocket.send(byteArrayOf(4, 5).toByteString())
                webSocket.close(1000, null)
            }
            override fun onOpen(webSocket: WebSocket, response: Response) {}
        }))
        val stream = client().openLive("cam 1", "avc1.640029")
        val out = mutableListOf<Byte>()
        val buf = ByteArray(2)
        assertThrows(IOException::class.java) {
            while (true) { val n = stream.read(buf, 0, 2); out += buf.take(n) }
        }
        assertEquals(listOf<Byte>(1, 2, 3, 4, 5), out)
        assertTrue(received.poll(1, TimeUnit.SECONDS)!!.contains("avc1.640029"))
        assertEquals("/live/mse/api/ws?src=cam%201", server.takeRequest().path)
        stream.close()
    }

    @Test fun liveErrorMessageIsReported() {
        server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                webSocket.send("""{"type":"error","value":"mse: stream not found"}""")
            }
        }))
        val stream = client().openLive("x", "avc1")
        val e = assertThrows(IOException::class.java) { stream.read(ByteArray(1), 0, 1) }
        assertEquals("mse: stream not found", e.message)
    }

    @Test fun columns() {
        assertEquals(listOf(1, 2, 3, 4), listOf(1, 4, 9, 40).map { GridColumns.resolve(GridColumns.AUTO, it) })
        assertEquals(6, GridColumns.resolve(6, 2))
        assertEquals(GridColumns.AUTO, GridColumns.next(6))
    }
}
