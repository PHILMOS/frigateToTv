package dev.philmos.frigatetotv.core

import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import okio.ByteString.Companion.toByteString
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.util.TimeZone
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

    @Test fun systemStatus() {
        fun stats(uptime: Int) = """{"cameras":{"jardin":{"camera_fps":5.1},"porte":{"camera_fps":0.0},"vide":{}},
            "detectors":{"coral":{"inference_speed":8.42}},"cpu_usages":{"frigate.full_system":{"cpu":"12.5","mem":"40.1"},"812":{"cpu":"3"}},
            "gpu_usages":{"intel-vaapi":{"gpu":"7.5%","mem":"-%"},"error-gpu":{"gpu":"","mem":""},"amd-vaapi":{"gpu":"-"}},
            "service":{"uptime":$uptime,"version":"0.17.0-abc","storage":{"/media/frigate/recordings":{"total":2048.0,"used":1536.0,"free":512.0},"/dev/shm":{}}}}"""
        server.enqueue(MockResponse().setBody(stats(3600)))
        val status = client().status()
        assertEquals("/api/stats", server.takeRequest().path)
        assertEquals(
            listOf(CameraState.WORKING, CameraState.OFFLINE, CameraState.UNKNOWN, CameraState.UNKNOWN),
            listOf("jardin", "porte", "vide", "absente").map(status::state),
        )
        assertEquals(CameraState.STARTING, SystemStatus.parse(stats(30)).state("porte"))
        assertEquals(Disk(2.0, 1.5, .5), status.disk)
        assertEquals(listOf(12.5, 40.1, listOf(7.5), listOf(8.42), 3600L, "0.17.0-abc"),
            listOf(status.cpu, status.memory, status.gpus, status.detectors, status.uptime, status.version))
        // Une panne partielle de Frigate laisse des trous, sans tout cacher.
        assertEquals(
            SystemStatus(emptyMap(), null, null, null, emptyList(), emptyList(), null, null),
            SystemStatus.parse("""{"service":{"storage":{"/media/frigate/recordings":{}}}}"""),
        )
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
        assertEquals(FrigateException.Reason.SERVER_ERROR, reason(MockResponse().setResponseCode(502)))
        assertEquals(FrigateException.Reason.NOT_FRIGATE, reason(MockResponse().setResponseCode(404)))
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

    /** Frigate répond [answer] à chaque commande, ou rien. */
    private fun commands(answer: String?): LinkedBlockingQueue<String> {
        val received = LinkedBlockingQueue<String>()
        server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                received.add(text)
                webSocket.send("pas du JSON")
                webSocket.send("""{"topic":"stats","payload":"{}"}""")
                webSocket.send("""{"topic":"autre/recordings/state","payload":"OFF"}""")
                if (answer != null) webSocket.send(answer)
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(code, null)
            }
        }))
        return received
    }

    @Test fun aSwitchWaitsForFrigate() {
        val camera = Camera("cam", "Cam", 0, emptyList())
        val received = commands("""{"topic":"cam/recordings/state","payload":"OFF"}""")
        client().switch(camera, CameraSwitch.RECORDING, on = false)
        assertEquals("/ws", server.takeRequest().path)
        val sent = org.json.JSONObject(received.take())
        assertEquals("cam/recordings/set", sent.getString("topic"))
        assertEquals("OFF", sent.getString("payload"))
    }

    @Test fun aRefusedSwitchFails() {
        val camera = Camera("cam", "Cam", 0, emptyList())
        // Sans un mot, comme pour un utilisateur qui n'est pas administrateur.
        commands(null)
        assertThrows(IOException::class.java) { client().switch(camera, CameraSwitch.DETECTION, on = false, timeoutMs = 300) }
        commands("""{"topic":"cam/detect/state","payload":"ON"}""")
        assertThrows(IOException::class.java) { client().switch(camera, CameraSwitch.DETECTION, on = false, timeoutMs = 300) }
        server.enqueue(MockResponse().setResponseCode(403))
        assertThrows(IOException::class.java) { client().switch(camera, CameraSwitch.DETECTION, on = false) }
    }

    @Test fun marksAMomentAndRestarts() {
        server.enqueue(MockResponse().setBody("{}"))
        client().mark(Camera("a b", "A", 0, emptyList()))
        server.takeRequest().let {
            assertEquals("POST /api/events/a%20b/marked_moment/create", "${it.method} ${it.path}")
            assertEquals(60, org.json.JSONObject(it.body.readUtf8()).getInt("duration"))
        }
        assertEquals("Moment marqué", EventParser.objectName("marked_moment"))
        server.enqueue(MockResponse().setBody("{}"))
        client().restart()
        server.takeRequest().let { assertEquals("POST /api/restart", "${it.method} ${it.path}") }
        server.enqueue(MockResponse().setResponseCode(403))
        assertThrows(IOException::class.java) { client().restart() }
    }

    @Test fun readsWhatIsSwitchedOff() {
        val (a, b, c) = CameraParser.parse("""{"cameras":{
            "a":{"detect":{"enabled":false},"record":{"enabled":false,"enabled_in_config":true}},
            "b":{"detect":{"enabled":true},"record":{"enabled":false,"enabled_in_config":false}},
            "c":{}}}""").sortedBy { it.id }
        assertEquals(listOf(false, false, true), listOf(a.detecting, a.recording, a.canRecord))
        assertEquals(listOf(true, false, false), listOf(b.detecting, b.recording, b.canRecord))
        assertEquals(listOf(true, true, true), listOf(c.detecting, c.recording, c.canRecord))
    }

    private fun event(id: String, start: Double, end: Double? = start + 8) =
        Event(id, "cam", "Chat", start, end, true, "$id.jpg")

    @Test fun parsesEvents() {
        server.enqueue(MockResponse().setBody(
            """[{"id":"1766.5-a","camera":"cam","label":"person","sub_label":"Alice","start_time":1766.5,"end_time":null,"has_clip":true},
                {"id":"1700.1-b","camera":"cam","label":"garden_gnome","sub_label":null,"start_time":1700.1,"end_time":1765.2,"has_clip":false}]"""
        ))
        val camera = Camera("cam", "Cam", 0, emptyList())
        val events = client().events(camera, before = 1.8e9)
        assertEquals(listOf("Personne · Alice", "Garden gnome"), events.map { it.title })
        assertEquals(listOf(null, "1 min 05"), events.map(EventTime::duration))
        assertEquals(listOf(true, false), events.map { it.hasClip })
        assertEquals("/api/events?cameras=cam&limit=50&include_thumbnails=0&before=1800000000.000000", server.takeRequest().path)
        server.enqueue(MockResponse().setBody("jpg"))
        client().image(events[0].thumbnail)
        assertEquals("/api/events/1766.5-a/thumbnail.jpg", server.takeRequest().path)
        server.enqueue(MockResponse().setBody("<html>"))
        assertThrows(IOException::class.java) { client().events(camera) }
    }

    @Test fun parsesAlertsAndCountsActivity() {
        val body = """[{"id":"1-a","camera":"porte","start_time":10.5,"end_time":20.0,"severity":"alert",
              "thumb_path":"/media/frigate/clips/review/thumb-porte-1-a.webp","data":{"objects":["person","person-verified","car"],"audio":["bark"]}},
            {"id":"2-b","camera":"porte","start_time":5,"end_time":null,"severity":"detection","thumb_path":"x","data":{"objects":[]}}]"""
        server.enqueue(MockResponse().setBody(body))
        val alerts = client().lastAlerts(10)
        assertEquals(listOf("Personne, Voiture, Aboiement", "Alerte"), alerts.map { it.title })
        assertEquals("clips/review/thumb-porte-1-a.webp", alerts[0].thumbnail)
        assertEquals("/api/review?after=1.000000&reviewed=-1&severity=alert&limit=10", server.takeRequest().path)
        server.enqueue(MockResponse().setBody(body))
        assertEquals(Activity(total = 2, alerts = 1), client().activity(after = 3.0))
        assertEquals("/api/review?after=3.000000&reviewed=-1", server.takeRequest().path)
    }

    @Test fun clipHasMarginButNeverEndsInTheFuture() {
        fun path(e: Event, now: Double) = client().clipUrl(e, now).substringAfter("/vod/")
        assertEquals("cam/start/95.000000/end/113.000000/master.m3u8", path(event("a", 100.0), 500.0))
        assertEquals("cam/start/95.000000/end/110.000000/master.m3u8", path(event("a", 100.0), 110.0))
        assertEquals("cam/start/95.000000/end/130.000000/master.m3u8", path(event("a", 100.0, null), 130.0))
    }

    @Test fun eventDays() {
        val now = 1_798_290_000_000 // samedi 26 décembre 2026, 14:00 à Madrid
        fun day(hoursAgo: Double) = EventTime.day(now / 1000 - hoursAgo * 3600, now, TimeZone.getTimeZone("Europe/Madrid"))
        assertEquals("Aujourd'hui 00:00", day(14.0))
        assertEquals("Hier 23:30", day(14.5))
        assertEquals("jeu. 24 déc. 14:00", day(48.0))
    }

    @Test fun mergingKeepsOlderEvents() {
        val known = listOf(event("c", 30.0, null), event("b", 20.0), event("a", 10.0))
        val recent = listOf(event("d", 40.0), event("c", 30.0))
        assertEquals(listOf("d", "c", "b", "a"), mergeEvents(known, recent).map { it.id })
        assertEquals(38.0, mergeEvents(known, recent)[1].end!!, 0.0)
        assertEquals(listOf("z"), mergeEvents(known, listOf(event("z", 90.0))).map { it.id })
        assertEquals(emptyList<Event>(), mergeEvents(known, emptyList()))
    }

    @Test fun onlyNewAlertsAreAnnounced() {
        val tracker = AlertTracker()
        fun read(at: Long, vararg events: Event) = tracker.update(events.toList(), at * 1000)?.id
        val a = event("a", 1000.0)
        val b = event("b", 2000.0)
        assertNull("rien au démarrage", read(0, a))
        assertNull(read(5, a))
        assertEquals("b", read(10, b, a))
        assertNull("une seule fois", read(15, b, a))
        assertEquals("détection devenue alerte", "late", read(20, b, event("late", 1900.0), a))
        assertNull("remplace une alerte supprimée", read(25, b, event("old", 500.0)))
        assertEquals("la plus récente", "d", read(30, event("d", 2020.0), event("c", 2010.0), b))
        assertNull("après une veille", read(300, event("e", 2200.0)))
        tracker.reset()
        assertNull(read(301, event("f", 2300.0)))
    }

    @Test fun alertFilter() {
        val alert = event("a", 10.0).copy(labels = listOf("car", "person"))
        val filter = AlertFilter(mutedObjects = setOf("car"))
        assertTrue(filter.accepts(alert, 12))
        assertFalse(filter.accepts(alert.copy(labels = listOf("car")), 12))
        assertFalse(AlertFilter(mutedCameras = setOf("cam")).accepts(alert, 12))
        val night = AlertFilter(quietFrom = 22, quietTo = 7)
        assertEquals(listOf(22, 23, 0, 6), listOf(21, 22, 23, 0, 6, 7, 12).filter(night::isQuiet))
        assertEquals(listOf(9, 10), (0..23).filter(AlertFilter(quietFrom = 9, quietTo = 11)::isQuiet))
    }

    @Test fun ignoredAlertCanBecomeInteresting() {
        val tracker = AlertTracker()
        val filter = AlertFilter(mutedObjects = setOf("car"))
        fun read(at: Long, vararg labels: String) = tracker.update(
            listOf(event("a", 50.0, null).copy(labels = labels.toList())), at * 1000) { filter.accepts(it, 12) }?.id
        tracker.update(emptyList(), 0)
        assertNull(read(5, "car"))
        assertEquals("a", read(10, "car", "person"))
        assertNull(read(15, "car", "person"))
    }

    @Test fun timelineSkipsGaps() {
        server.enqueue(MockResponse().setBody("""[{"start_time":100,"end_time":110.0},{"start_time":110,"end_time":110.01},
            {"start_time":110,"end_time":120},{"start_time":200,"end_time":210}]"""))
        val parts = client().recordings("cam", 90.0, 220.0)
        assertEquals("/api/cam/recordings?after=90.000000&before=220.000000", server.takeRequest().path)
        assertEquals(3, parts.size)
        val timeline = Timeline(parts)
        assertEquals(listOf(100.0, 115.0, 200.0, 205.0, 210.0), listOf(0L, 15_000, 20_000, 25_000, 99_000).map(timeline::timeAt))
        assertEquals(listOf(0L, 15_000, 20_000, 25_000, 30_000), listOf(50.0, 115.0, 150.0, 205.0, 300.0).map(timeline::positionAt))
        assertEquals(115.0, Timeline.snap(parts, 115.0, false)!!, 0.0)
        assertEquals(200.0, Timeline.snap(parts, 150.0, true)!!, 0.0)
        assertEquals(115.0, Timeline.snap(parts, 150.0, false)!!, 0.0)
        assertNull(Timeline.snap(parts, 300.0, true))
        assertNull(Timeline.snap(parts, 50.0, false))
        assertTrue(client().replayUrl("cam", timeline).endsWith("/vod/cam/start/100.010000/end/210.000000/master.m3u8"))
    }

    @Test fun motionAndPreviews() {
        val client = FrigateClient(server.url("/"), FrigateClient.defaultHttp())
        server.enqueue(MockResponse().setBody(
            """[{"start_time":1000,"motion":0.0,"camera":"jardin"},{"start_time":1030,"motion":42.5,"camera":"jardin"}]"""))
        assertEquals(listOf(Motion(1030.0, 42.5f)), client.motion("jardin", 1000.0, 2000.0))
        assertEquals("/api/review/activity/motion?cameras=jardin&after=1000.000000&before=2000.000000&scale=30", server.takeRequest().path)

        server.enqueue(MockResponse().setBody(
            """[{"camera":"jardin","src":"/clips/previews/jardin/0.5-3600.1.mp4","type":"video/mp4","start":0.5,"end":3600.1}]"""))
        assertEquals(listOf(Preview(0.5, 3600.1, "clips/previews/jardin/0.5-3600.1.mp4")), client.previews("jardin", 0.0, 4000.0))
        assertEquals("/api/preview/jardin/start/0.000000/end/4000.000000", server.takeRequest().path)

        // Une caméra peut avoir un tiret dans son nom.
        server.enqueue(MockResponse().setBody("""["preview_cour-nord-3600.1.webp","preview_cour-nord-3630.4.webp","autre"]"""))
        val frames = client.previewFrames("cour-nord", 3600.0, 4000.0)
        server.takeRequest()
        assertEquals(listOf(3600.1, 3630.4), frames.map { it.start })
        assertEquals("api/preview/preview_cour-nord-3630.4.webp/thumbnail.webp", Preview.frameAt(frames, 3660.0)!!.path)
        assertEquals(3600.1, Preview.frameAt(frames, 3629.0)!!.start, 0.0)
        assertNull("la caméra ne donnait plus d'image", Preview.frameAt(frames, 3900.0))

        server.enqueue(MockResponse().setResponseCode(404).setBody("""{"success":false,"message":"No previews found."}"""))
        assertEquals(emptyList<Preview>(), client.previews("jardin", 0.0, 4000.0))
        server.enqueue(MockResponse().setResponseCode(500))
        assertThrows(java.io.IOException::class.java) { client.previews("jardin", 0.0, 4000.0) }
    }

    @Test fun lightStreamAndObjects() {
        val camera = CameraParser.parse("""{"cameras":{"a":{"objects":{"track":["person"]},"audio":{"enabled":true,"listen":["bark"]},
            "live":{"streams":{"Sub":"a_sub","Principal":"a"}}}},"go2rtc":{"streams":{"a":[],"a_sub":[]}}}""")[0]
        assertEquals("a_sub", camera.lightStream!!.source)
        assertEquals(listOf("person", "bark"), camera.objects)
    }

    @Test fun ago() {
        assertEquals(listOf("il y a 40 s", "il y a 12 min", "il y a 3 h 05"),
            listOf(40, 725, 11_110).map { EventTime.ago(20_000.0 - it, 20_000_000) })
    }

    @Test fun cameraChoice() {
        val cameras = listOf("a", "b", "c").map { Camera(it, it, 0, emptyList()) }
        var choice = CameraChoice()
        assertEquals(cameras, choice.apply(cameras))
        choice = choice.move("c", -1, cameras).move("c", -1, cameras).toggle("a")
        assertEquals(listOf("c", "b"), choice.apply(cameras).map { it.id })
        assertEquals(listOf("c", "a", "b"), choice.arrange(cameras).map { it.id })
        assertEquals("déjà en haut", choice, choice.move("c", -1, cameras))
        assertEquals(cameras, choice.toggle("a").move("c", 1, cameras).move("c", 1, cameras).apply(cameras))
        // Une caméra absente de Frigate garde sa place, et une nouvelle arrive à la fin.
        val others = listOf("d", "b", "c").map { Camera(it, it, 0, emptyList()) }
        assertEquals(listOf("c", "b", "d"), choice.arrange(others).map { it.id })
        assertEquals(listOf("a", "b", "c"), choice.move("c", 1, others).arrange(cameras).map { it.id })
    }

    @Test fun multiLayouts() {
        assertEquals(listOf(4, 6, 9, 2), listOf(2, 4, 6, 9).map(MultiLayout::next))
        assertEquals("huit caméras sur un écran", MultiLayout(3, 3), MultiLayout.of(9, 8))
        assertEquals("moins de caméras, plus grandes", MultiLayout(2, 2), MultiLayout.of(9, 3))
        assertEquals(MultiLayout(2, 2), MultiLayout.of(4, 30))
        assertEquals(MultiLayout(3, 3), MultiLayout.of(9, 30))
    }

    @Test fun updates() {
        val updates = UpdateClient(http, server.url("/version.json"), server.url("/tv.apk"))
        server.enqueue(MockResponse().setBody("""{"versionCode":7,"versionName":"1.7","notes":"Mieux"}"""))
        assertEquals(AppVersion(7, "1.7", "Mieux"), updates.latest())
        server.enqueue(MockResponse().setBody("""{"versionCode":7,"versionName":"1.7","notes":"c","history":[
            {"versionCode":6,"versionName":"1.6","notes":"b"},{"versionCode":5,"versionName":"1.5","notes":"a"}]}"""))
        val latest = updates.latest()
        assertEquals(listOf("1.7", "1.6"), latest.since(5).map { it.name })
        assertEquals(listOf("c", "b", "a"), latest.since(0).map { it.notes })
        server.enqueue(MockResponse().setBody("404: Not Found"))
        assertThrows(IOException::class.java) { updates.latest() }
        server.enqueue(MockResponse().setBody("12345"))
        assertEquals("12345" to 5L, updates.download { input, size -> String(input.readBytes()) to size })
    }

    @Test fun reviewCanBeLimitedToCameras() {
        server.enqueue(MockResponse().setBody("[]"))
        client().lastAlerts(10, listOf("a", "b").map { Camera(it, it, 0, emptyList()) })
        assertEquals("a,b", server.takeRequest().requestUrl!!.queryParameter("cameras"))
    }

    @Test fun unseenAlertsStartWithTheOldest() {
        fun alert(id: String, start: Int, seen: Boolean) = """{"id":"$id","camera":"c","start_time":$start,"end_time":${start + 5},
            "severity":"alert","has_been_reviewed":$seen,"thumb_path":"x","data":{}}"""
        server.enqueue(MockResponse().setBody("[${alert("b", 20, false)},${alert("vue", 15, true)},${alert("a", 10, false)}]"))
        assertEquals(listOf("a", "b"), client().unseenAlerts(3.0).map { it.id })
        assertEquals("/api/review?after=3.000000&reviewed=0&severity=alert", server.takeRequest().path)
    }

    @Test fun daysFollowTheClockChange() {
        val paris = TimeZone.getTimeZone("Europe/Paris")
        // Dimanche 25 octobre 2026 : 25 heures.
        val day = Day.of(1_792_929_600.0, paris)
        assertEquals(90_000.0, day.end - day.start, 0.0)
        assertEquals(13 * 3600.0, day.hour(12, paris) - day.start, 0.0)
        assertEquals(day, Day.ago(1, day.end + 60, paris))
        assertTrue(day.start in day && day.end !in day)
        assertEquals(0.5f, day.fraction(day.start + 45_000), 0.001f)
    }

    @Test fun daySummary() {
        val zone = TimeZone.getTimeZone("Europe/Madrid")
        val day = Day.of(1_798_200_000.0, zone)
        fun alert(camera: String, hour: Double, vararg labels: String) =
            Event("$camera-$hour", camera, "", day.start + hour * 3600, null, true, "", labels = labels.toList(), isAlert = true)
        val cameras = listOf(Camera("a", "A", 0, emptyList()), Camera("b", "B", 0, emptyList()))
        val summary = DaySummary(day, cameras, listOf(
            alert("a", 18.5, "person", "car"), alert("a", 18.1, "person"), alert("b", 7.0, "cat"), alert("b", 23.99, "person"),
            alert("a", -0.1, "dog"), alert("a", 24.0, "dog"), alert("masquée", 12.0, "dog"),
        ), zone)
        assertEquals(listOf("b-7.0", "a-18.1", "a-18.5", "b-23.99"), summary.alerts.map { it.id })
        assertEquals(listOf("a-18.1", "a-18.5"), summary.alerts("a", 18).map { it.id })
        assertEquals(mapOf(7 to 1, 18 to 2, 23 to 1), summary.hours(null).withIndex().filter { it.value > 0 }.associate { it.index to it.value })
        assertEquals(2, summary.busiest)
        assertEquals("Personne" to 3, summary.objects().first())
        assertEquals(0, DaySummary(day, emptyList(), emptyList(), zone).busiest)

        val hours = summary.hours("b")
        assertEquals(listOf(7, 23, 23), generateSequence(DaySummary.nextHour(hours, null, true)) { DaySummary.nextHour(hours, it, true) }.take(3).toList())
        assertEquals(7, DaySummary.nextHour(hours, 23, false))
        assertNull(DaySummary.nextHour(hours, 7, false))
        assertNull(DaySummary.nextHour(hours, null, false))
        assertNull(DaySummary.nextHour(summary.hours("vide"), null, true))

        // En automne, l'heure de 2 h a lieu deux fois et la journée garde 24 colonnes.
        val long = Day.of(1_792_900_000.0, zone)
        assertEquals(25.0, (long.end - long.start) / 3600, 0.0)
        val twice = listOf(2.5, 3.5, 24.5).map { Event("$it", "a", "", long.start + it * 3600, null, true, "") }
        assertEquals(listOf(2 to 2, 23 to 1), DaySummary(long, cameras, twice, zone).hours("a").withIndex().filter { it.value > 0 }.map { it.index to it.value })
    }

    @Test fun jumpsBetweenAlerts() {
        fun e(start: Double, alert: Boolean = true) = Event("$start", "c", "", start, start + 10, true, "", isAlert = alert)
        val list = listOf(e(300.0), e(250.0, alert = false), e(200.0), e(100.0))
        assertEquals(200.0, AlertJump.previous(list, 299.0)!!.start, 0.0)
        assertEquals("rappuyer aussitôt remonte encore", 100.0, AlertJump.previous(list, 199.0)!!.start, 0.0)
        assertEquals("plus tard, l'alerte recommence", 200.0, AlertJump.previous(list, 210.0)!!.start, 0.0)
        assertEquals(300.0, AlertJump.next(list, 197.0)!!.start, 0.0)
        assertEquals(200.0, AlertJump.next(list, 97.0)!!.start, 0.0)
        assertNull(AlertJump.next(list, 297.0))
        assertNull(AlertJump.previous(list, 97.0))
    }

    @Test fun searchesAndMarksSeen() {
        val body = """[{"id":"1-a","camera":"c","start_time":10,"end_time":20,"severity":"alert","has_been_reviewed":false,"thumb_path":"x","data":{}},
            {"id":"2-b","camera":"c","start_time":5,"end_time":6,"severity":"detection","has_been_reviewed":false,"thumb_path":"x","data":{}}]"""
        server.enqueue(MockResponse().setBody(body))
        val found = client().alerts(null, "car", Day(100.0, 200.0), before = 150.0, unseenOnly = true)
        assertEquals(listOf(true, false), found.map { it.unseen })
        assertEquals(
            "/api/review?after=100.000000&reviewed=0&severity=alert&limit=50&before=150.000000&labels=car", server.takeRequest().path
        )
        assertEquals(listOf("1-a"), EventParser.activity(body).unseen)
        server.enqueue(MockResponse().setBody("[]"))
        client().events(null, "car", Day(100.0, 200.0))
        assertEquals(
            "/api/events?limit=50&include_thumbnails=0&before=200.000000&after=100.000000&labels=car", server.takeRequest().path
        )
        // Un Frigate qui ne change rien ne doit pas faire tourner la boucle sans fin.
        listOf(body, "{}", body).forEach { server.enqueue(MockResponse().setBody(it)) }
        assertFalse(client().markAllSeen(null))
        server.takeRequest()
        val sent = server.takeRequest()
        assertEquals("POST /api/reviews/viewed", "${sent.method} ${sent.path}")
        assertEquals("""{"ids":["1-a","2-b"]}""", sent.body.readUtf8())
    }

    @Test fun zoomStaysInsideTheImage() {
        val twice = ZoomAxis().resized(1000.0, 2000.0)
        assertEquals(0.0, twice.offset(2000.0), 0.0)
        val right = twice.moved(1).moved(1).moved(1).moved(1)
        assertEquals("bord droit", -500.0, right.offset(2000.0), 0.0)
        assertEquals("un quart d'écran", -250.0, right.moved(-1).offset(2000.0), 0.0)
        assertEquals("agrandir garde le même endroit", 0.75, right.resized(1000.0, 4000.0).center, 0.0)
        // Bandes noires : l'image agrandie tient encore dans l'écran.
        assertEquals(ZoomAxis(), right.resized(1000.0, 900.0).moved(1))
    }

    @Test fun keepsRecordings() {
        server.enqueue(MockResponse().setBody("{}"))
        client().keep("porte", 100.0, 160.5, "Porte · Chat")
        val sent = server.takeRequest()
        assertEquals("POST /api/export/porte/start/100.000000/end/160.500000", "${sent.method} ${sent.path}")
        assertEquals("""{"name":"Porte · Chat"}""", sent.body.readUtf8())
        server.enqueue(MockResponse().setResponseCode(400))
        assertThrows(IOException::class.java) { client().keep("porte", 1.0, 2.0, "") }

        server.enqueue(MockResponse().setBody(
            """[{"id":"porte_a","camera":"porte","name":"Porte · Chat","date":100,"in_progress":false,
                 "video_path":"/media/frigate/exports/porte_a.mp4","thumb_path":"/media/frigate/clips/export/porte_a.webp"},
                {"id":"porte_b","camera":"porte","name":"B","date":90,"in_progress":true,"video_path":"/media/frigate/exports/b.mp4","thumb_path":""}]"""
        ))
        val (ready, running) = client().kept()
        assertEquals("clips/export/porte_a.webp", ready.thumbnail)
        assertEquals(server.url("/exports/porte_a.mp4").toString(), client().clipUrl(ready))
        assertEquals("", EventTime.duration(ready))
        assertTrue(ready.hasClip)
        assertEquals("21/12/2026 08:05", EventTime.stamp(1797840300.0, TimeZone.getTimeZone("UTC")))
        assertFalse("vidéo en préparation", running.hasClip)
        assertNull(EventTime.duration(running))
    }

    @Test fun columns() {
        assertEquals(listOf(1, 2, 3, 4), listOf(1, 4, 9, 40).map { GridColumns.resolve(GridColumns.AUTO, it) })
        assertEquals(6, GridColumns.resolve(6, 2))
        assertEquals(GridColumns.AUTO, GridColumns.next(6))
    }

    @Test fun speaksEnglish() {
        val utc = TimeZone.getTimeZone("UTC")
        val now = 1_797_840_300_000 // 21 décembre 2026, 08:05
        Language.current = Language.ENGLISH
        try {
            assertEquals("License plate", EventParser.objectName("license_plate"))
            assertEquals("Alert", EventParser.alerts("""[{"id":"a","camera":"c","start_time":1,"thumb_path":"t"}]""").single().title)
            assertEquals("Today 08:05", EventTime.day(now / 1000.0, now, utc))
            assertEquals("Yesterday 08:05", EventTime.day(now / 1000.0 - 86_400, now, utc))
            assertEquals("Mon 14 Dec 08:05", EventTime.day(now / 1000.0 - 7 * 86_400, now, utc))
            assertEquals("2026-12-21 08:05", EventTime.stamp(now / 1000.0, utc))
            assertEquals("12 min ago", EventTime.ago(now / 1000.0 - 725, now))
        } finally {
            Language.current = Language.FRENCH
        }
    }

    @Test fun speaksTheOtherLanguages() {
        val utc = TimeZone.getTimeZone("UTC")
        val now = 1_797_840_300_000 // 21 décembre 2026, 08:05
        fun said() = listOf(
            EventParser.objectName("car"), EventTime.day(now / 1000.0, now, utc), EventTime.date(now / 1000.0 - 7 * 86_400, now, utc),
            EventTime.stamp(now / 1000.0, utc), EventTime.ago(now / 1000.0 - 11_100, now),
        )
        try {
            Language.current = Language.GERMAN
            assertEquals(listOf("Auto", "Heute 08:05", "Mo. 14. Dez.", "21.12.2026 08:05", "vor 3 h 05"), said())
            Language.current = Language.SPANISH
            assertEquals(listOf("Coche", "Hoy 08:05", "lun 14 dic", "21/12/2026 08:05", "hace 3 h 05"), said())
            Language.current = Language.ITALIAN
            assertEquals(listOf("Auto", "Oggi 08:05", "lun 14 dic", "21/12/2026 08:05", "3 h 05 fa"), said())
            Language.current = Language.DUTCH
            assertEquals(listOf("Auto", "Vandaag 08:05", "ma 14 dec", "21-12-2026 08:05", "3 u 05 geleden"), said())
        } finally {
            Language.current = Language.FRENCH
        }
        val named = Language.entries.filter { it != Language.ENGLISH }.map { it.words.labels.keys }
        assertEquals("les mêmes objets dans toutes les langues", 1, named.distinct().size)
        assertEquals(Language.DUTCH, Language.of("nl"))
        assertEquals(Language.ENGLISH, Language.of("pt"))
    }

    @Test fun pinCodes() {
        val pin = PinCode.of("0412")
        assertTrue(pin.matches("0412"))
        assertFalse(pin.matches("412"))
        assertFalse("0412" in pin.toString())
        assertTrue(PinCode.parse(pin.toString())!!.matches("0412"))
        assertNotEquals(pin.toString(), PinCode.of("0412").toString())
        val guard = PinGuard()
        repeat(4) { guard.failed(1_000) }
        assertEquals(0, guard.wait(1_000))
        guard.failed(1_000)
        assertEquals(30, guard.wait(1_000))
        assertEquals(1, guard.wait(30_500))
        assertEquals(0, guard.wait(31_000))
    }

    /** Frigate sur le port 8971 : la session demandée, un seul compte, et le nombre de connexions. */
    private class Protected : Dispatcher() {
        @Volatile var token = "un"
        val logins = java.util.concurrent.atomic.AtomicInteger()

        override fun dispatch(request: RecordedRequest): MockResponse = when {
            request.path == "/api/login" -> {
                logins.incrementAndGet()
                val body = org.json.JSONObject(request.body.readUtf8())
                if (body.getString("user") == "tv" && body.getString("password") == "secret")
                    MockResponse().addHeader("Set-Cookie", "frigate_token=$token; HttpOnly; Path=/; SameSite=lax")
                else MockResponse().setResponseCode(401)
            }
            request.getHeader("Cookie") != "frigate_token=$token" -> MockResponse().setResponseCode(401).addHeader("Location", "/login")
            request.path!!.startsWith("/live") -> MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
                override fun onMessage(webSocket: WebSocket, text: String) {
                    webSocket.send(byteArrayOf(1, 2, 3).toByteString())
                }
            })
            request.path == "/api/config" -> MockResponse().setBody("""{"cameras":{"a":{}}}""")
            else -> MockResponse().setBody("image")
        }
    }

    private fun reasonOf(client: FrigateClient) = assertThrows(FrigateException::class.java) { client.cameras() }

    @Test fun logsInWhenFrigateAsks() {
        val frigate = Protected()
        server.dispatcher = frigate
        val url = server.url("/")
        assertEquals(FrigateException.Reason.LOGIN_REQUIRED, reasonOf(FrigateClient(url, http)).reason)

        val client = FrigateClient(url, http, Credentials("tv", "secret"), null)
        val pool = java.util.concurrent.Executors.newFixedThreadPool(6)
        pool.invokeAll(List(12) { java.util.concurrent.Callable { client.image("x.jpg") } }).forEach { assertEquals("image", String(it.get())) }
        pool.shutdown()
        assertEquals("une seule connexion pour toutes les images", 1, frigate.logins.get())
        assertEquals(1, client.cameras().size)
        frigate.token = "deux"
        val live = client.openLive("a", "avc1")
        assertEquals("le direct aussi, avec une session expirée", 3, live.read(ByteArray(10), 0, 10))
        live.close()
        assertEquals(2, frigate.logins.get())

        val refused = FrigateClient(url, http, Credentials("tv", "faux"), null)
        repeat(3) { assertEquals(FrigateException.Reason.LOGIN_REFUSED, reasonOf(refused).reason) }
        assertEquals("ne pas insister après un refus", 3, frigate.logins.get())
    }

    @Test fun acceptsOnlyTheChosenCertificate() {
        fun certificate() = HeldCertificate.Builder().commonName("*").build()
        fun serve(on: MockWebServer, held: HeldCertificate) =
            on.useHttps(HandshakeCertificates.Builder().heldCertificate(held).build().sslSocketFactory(), false)
        val frigate = Protected()
        serve(server, certificate())
        server.dispatcher = frigate
        val url = server.url("/")
        val tv = Credentials("tv", "secret")
        val unknown = reasonOf(FrigateClient(url, http, tv, null))
        assertEquals(FrigateException.Reason.UNTRUSTED, unknown.reason)
        assertEquals("mot de passe non envoyé", 0, frigate.logins.get())
        assertEquals(1, FrigateClient(url, http, tv, unknown.fingerprint).cameras().size)

        val other = MockWebServer()
        serve(other, certificate())
        other.dispatcher = Protected()
        val changed = reasonOf(FrigateClient(other.url("/"), http, tv, unknown.fingerprint))
        assertEquals(FrigateException.Reason.UNTRUSTED, changed.reason)
        assertNotEquals(unknown.fingerprint, changed.fingerprint)
        other.shutdown()

        // Sans TLS, Frigate répond en clair au début de la connexion sécurisée.
        java.net.ServerSocket(0).use { plain ->
            kotlin.concurrent.thread(isDaemon = true) {
                while (!plain.isClosed) runCatching {
                    plain.accept().use {
                        it.getInputStream().read(ByteArray(4096))
                        it.getOutputStream().write("HTTP/1.1 400 Bad Request\r\n\r\n".toByteArray())
                    }
                }
            }
            val secure = ServerAddress.parse("https://localhost:${plain.localPort}")!!
            assertEquals(FrigateException.Reason.NOT_SECURE, reasonOf(FrigateClient(secure, http, tv, null)).reason)
        }
        assertEquals("https://192.168.1.10:8971/", ServerAddress.parse("192.168.1.10", login = true).toString())
        assertEquals("http://192.168.1.10:8971/", ServerAddress.parse("http://192.168.1.10:8971", login = true).toString())
    }
}
