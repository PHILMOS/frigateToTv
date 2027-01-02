package dev.philmos.frigatetotv

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.KeyEvent
import android.view.View
import android.widget.TextView
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.recyclerview.widget.RecyclerView
import androidx.test.platform.app.InstrumentationRegistry
import dev.philmos.frigatetotv.core.Camera
import dev.philmos.frigatetotv.core.Event
import dev.philmos.frigatetotv.core.Language
import dev.philmos.frigatetotv.core.LiveStream
import dev.philmos.frigatetotv.core.FrigateClient
import dev.philmos.frigatetotv.core.UpdateClient
import kotlinx.coroutines.runBlocking
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowAlertDialog
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Duration
import java.util.concurrent.ConcurrentLinkedQueue

/** Versions 9.8 à 9.1, puis une plus ancienne que celle-ci. */
private val HISTORY = ((8 downTo 1).map { 90 + it to "9.$it" } + (1 to "0.9")).joinToString(",") { (code, name) ->
    """{"versionCode":$code,"versionName":"$name","notes":"A change with a sentence long enough to take most of a line on the television."}"""
}

/** Le menu de la mosaïque, de haut en bas. */
private val MENU = listOf(R.id.summary, R.id.open_events, R.id.open_day, R.id.multi, R.id.tour, R.id.toggle_alerts, R.id.update, R.id.open_status, R.id.settings)

/** Parcourt les écrans touche par touche, face à un faux Frigate. La vidéo elle-même n'est pas décodée ici. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [31], qualifiers = "fr-w960dp-h540dp-land-television-xhdpi")
class RemoteControlTest {
    private val server = MockWebServer()
    private val paths = ConcurrentLinkedQueue<String>()
    private val app get() = RuntimeEnvironment.getApplication() as App
    @Volatile private var newAlerts = 0
    @Volatile private var stats: String? = null
    /** Les alertes de la journée demandée par son résumé. */
    @Volatile private var dayAlerts = "[]"
    @Volatile private var lastRecordingAgo = 20
    /** Frigate a des images d'aperçu depuis tant de secondes, et une vidéo d'aperçu avant. Null s'il n'a rien. */
    @Volatile private var previews: Int? = null
    /** Retard de Frigate, pour changer d'avis avant sa réponse. */
    @Volatile private var slowMs = 0L
    /** Ce que l'on a coupé, par exemple « cam1/detect ». */
    private val switchedOff = ConcurrentLinkedQueue<String>()
    /** Frigate ignore les commandes, comme pour un utilisateur qui n'est pas administrateur. */
    @Volatile private var refuses = false
    /** Les moments marqués et les redémarrages demandés. */
    private val asked = ConcurrentLinkedQueue<String>()
    private val seen = ConcurrentLinkedQueue<String>()
    private val kept = ConcurrentLinkedQueue<String>()
    private val now = System.currentTimeMillis() / 1000.0

    private fun event(camera: String, i: Int) =
        """{"id":"$camera-$i","camera":"$camera","label":"${listOf("person", "car", "cat")[i % 3]}","sub_label":null,
            "start_time":${now - 60 - i * 5000},"end_time":${if (i == 0) null else now - 48 - i * 5000},"has_clip":${i != 2}}"""

    private fun review(i: Int) =
        """{"id":"r$i","camera":"cam${if (i < 0) 3 else i % 12 + 1}","start_time":${now - 100 - i * 9000},"end_time":${now - 80 - i * 9000},
            "severity":"${if (i < 0 || i % 3 == 0) "alert" else "detection"}","thumb_path":"/media/frigate/clips/review/thumb-r$i.webp","has_been_reviewed":${i > 8 || "r$i" in seen},
            "data":{"objects":["${if (i < 0 || i % 2 == 0) "person" else "car"}"]}}"""

    @Before fun start() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val url = request.requestUrl!!
                paths += request.path!!
                val path = url.encodedPath
                if (path.endsWith("/recordings") || path == "/api/events") Thread.sleep(slowMs)
                return when {
                    path == "/current.json" -> MockResponse().setBody(
                        """{"versionCode":${BuildConfig.VERSION_CODE},"versionName":"9.0","notes":"Current.","history":[$HISTORY]}""")
                    path == "/version.json" ->
                        MockResponse().setBody("""{"versionCode":99,"versionName":"9.9","notes":"First change.","history":[$HISTORY]}""")
                    path == "/api/config" -> MockResponse().setBody(
                        (1..12).joinToString(",", "{\"cameras\":{", "}}") { "\"cam$it\":{\"ui\":{\"order\":$it},\"objects\":{\"track\":[\"person\",\"car\"]}," +
                            "\"detect\":{\"enabled\":${"cam$it/detect" !in switchedOff}}," +
                            "\"record\":{\"enabled\":${it != 2 && "cam$it/recordings" !in switchedOff},\"enabled_in_config\":${it != 2}}}" })
                    path == "/ws" -> MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
                        override fun onMessage(webSocket: WebSocket, text: String) {
                            if (refuses) return
                            val message = JSONObject(text)
                            val target = message.getString("topic").removeSuffix("/set")
                            if (message.getString("payload") == "OFF") switchedOff += target else switchedOff -= target
                            webSocket.send(message.put("topic", "$target/state").toString())
                        }

                        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                            webSocket.close(code, null)
                        }
                    })
                    path.endsWith("/marked_moment/create") || path == "/api/restart" -> {
                        asked += "${request.method} $path"
                        if (refuses) MockResponse().setResponseCode(403) else MockResponse().setBody("{}")
                    }
                    path == "/api/stats" -> stats?.let { MockResponse().setBody(it) } ?: MockResponse().setResponseCode(500)
                    path == "/api/events" -> {
                        val first = if (url.queryParameter("before") == null) 0 else 50
                        val camera = url.queryParameter("cameras") ?: "cam1"
                        val range = if (camera == "cam2") IntRange.EMPTY else first until if (first == 0) 50 else 60
                        MockResponse().setBody(range.joinToString(",", "[", "]") { event(camera, it) })
                    }
                    path.startsWith("/api/export/") -> {
                        kept += "${request.method} $path ${request.body.readUtf8()}"
                        MockResponse().setBody("{}")
                    }
                    path == "/api/exports" -> MockResponse().setBody(
                        """[{"id":"cam1_a","camera":"cam1","name":"Caméra 1 · Chat · 27/12/2026 10:00","date":${now - 65},"in_progress":false,
                            "video_path":"/media/frigate/exports/cam1_a.mp4","thumb_path":"/media/frigate/clips/export/cam1_a.webp"}]""")
                    path == "/api/reviews/viewed" -> {
                        val ids = org.json.JSONObject(request.body.readUtf8()).getJSONArray("ids")
                        repeat(ids.length()) { seen += ids.getString(it) }
                        MockResponse().setBody("{}")
                    }
                    path == "/api/review" && url.queryParameter("severity") == "alert" && url.queryParameter("limit") == null &&
                        url.queryParameter("reviewed") == "-1" -> MockResponse().setBody(dayAlerts)
                    path == "/api/review" -> {
                        val alerts = url.queryParameter("severity") == "alert"
                        val before = url.queryParameter("before")?.toDouble() ?: now
                        val all = (0 until 40).filter { !alerts || it % 3 == 0 }.filter { now - 100 - it * 9000 < before }
                            .filter { url.queryParameter("reviewed") != "0" || (it <= 8 && "r$it" !in seen) }
                            .take(if (alerts) minOf(10, url.queryParameter("limit")?.toInt() ?: 10) else 40)
                        val latest = (-newAlerts..-1).toList()
                        MockResponse().setBody((latest + all).joinToString(",", "[", "]", transform = ::review))
                    }
                    path == "/api/review/activity/motion" -> {
                        val from = url.queryParameter("after")!!.toDouble()
                        MockResponse().setBody((0 until 240).map { now - it * 30 }.filter { it > from }.withIndex()
                            .joinToString(",", "[", "]") { (i, it) -> """{"start_time":${it.toLong()},"motion":${(i * 37 % 100).toDouble()},"camera":"cam1"}""" })
                    }
                    path.startsWith("/api/preview/cam1/") && path.endsWith("/frames") -> previews?.let { ago ->
                        MockResponse().setBody((0..ago / 30).joinToString(",", "[", "]") { "\"preview_cam1-${now - ago + it * 30}.webp\"" })
                    } ?: MockResponse().setResponseCode(404)
                    path.startsWith("/api/preview/cam1/") && !path.endsWith(".webp") -> previews?.let {
                        MockResponse().setBody("""[{"camera":"cam1","src":"/clips/previews/cam1/a.mp4","type":"video/mp4","start":${now - 4200},"end":${now - it}}]""")
                    } ?: MockResponse().setResponseCode(404)
                    path.endsWith("/recordings") -> {
                        val from = url.queryParameter("after")!!.toDouble()
                        val to = url.queryParameter("before")!!.toDouble()
                        // Une interruption d'une heure, il y a deux heures.
                        val parts = generateSequence(now - lastRecordingAgo) { it - 10 }.takeWhile { it > from }
                            .filter { it - 10 < to && (it > now - 7200 || it < now - 10_800) }.toList().reversed()
                        MockResponse().setBody(parts.joinToString(",", "[", "]") { """{"start_time":${it - 10},"end_time":$it}""" })
                    }
                    path.startsWith("/vod") -> MockResponse().setResponseCode(404)
                    else -> MockResponse().setBody(Buffer().write(picture(path)))
                }
            }
        }
        server.start()
        app.updater.client = UpdateClient(FrigateClient.defaultHttp(), server.url("/version.json"), server.url("/tv.apk"))
        app.address = server.url("/").toString()
        app.allCameras = (1..3).map { Camera("cam$it", "Caméra $it", 0, emptyList()) }
    }

    @After fun stop() = server.shutdown()

    private fun picture(path: String): ByteArray {
        val bitmap = Bitmap.createBitmap(320, 180, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).drawColor(Color.HSVToColor(floatArrayOf((path.hashCode() and 0xffff) % 360f, .45f, .5f)))
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    private fun waitFor(what: String, stepMs: Long = 20, condition: () -> Boolean) {
        repeat(200) {
            shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(stepMs))
            if (condition()) return
            Thread.sleep(10)
        }
        fail("Attendu : $what")
    }

    private fun settle() = repeat(20) {
        shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(10))
        Thread.sleep(10)
    }

    /** Comme sur la télévision : l'écran d'abord, puis le déplacement du focus s'il n'a pas pris la touche. */
    private fun Activity.press(vararg keys: Int) = keys.forEach { key ->
        val used = dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
        dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key))
        val direction = when (key) {
            KeyEvent.KEYCODE_DPAD_LEFT -> View.FOCUS_LEFT
            KeyEvent.KEYCODE_DPAD_RIGHT -> View.FOCUS_RIGHT
            KeyEvent.KEYCODE_DPAD_UP -> View.FOCUS_UP
            KeyEvent.KEYCODE_DPAD_DOWN -> View.FOCUS_DOWN
            else -> 0
        }
        if (!used && direction != 0) window.decorView.findFocus()?.focusSearch(direction)?.requestFocus(direction)
        settle()
    }

    private fun Activity.text(id: Int) = findViewById<TextView>(id).text.toString()
    private fun Activity.list(id: Int) = findViewById<RecyclerView>(id)
    private fun RecyclerView.focused() = focusedChild?.let(::getChildAdapterPosition)

    /** Garde une capture si le dossier CAPTURES est donné. */
    private fun Activity.capture(name: String) {
        val dir = System.getenv("CAPTURES") ?: return
        settle()
        val root = window.decorView
        val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun openCamera(id: String) = Robolectric.buildActivity(
        PlayerActivity::class.java, Intent(app, PlayerActivity::class.java).putExtra(PlayerActivity.EXTRA_CAMERA, id)
    ).setup().visible().also { it.windowFocusChanged(true) }

    @Test fun eventsOfACamera() {
        val controller = openCamera("cam1")
        val screen = controller.get()
        val events = screen.list(R.id.events)
        waitFor("50 événements") { events.adapter!!.itemCount == 50 && events.childCount > 0 }
        assertEquals(View.VISIBLE, events.visibility)
        assertNull("la bande ne prend pas la télécommande d'elle-même", events.focused())
        screen.capture("camera")

        screen.press(KeyEvent.KEYCODE_DPAD_DOWN)
        assertEquals(0, events.focused())
        screen.press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals(1, events.focused())
        assertEquals("Caméra 1", screen.text(R.id.name))
        screen.capture("evenements")

        screen.press(KeyEvent.KEYCODE_DPAD_CENTER)
        val clip = shadowOf(screen).nextStartedActivity
        assertEquals(ClipActivity::class.java.name, clip.component!!.className)
        assertTrue(clip.getStringExtra("clip")!!.contains("/vod/cam1/start/"))

        controller.pause().stop().start().resume()
        settle()
        assertEquals("retour sur le même événement", 1, events.focused())

        screen.press(*IntArray(45) { KeyEvent.KEYCODE_DPAD_RIGHT })
        waitFor("la suite des événements") { events.adapter!!.itemCount == 60 }
        assertEquals(46, events.focused())
        assertEquals(1, paths.count { it.startsWith("/api/events?") && "before" in it })

        screen.press(KeyEvent.KEYCODE_BACK)
        assertFalse("retour quitte la bande, pas l'écran", screen.isFinishing)
        assertNull(events.focused())
        screen.press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals("Caméra 2", screen.text(R.id.name))
        waitFor("aucun événement") { screen.text(R.id.events_message).startsWith("Aucun") }
        screen.press(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT)
        assertEquals("Caméra 1", screen.text(R.id.name))
        screen.press(KeyEvent.KEYCODE_BACK)
        assertTrue(screen.isFinishing)
        controller.close()
    }

    @Test fun alertsAboveTheGrid() {
        app.allCameras = emptyList()
        val controller = Robolectric.buildActivity(GridActivity::class.java).setup().visible()
        controller.windowFocusChanged(true)
        val screen = controller.get()
        val alerts = screen.list(R.id.alerts)
        val grid = screen.list(R.id.grid)
        waitFor("10 alertes") { alerts.adapter!!.itemCount == 10 && alerts.childCount > 0 && grid.focused() == 0 }
        assertEquals("40 activités en 2 jours, dont 14 alertes (3 nouvelles)", screen.text(R.id.activity))
        screen.press(KeyEvent.KEYCODE_DPAD_UP)
        assertNotNull("haut mène aux alertes", alerts.focused())
        repeat(12) { if (alerts.focused() != 0) screen.press(KeyEvent.KEYCODE_DPAD_LEFT) }
        screen.press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals(1, alerts.focused())
        screen.capture("mosaique")
        screen.press(KeyEvent.KEYCODE_DPAD_CENTER)
        val clip = shadowOf(screen).nextStartedActivity
        assertTrue(clip.getStringExtra("clip")!!.contains("/vod/cam4/start/"))
        screen.press(KeyEvent.KEYCODE_DPAD_UP)
        assertNotNull("haut ne mène pas au menu", alerts.focused())
        screen.press(KeyEvent.KEYCODE_DPAD_DOWN)
        assertNotNull(grid.focused())
        controller.close()
    }

    @Test fun missingRecordingKeepsThePicture() {
        val event = Event("a", "cam1", "Chat", now - 60, now - 50, true, "a.jpg")
        val controller = Robolectric.buildActivity(
            ClipActivity::class.java, ClipActivity.intent(app, app.client()!!, event, "Caméra 1")
        ).setup().visible()
        val screen = controller.get()
        waitFor("enregistrement indisponible") { "indisponible" in screen.text(R.id.status) }
        assertEquals(View.VISIBLE, screen.findViewById<View>(R.id.image).visibility)
        assertFalse(screen.isFinishing)
        screen.capture("lecture")
        controller.close()
    }

    private fun openGrid() = Robolectric.buildActivity(GridActivity::class.java).setup().visible().also { it.windowFocusChanged(true) }

    @Test fun liveAlertOpensItsCamera() {
        val controller = openGrid()
        val screen = controller.get()
        waitFor("première lecture") { paths.any { "limit=10" in it && "cameras=" in it } }
        settle()
        newAlerts = 1
        waitFor("bandeau", stepMs = 100) { screen.findViewById<View>(R.id.label) != null }
        assertEquals("Personne", screen.text(R.id.label))
        screen.capture("alerte")
        screen.press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertNotNull("les flèches laissent le bandeau", screen.findViewById<View>(R.id.label))
        shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        screen.press(KeyEvent.KEYCODE_DPAD_CENTER)
        val opened = shadowOf(screen).nextStartedActivity
        assertEquals("cam3", opened.getStringExtra(PlayerActivity.EXTRA_CAMERA))
        assertNull(screen.findViewById<View>(R.id.label))
        controller.close()
    }

    private fun alertReads() = paths.count { "limit=10" in it && "cameras=" in it }

    /** La prochaine lecture trouve une alerte de la caméra 3, sans que personne n'ait touché la télécommande depuis un moment. */
    private fun alertWhileWatching(alerts: Int = 1) {
        waitFor("première lecture") { alertReads() > 0 }
        shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofSeconds(6))
        settle()
        newAlerts = alerts
    }

    @Test fun anAlertOpensItsCameraForAWhile() {
        app.alertOpenSeconds = 15
        val controller = openGrid()
        val grid = controller.get()
        alertWhileWatching()
        var opened: Intent? = null
        waitFor("la caméra", stepMs = 100) { shadowOf(grid).nextStartedActivity?.also { opened = it } != null }
        assertNull("pas de bandeau en plus", grid.findViewById<View>(R.id.label))
        assertEquals("cam3", opened!!.getStringExtra(PlayerActivity.EXTRA_CAMERA))
        controller.pause()

        fun visit() = Robolectric.buildActivity(PlayerActivity::class.java, opened).setup().visible().also { it.windowFocusChanged(true) }
        val visit = visit()
        assertEquals("Cam3", visit.get().text(R.id.name))
        assertTrue(visit.get().text(R.id.status), "Alerte : Personne" in visit.get().text(R.id.status))
        visit.get().capture("alerte-ouverte")
        shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofSeconds(13))
        assertFalse(visit.get().isFinishing)
        shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofSeconds(3))
        assertTrue("retour à la mosaïque", visit.get().isFinishing)
        visit.close()

        // Le volume ne compte pas, mais une flèche ou OK garde la caméra.
        val kept = visit()
        kept.get().press(KeyEvent.KEYCODE_VOLUME_UP)
        assertTrue("Alerte" in kept.get().text(R.id.status))
        kept.get().press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertFalse("Alerte" in kept.get().text(R.id.status))
        shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofSeconds(60))
        assertFalse(kept.get().isFinishing)
        assertEquals("Cam3", kept.get().text(R.id.name))
        kept.close()
        controller.close()
    }

    @Test fun anAlertInFullScreenGivesTheCameraBack() {
        app.alertOpenSeconds = 15
        val controller = openCamera("cam1")
        val screen = controller.get()
        alertWhileWatching()
        waitFor("la caméra de l'alerte", stepMs = 100) { screen.text(R.id.name) == "Caméra 3" }
        // Une autre alerte de la même caméra la garde plus longtemps, sans bandeau.
        shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofSeconds(9))
        newAlerts = 2
        val before = alertReads()
        waitFor("la deuxième alerte", stepMs = 100) { alertReads() > before }
        settle()
        assertNull(screen.findViewById<View>(R.id.label))
        shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofSeconds(8))
        assertEquals("Caméra 3", screen.text(R.id.name))
        shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofSeconds(8))
        assertEquals("Caméra 1", screen.text(R.id.name))
        assertFalse(screen.isFinishing)

        // Retour n'attend pas la fin.
        newAlerts = 3
        waitFor("la troisième alerte", stepMs = 100) { screen.text(R.id.name) == "Caméra 3" }
        screen.press(KeyEvent.KEYCODE_BACK)
        assertEquals("Caméra 1", screen.text(R.id.name))
        assertFalse(screen.isFinishing)
        screen.press(KeyEvent.KEYCODE_BACK)
        assertTrue(screen.isFinishing)
        controller.close()
    }

    @Test fun anAlertDoesNotTakeTheScreenFromSomeoneUsingIt() {
        app.alertOpenSeconds = 15
        // La télécommande vient de servir.
        val controller = openGrid()
        val grid = controller.get()
        alertWhileWatching()
        waitFor("bandeau", stepMs = 100) {
            grid.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT))
            grid.findViewById<View>(R.id.label) != null
        }
        assertNull(shadowOf(grid).nextStartedActivity)
        controller.close()
        // Les options d'une caméra sont ouvertes.
        newAlerts = 0
        app.alerts.reset()
        paths.clear()
        val camera = openCamera("cam1")
        camera.get().press(KeyEvent.KEYCODE_DPAD_CENTER)
        alertWhileWatching()
        waitFor("bandeau", stepMs = 100) { camera.get().findViewById<View>(R.id.label) != null }
        assertEquals("Cam1", camera.get().text(R.id.name))
        camera.close()
    }

    @Test fun systemStatus() {
        fun stats(rate: Int) = """{"cameras":{${(1..12).joinToString(",") { "\"cam$it\":{\"camera_fps\":${if (it in 2..3) rate else 5}}" }}},
            "detectors":{"coral":{"inference_speed":8.4}},"cpu_usages":{"frigate.full_system":{"cpu":"23.4","mem":"41.0"}},
            "gpu_usages":{"intel-vaapi":{"gpu":"7.0%","mem":"-%"}},"service":{"uptime":277200,"version":"0.17.2-3f1d2aa",
            "storage":{"/media/frigate/recordings":{"total":1907729.0,"used":1430796.0,"free":476933.0}}}}"""
        stats = stats(0)
        val controller = Robolectric.buildActivity(StatusActivity::class.java).setup().visible().also { it.windowFocusChanged(true) }
        val screen = controller.get()
        val cameras = screen.findViewById<android.view.ViewGroup>(R.id.cameras)
        fun state(i: Int) = cameras.getChildAt(i).findViewById<TextView>(R.id.value).text.toString()
        waitFor("12 caméras") { cameras.childCount == 12 }
        assertEquals("2 caméras hors ligne : Cam2, Cam3", screen.text(R.id.summary))
        assertEquals(listOf("5 images/s", "Hors ligne"), listOf(state(0), state(1)))
        val figures = screen.findViewById<android.view.ViewGroup>(R.id.figures)
        val values = (0 until figures.childCount).map { figures.getChildAt(it).findViewById<TextView>(R.id.value).text.toString().replace(Regex("[\u00a0\u202f]"), " ") }
        assertEquals(listOf("466 Go libres sur 1,8 To", "23 %", "41 %", "7 %", "8 ms", "3 j 5 h", "0.17.2-3f1d2aa"), values)
        screen.capture("etat")

        screen.press(KeyEvent.KEYCODE_DPAD_DOWN)
        assertEquals(1, cameras.indexOfChild(cameras.focusedChild))
        stats = stats(6)
        waitFor("tout remarche", stepMs = 200) { screen.text(R.id.summary) == "Toutes les caméras fonctionnent" }
        assertEquals("la télécommande garde sa place", 1, cameras.indexOfChild(cameras.focusedChild))
        screen.press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals("cam2", shadowOf(screen).nextStartedActivity.getStringExtra(PlayerActivity.EXTRA_CAMERA))
        stats = null
        waitFor("l'erreur", stepMs = 200) { screen.text(R.id.summary) == "Frigate n'a pas donné son état." }
        assertEquals(12, cameras.childCount)
        controller.close()
    }

    @Test fun tourIsNotInterruptedByAlerts() {
        app.alertOpenSeconds = 15
        app.tourSeconds = 300
        val controller = openCamera("cam1")
        val screen = controller.get()
        fun reads() = paths.count { "limit=10" in it && "cameras=" in it }
        fun toggleTour() = screen.press(
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER
        )
        waitFor("première lecture") { reads() > 0 }
        settle()
        toggleTour()
        assertTrue("Ronde" in screen.text(R.id.status))
        newAlerts = 1
        val before = reads()
        waitFor("trois lectures pendant la ronde", stepMs = 100) { reads() >= before + 3 }
        settle()
        assertNull("pas de bandeau pendant la ronde", screen.findViewById<View>(R.id.label))
        toggleTour()
        waitFor("lecture après la ronde", stepMs = 100) { reads() >= before + 5 }
        settle()
        assertNull("l'alerte passée n'est pas annoncée après coup", screen.findViewById<View>(R.id.label))
        app.alertOpenSeconds = 0
        newAlerts = 2
        waitFor("bandeau de retour", stepMs = 100) { screen.findViewById<View>(R.id.label) != null }
        controller.close()
    }

    /** Play Protect bloque l'installation d'un APK téléchargé qui déclare l'un de ces accès. */
    @Test fun nothingThatPlayProtectBlocks() {
        val flags = PackageManager.GET_PERMISSIONS or PackageManager.GET_SERVICES
        val info = app.packageManager.getPackageInfo(app.packageName, flags)
        val asked = info.requestedPermissions.orEmpty().toList() + info.services.orEmpty().mapNotNull { it.permission }
        assertTrue("$asked", "android.permission.INTERNET" in asked)
        val blocked = listOf("SMS", "ACCESSIBILITY", "NOTIFICATION_LISTENER")
        assertEquals(emptyList<String>(), asked.filter { name -> blocked.any { it in name } })
    }

    @Test fun settings() {
        Robolectric.buildActivity(SettingsActivity::class.java).setup().visible().also { it.windowFocusChanged(true) }.use {
            it.get().capture("reglages")
            it.get().press(KeyEvent.KEYCODE_DPAD_CENTER)
            assertEquals(AlertSettingsActivity::class.java.name, shadowOf(it.get()).nextStartedActivity.component!!.className)
        }
        val settings = Robolectric.buildActivity(AlertSettingsActivity::class.java).setup().visible().also { it.windowFocusChanged(true) }
        settings.get().capture("reglages-alertes")
        settings.get().press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(AlertMode.OFF, app.alertMode)
        settings.close()

        val choice = Robolectric.buildActivity(CameraChoiceActivity::class.java).setup().visible().also { it.windowFocusChanged(true) }
        settle()
        choice.get().press(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_DOWN)
        choice.get().press(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_DPAD_UP)
        settle()
        choice.get().capture("cameras")
        choice.get().press(KeyEvent.KEYCODE_DPAD_CENTER)
        choice.close()
        assertEquals(listOf("cam3", "cam2"), app.cameras.map { it.id })
    }

    @Test fun camerasAreSorted() {
        app.allCameras = (1..12).map { Camera("cam$it", "Caméra $it", 0, emptyList()) }
        val controller = Robolectric.buildActivity(CameraChoiceActivity::class.java).setup().visible().also { it.windowFocusChanged(true) }
        val screen = controller.get()
        settle()
        fun focused() = screen.window.decorView.findFocus()?.findViewById<TextView>(R.id.title)?.text
        fun order() = app.cameras.map { it.id.removePrefix("cam").toInt() }
        screen.press(KeyEvent.KEYCODE_DPAD_CENTER)
        repeat(20) {
            screen.press(KeyEvent.KEYCODE_DPAD_DOWN)
            settle()
            assertEquals("la caméra déplacée garde la sélection", "Caméra 1", focused())
        }
        assertEquals((2..12) + 1, order())
        screen.onBackPressedDispatcher.onBackPressed()
        settle()
        assertFalse("retour pose la caméra sans quitter", screen.isFinishing)
        screen.press(KeyEvent.KEYCODE_DPAD_UP)
        settle()
        assertEquals("posée, elle ne bouge plus", (2..12) + 1, order())
        assertEquals("Caméra 12", focused())
        screen.press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals((2..11) + 1, order())
        screen.press(KeyEvent.KEYCODE_DPAD_LEFT)
        assertEquals((2..12) + 1, order())
        controller.close()
    }

    @Test fun camerasPutFirstStayFirst() {
        app.getSharedPreferences("settings", 0).edit().putStringSet("cameras_first", setOf("cam9", "cam3")).commit()
        app.allCameras = (1..9).map { Camera("cam$it", "Caméra $it", 0, emptyList()) }
        assertEquals(listOf("cam3", "cam9", "cam1"), app.cameras.take(3).map { it.id })
    }

    @Test fun eightCamerasFitOnOneScreen() {
        app.allCameras = (1..8).map { Camera("cam$it", "Caméra $it", 0, emptyList()) }
        app.multiCount = 9
        val controller = Robolectric.buildActivity(MultiActivity::class.java).setup().visible().also { it.windowFocusChanged(true) }
        val screen = controller.get()
        settle()
        screen.capture("multi-9")
        fun name() = screen.window.decorView.findFocus()!!.contentDescription
        assertEquals("une seule page", View.GONE, screen.findViewById<View>(R.id.page).visibility)
        screen.press(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_DOWN)
        assertEquals("Caméra 6", name())
        screen.press(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_DOWN)
        assertEquals("Caméra 8", name())
        controller.close()

        app.allCameras = (1..14).map { Camera("cam$it", "Caméra $it", 0, emptyList()) }
        app.multiCount = 6
        val pages = Robolectric.buildActivity(MultiActivity::class.java).setup().visible().also { it.windowFocusChanged(true) }
        settle()
        fun focused() = pages.get().window.decorView.findFocus()!!.contentDescription
        pages.get().press(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals("même ligne, page suivante", "Caméra 10", focused())
        pages.get().press(KeyEvent.KEYCODE_DPAD_LEFT)
        assertEquals("Caméra 6", focused())
        pages.close()
    }

    @Test fun languageIsChosen() {
        fun choose(controller: org.robolectric.android.controller.ActivityController<SettingsActivity>, choice: Int) {
            val rows = controller.get().findViewById<android.view.ViewGroup>(R.id.list)
            (0 until rows.childCount).map(rows::getChildAt)
                .first { "Langu" in it.findViewById<TextView>(R.id.title).text }.also { it.requestFocus() }.performClick()
            shadowOf(lastDialog()).clickOnItem(choice)
            settle()
        }
        val grid = openGrid()
        waitFor("alertes") { "40 activités" in grid.get().text(R.id.activity) }
        val settings = Robolectric.buildActivity(SettingsActivity::class.java).setup().visible().also { it.windowFocusChanged(true) }
        assertEquals("Réglages", settings.get().text(R.id.title))
        choose(settings, 2)
        assertEquals("Settings", settings.get().text(R.id.title))
        assertEquals("Language · Langue", settings.get().window.decorView.findFocus()!!.findViewById<TextView>(R.id.title).text)
        settings.get().capture("reglages-anglais")

        // La mosaïque, restée ouverte derrière, change aussi en revenant.
        grid.pause().stop().start().resume()
        waitFor("mosaïque en anglais") { "40 activities in 2 days" in grid.get().text(R.id.activity) }
        val alerts = grid.get().list(R.id.alerts)
        waitFor("alertes en anglais") { alerts.childCount > 0 && "Person" in alerts.getChildAt(0).findViewById<TextView>(R.id.title).text }
        val time = alerts.getChildAt(0).findViewById<TextView>(R.id.time).text
        assertTrue("$time", time.startsWith("Today") || time.startsWith("Yesterday"))
        assertEquals("Frigate alerts", app.localized().getString(R.string.home_channel))
        grid.close()

        choose(settings, 0)
        assertEquals("celle de la télévision", "Réglages", settings.get().text(R.id.title))
        settings.close()
    }

    @Test @Config(qualifiers = "pt-w960dp-h540dp-land-television-xhdpi") fun otherLanguagesAreShownInEnglish() {
        val settings = Robolectric.buildActivity(SettingsActivity::class.java).setup().visible()
        assertEquals("Settings", settings.get().text(R.id.title))
        assertEquals(Language.ENGLISH, Language.current)
        settings.close()
    }

    /** Une phrase oubliée s'afficherait en anglais, et un `%1$s` oublié arrêterait l'application. */
    @Test fun everyTextIsTranslated() {
        val parts = Regex("%\\d\\\$[sd]|%%")
        val texts = R.string::class.java.fields.filter { it.name != "app_name" }.associate { it.name to it.getInt(null) }
        assertTrue(texts.size > 100)
        fun read(language: Language): Map<String, String> {
            app.language = language
            return texts.mapValues { app.localized().resources.getText(it.value).toString() }
        }
        val english = read(Language.ENGLISH)
        Language.entries.forEach { language ->
            val translated = read(language)
            assertEquals(language.code, translated["language_code"])
            assertEquals(language, Language.current)
            english.forEach { (name, text) ->
                assertEquals("$language $name", parts.findAll(text).map { it.value }.toSet(), parts.findAll(translated.getValue(name)).map { it.value }.toSet())
            }
            if (language != Language.ENGLISH) {
                assertTrue("$language", english.count { translated[it.key] == it.value } < 15)
            }
        }
    }

    private fun Activity.type(code: String) = press(*code.map { KeyEvent.KEYCODE_0 + it.digitToInt() }.toIntArray())
    private fun Activity.hidden() = findViewById<View>(android.R.id.content).alpha == 0f

    @Test fun pinIsAskedWhenTheAppOpens() {
        // Création : deux fois le même code, sinon on recommence.
        val creation = Robolectric.buildActivity(PinSettingActivity::class.java).setup().visible().also { it.windowFocusChanged(true) }
        creation.get().capture("pin-creation")
        creation.get().type("1234")
        creation.get().type("1243")
        assertNull(app.pin)
        assertTrue("différents" in creation.get().text(R.id.message))
        creation.get().type("1234")
        creation.get().type("1234")
        assertTrue(creation.get().isFinishing)
        assertFalse("pas redemandé juste après", app.locked)
        assertFalse("rien sur l'accueil", app.showsOnHome)
        creation.close()
        assertTrue("application quittée", app.locked)

        val grid = openGrid()
        assertTrue("aucune image avant le code", grid.get().hidden())
        assertEquals(LockActivity::class.java.name, shadowOf(grid.get()).nextStartedActivity.component!!.className)
        val lock = Robolectric.buildActivity(LockActivity::class.java).setup().visible().also { it.windowFocusChanged(true) }
        grid.pause().stop()
        lock.get().capture("pin")
        // Au clavier de l'écran : 5, puis la télécommande.
        lock.get().press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals("● ○ ○ ○", lock.get().text(R.id.digits))
        lock.get().type("555")
        assertEquals("Code incorrect", lock.get().text(R.id.message))
        assertTrue(app.locked)
        lock.get().press(KeyEvent.KEYCODE_BACK)
        assertFalse("retour ne découvre pas l'écran", lock.get().isFinishing)
        assertTrue(app.locked)
        lock.get().type("1234")
        assertTrue(lock.get().isFinishing)
        lock.pause()
        grid.start().resume()
        assertFalse(grid.get().hidden())
        lock.stop().destroy()
        assertFalse("l'application est toujours à l'écran", app.locked)

        // Passer d'un écran à l'autre, ou changer de langue, ne redemande rien.
        val settings = Robolectric.buildActivity(SettingsActivity::class.java).setup().visible().also { it.windowFocusChanged(true) }
        grid.pause().stop()
        app.language = Language.ENGLISH
        settings.recreate()
        assertFalse(app.locked)
        assertFalse(settings.get().hidden())
        settings.pause().stop()
        assertTrue("télévision éteinte ou retour à l'accueil", app.locked)
        settings.close()
        grid.close()
    }

    @Test fun wrongPinsMustWait() {
        app.pin = dev.philmos.frigatetotv.core.PinCode.of("1234")
        app.locked = true
        val lock = Robolectric.buildActivity(LockActivity::class.java).setup().visible().also { it.windowFocusChanged(true) }
        repeat(5) { lock.get().type("0000") }
        assertTrue(lock.get().text(R.id.message), "Réessayez dans" in lock.get().text(R.id.message))
        lock.get().type("1234")
        assertTrue("même le bon code attend", app.locked)
        waitFor("fin de l'attente", stepMs = 500) { lock.get().text(R.id.message).isEmpty() }
        lock.get().type("1234")
        assertFalse(app.locked)
        lock.close()

        val removal = Robolectric.buildActivity(PinSettingActivity::class.java, PinSettingActivity.intent(app, remove = true))
            .setup().visible().also { it.windowFocusChanged(true) }
        removal.get().type("1234")
        assertNull(app.pin)
        assertTrue(app.showsOnHome)
        removal.close()
    }

    @Test fun loginToAProtectedFrigate() {
        val open = server.dispatcher
        var sessions = 0
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when {
                request.path == "/api/login" -> {
                    val body = org.json.JSONObject(request.body.readUtf8())
                    if (body.getString("password") != "secret") MockResponse().setResponseCode(401)
                    else MockResponse().addHeader("Set-Cookie", "frigate_token=ok; Path=/").also { sessions++ }
                }
                request.getHeader("Cookie") != "frigate_token=ok" -> MockResponse().setResponseCode(401)
                else -> open.dispatch(request)
            }
        }
        app.allCameras = emptyList()
        val controller = Robolectric.buildActivity(SetupActivity::class.java).setup().visible().also { it.windowFocusChanged(true) }
        val screen = controller.get()
        fun connect() = screen.findViewById<View>(R.id.connect).performClick()
        connect()
        waitFor("connexion demandée") { "Saisissez votre nom" in screen.text(R.id.status) }
        screen.capture("connexion")
        screen.findViewById<TextView>(R.id.user).text = "tv"
        screen.findViewById<TextView>(R.id.password).text = "faux"
        connect()
        waitFor("refus") { "refusé" in screen.text(R.id.status) }
        assertNull("rien n'est retenu", app.account.credentials)
        screen.findViewById<TextView>(R.id.password).text = "secret"
        connect()
        waitFor("connecté") { screen.isFinishing }
        assertEquals(dev.philmos.frigatetotv.core.Credentials("tv", "secret"), app.account.credentials)
        controller.close()

        val before = sessions
        val grid = openGrid()
        waitFor("caméras et alertes") { grid.get().list(R.id.grid).childCount > 0 && grid.get().list(R.id.alerts).childCount > 0 }
        settle()
        assertEquals("la mosaïque ne se connecte qu'une fois", before + 1, sessions)
        grid.close()
        // La vidéo passe aussi par la connexion.
        val event = Event("a", "cam1", "Chat", now - 60, now - 50, true, "a.jpg")
        val clip = Robolectric.buildActivity(ClipActivity::class.java, ClipActivity.intent(app, app.client()!!, event, "Caméra 1")).setup().visible()
        waitFor("vidéo demandée avec la session") { paths.any { it.startsWith("/vod/cam1/") } }
        clip.close()
    }

    @Test fun updateIsOffered() {
        val controller = openGrid()
        val button = controller.get().findViewById<View>(R.id.update)
        waitFor("bouton de mise à jour") { button.visibility == View.VISIBLE }
        controller.close()
        val update = Robolectric.buildActivity(UpdateActivity::class.java).setup().visible()
        settle()
        assertEquals("Version 9.9 disponible", update.get().text(R.id.title))
        val screen = update.get()
        val changes = screen.text(R.id.notes)
        assertTrue(changes, changes.startsWith("9.9\nFirst change.\n\n9.8\n") && "9.1" in changes)
        assertFalse("déjà installée", "0.9" in changes)
        screen.capture("mise-a-jour")
        update.windowFocusChanged(true)
        screen.press(KeyEvent.KEYCODE_DPAD_DOWN)
        val scroll = screen.findViewById<View>(R.id.changes)
        assertTrue("bas mène aux nouveautés", scroll.hasFocus())
        repeat(30) { screen.press(KeyEvent.KEYCODE_DPAD_DOWN) }
        settle()
        assertFalse("tout se lit", scroll.canScrollVertically(1))
        repeat(30) { screen.press(KeyEvent.KEYCODE_DPAD_UP) }
        settle()
        assertTrue("haut revient au bouton", screen.findViewById<View>(R.id.install).hasFocus())
        update.close()

        // À jour, l'écran montre toutes les versions, sans rien proposer.
        app.updater.client = UpdateClient(FrigateClient.defaultHttp(), server.url("/current.json"), server.url("/tv.apk"))
        assertTrue(runBlocking { app.updater.check(force = true) })
        val latest = Robolectric.buildActivity(UpdateActivity::class.java).setup().visible()
        settle()
        assertEquals("Frigate TV est à jour", latest.get().text(R.id.title))
        assertEquals(View.GONE, latest.get().findViewById<View>(R.id.install).visibility)
        assertTrue(latest.get().text(R.id.notes).let { it.startsWith("9.0\nCurrent.") && "0.9" in it })
        latest.close()
    }

    @Test fun gridShowsCamerasReadByTheAlertWatch() {
        val list = app.client()!!.cameras()
        app.allCameras = emptyList()
        val controller = openGrid()
        app.allCameras = list
        waitFor("mosaïque") { controller.get().list(R.id.grid).childCount > 0 }
        controller.close()
    }

    @Test fun optionsOfACamera() {
        val controller = openCamera("cam1")
        val screen = controller.get()
        waitFor("événements") { screen.list(R.id.events).childCount > 0 }
        fun focus() = screen.window.decorView.findFocus()?.id
        screen.press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(R.id.action_replay, focus())
        screen.capture("options")
        screen.press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(ReplayActivity::class.java.name, shadowOf(screen).nextStartedActivity.component!!.className)
        screen.press(*IntArray(4) { KeyEvent.KEYCODE_DPAD_RIGHT }, KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(R.id.action_sound, focus())
        assertTrue(app.sound)
        assertEquals("Caméra 1", screen.text(R.id.name))
        screen.press(KeyEvent.KEYCODE_DPAD_DOWN)
        assertNotNull("bas mène aux événements", screen.list(R.id.events).focused())
        screen.press(KeyEvent.KEYCODE_DPAD_UP)
        assertTrue(screen.findViewById<View>(R.id.actions).hasFocus())
        screen.press(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals("Caméra 2", screen.text(R.id.name))
        controller.close()
    }

    /** Ouvre les commandes avec la télécommande, et rend les deux lignes et le message. */
    private fun Activity.openControls(): Triple<View, View, TextView> {
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        findViewById<View>(R.id.action_controls).requestFocus()
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        val message = ShadowAlertDialog.getLatestDialog().findViewById<TextView>(R.id.message)
        val rows = message.parent as android.view.ViewGroup
        return Triple(rows.getChildAt(0), rows.getChildAt(1), message)
    }

    private val View.state get() = findViewById<TextView>(R.id.value).text.toString()

    @Test fun detectionAndRecordingAreSwitched() {
        val controller = openCamera("cam1")
        val screen = controller.get()
        val (detection, recording, _) = screen.openControls()
        val dialog = ShadowAlertDialog.getLatestDialog()
        assertTrue(dialog.isShowing)
        assertTrue("la télécommande est sur la première ligne", detection.isFocused)
        assertEquals(listOf("En marche", "En marche"), listOf(detection.state, recording.state))
        detection.performClick()
        assertEquals("Demande à Frigate…", detection.state)
        recording.performClick()
        waitFor("la réponse") { detection.state == "À l'arrêt" }
        assertEquals("une commande à la fois", listOf("cam1/detect"), switchedOff.toList())
        assertTrue("Détection coupée" in screen.text(R.id.status))
        recording.performClick()
        waitFor("la réponse") { recording.state == "À l'arrêt" }
        assertTrue("Détection coupée · Enregistrement coupé" in screen.text(R.id.status))
        dialog.window!!.decorView.let { view ->
            System.getenv("CAPTURES")?.let { dir ->
                val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                view.draw(Canvas(bitmap))
                File(dir, "commandes.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
        }
        detection.performClick()
        waitFor("la réponse") { detection.state == "En marche" }
        assertEquals(listOf("cam1/recordings"), switchedOff.toList())
        dialog.dismiss()
        assertTrue("on retrouve les boutons", screen.findViewById<View>(R.id.action_controls).isFocused)
        screen.capture("commandes-fermees")
        controller.close()

        val grid = openGrid()
        waitFor("la mosaïque") { grid.get().list(R.id.grid).childCount > 2 }
        val tiles = grid.get().list(R.id.grid)
        assertEquals("Enregistrement coupé", tiles.getChildAt(0).findViewById<TextView>(R.id.switched_off).text)
        assertEquals("jamais enregistrée, donc rien de coupé", View.GONE, tiles.getChildAt(1).findViewById<View>(R.id.switched_off).visibility)
        assertEquals(View.GONE, tiles.getChildAt(2).findViewById<View>(R.id.switched_off).visibility)
        grid.get().capture("mosaique-coupee")
        grid.close()
    }

    @Test fun aMomentIsMarked() {
        val controller = openCamera("cam1")
        val screen = controller.get()
        fun mark() {
            screen.press(KeyEvent.KEYCODE_DPAD_CENTER)
            screen.findViewById<View>(R.id.action_mark).requestFocus()
            screen.press(KeyEvent.KEYCODE_DPAD_CENTER)
        }
        mark()
        waitFor("la réponse") { screen.text(R.id.status) == "Moment marqué : 60 secondes, à retrouver dans les alertes" }
        assertEquals(listOf("POST /api/events/cam1/marked_moment/create"), asked.toList())
        screen.capture("marquer")
        refuses = true
        screen.press(KeyEvent.KEYCODE_DPAD_CENTER)
        waitFor("le refus") { screen.text(R.id.status).startsWith("Frigate n'a pas pu marquer") }
        asked.clear()
        screen.press(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_RIGHT)
        assertTrue("la réponse reste à sa caméra", "Frigate" !in screen.text(R.id.status))
        mark()
        waitFor("sans enregistrement") { screen.text(R.id.status).startsWith("Enregistrement à l'arrêt") }
        assertEquals(0, asked.size)
        controller.close()
    }

    @Test fun frigateIsRestartedAfterAConfirmation() {
        fun stats(uptime: Int) = """{"cameras":{${(1..12).joinToString(",") { "\"cam$it\":{\"camera_fps\":5}" }}},"service":{"uptime":$uptime}}"""
        stats = stats(277_200)
        val controller = Robolectric.buildActivity(StatusActivity::class.java).setup().visible().also { it.windowFocusChanged(true) }
        val screen = controller.get()
        val cameras = screen.findViewById<android.view.ViewGroup>(R.id.cameras)
        val restart = screen.findViewById<View>(R.id.restart)
        waitFor("12 caméras") { cameras.childCount == 12 }
        assertTrue("la première caméra, et non le bouton", cameras.getChildAt(0).isFocused)
        screen.press(KeyEvent.KEYCODE_DPAD_UP)
        assertTrue(restart.isFocused)
        screen.capture("etat-bouton")
        fun confirm(button: Int) {
            restart.performClick()
            val dialog = ShadowAlertDialog.getLatestDialog() as android.app.AlertDialog
            assertTrue("annuler d'abord", dialog.getButton(android.app.AlertDialog.BUTTON_NEGATIVE).isFocused)
            dialog.getButton(button).performClick()
            settle()
        }
        confirm(android.app.AlertDialog.BUTTON_NEGATIVE)
        assertEquals(0, asked.size)

        refuses = true
        confirm(android.app.AlertDialog.BUTTON_POSITIVE)
        waitFor("le refus") { screen.text(R.id.summary).startsWith("Frigate n'a pas accepté") }
        refuses = false
        asked.clear()
        confirm(android.app.AlertDialog.BUTTON_POSITIVE)
        waitFor("la demande") { screen.text(R.id.summary).startsWith("Frigate redémarre") }
        assertEquals(listOf("POST /api/restart"), asked.toList())
        // Il répond encore un instant, puis s'arrête.
        fun watched() = paths.count { it == "/api/stats" }
        fun afterRead() = watched().let { before -> waitFor("une lecture", stepMs = 200) { watched() > before + 1 } }
        afterRead()
        assertTrue(screen.text(R.id.summary).startsWith("Frigate redémarre"))
        stats = null
        afterRead()
        assertTrue("ce n'est pas une panne", screen.text(R.id.summary).startsWith("Frigate redémarre"))
        stats = stats(1)
        waitFor("le retour", stepMs = 200) { screen.text(R.id.summary) == "Toutes les caméras fonctionnent" }
        controller.close()
    }

    @Test fun aRefusedSwitchKeepsItsState() {
        refuses = true
        val controller = openCamera("cam2")
        val (detection, recording, message) = controller.get().openControls()
        waitFor("l'état lu dans Frigate") { recording.state == "À l'arrêt" }
        recording.performClick()
        assertTrue(message.text.startsWith("L'enregistrement de cette caméra n'est pas activé"))
        assertEquals(0, paths.count { it == "/ws" })
        detection.performClick()
        // Frigate ne répond pas : il faut laisser passer tout le délai.
        repeat(6) { if (!message.text.startsWith("Frigate n'a pas")) { Thread.sleep(1800); settle() } }
        assertTrue(message.text.startsWith("Frigate n'a pas confirmé"))
        assertEquals("En marche", detection.state)
        controller.pause().stop()
        assertFalse("les commandes se ferment avec l'écran", ShadowAlertDialog.getLatestDialog().isShowing)
        controller.close()
    }

    @Test fun everyButtonOfACameraFitsInEveryLanguage() {
        app.allCameras = listOf(Camera("cam1", "Caméra 1", 0, listOf("Principal", "Secondaire").map { LiveStream(it, it) }), Camera("cam2", "Caméra 2", 0, emptyList()))
        val cut = Language.entries.mapNotNull { language ->
            app.language = language
            val controller = openCamera("cam1")
            val screen = controller.get()
            settle()
            screen.press(KeyEvent.KEYCODE_DPAD_CENTER)
            // La ronde allonge encore son bouton.
            screen.findViewById<View>(R.id.action_tour).performClick()
            screen.press(KeyEvent.KEYCODE_DPAD_CENTER)
            val last = screen.findViewById<TextView>(R.id.action_controls)
            val row = last.parent as android.view.ViewGroup
            val room = (row.parent as View).let { it.width - it.paddingLeft - it.paddingRight }
            screen.capture("options-${language.code}")
            screen.press(*IntArray(6) { KeyEvent.KEYCODE_DPAD_RIGHT })
            val problem = "$language ${last.right} $room".takeIf {
                !last.isFocused || last.right > room || (0 until row.childCount).any { (row.getChildAt(it) as TextView).lineCount != 1 }
            }
            controller.close()
            problem
        }
        assertEquals(emptyList<String>(), cut)
    }

    @Test fun replayGoesBackAndCrossesGaps() {
        val camera = app.cameras[0]
        val controller = Robolectric.buildActivity(ReplayActivity::class.java, ReplayActivity.intent(app, camera)).setup().visible()
        val screen = controller.get()
        fun lastVod() = paths.lastOrNull { it.startsWith("/vod/cam1/") }
        waitFor("premier enregistrement") { lastVod() != null }
        waitFor("absence de vidéo signalée", stepMs = 100) { "indisponible" in screen.text(R.id.status) }
        screen.press(KeyEvent.KEYCODE_DPAD_LEFT)
        assertTrue(screen.text(R.id.status), "il y a 1 min" in screen.text(R.id.status))
        val before = lastVod()
        // Maintenue, la touche traverse l'interruption et retrouve l'enregistrement d'avant.
        repeat(38) { screen.dispatchKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, it)) }
        waitFor("tranche plus ancienne", stepMs = 100) { lastVod() != before }
        val end = lastVod()!!.substringAfter("/end/").substringBefore("/").toDouble()
        assertEquals("fin avant l'interruption", now - 10_800, end, 15.0)
        controller.close()
    }

    @Test fun zoomInTheLiveView() {
        val controller = openCamera("cam1")
        val screen = controller.get()
        val image = screen.findViewById<View>(R.id.image)
        screen.press(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(View.GONE, screen.findViewById<View>(R.id.info).visibility)
        assertEquals(2f, image.scaleX)
        screen.press(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP)
        assertEquals("bord droit", -960f, image.translationX)
        assertEquals(270f, image.translationY)
        assertEquals("Caméra 1", screen.text(R.id.name))
        screen.press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(3f, image.scaleX)
        screen.capture("zoom")
        screen.press(KeyEvent.KEYCODE_BACK)
        assertEquals(1f, image.scaleX)
        assertEquals(0f, image.translationX)
        assertFalse(screen.isFinishing)
        screen.press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals("Caméra 2", screen.text(R.id.name))
        controller.close()
    }

    private fun Activity.holdOk() {
        repeat(5) { dispatchKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, it)) }
        dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER))
        settle()
    }

    private fun lastDialog() = org.robolectric.shadows.ShadowDialog.getLatestDialog() as android.app.AlertDialog

    @Test fun holdingOkOpensTheReplayOptions() {
        val controller = Robolectric.buildActivity(ReplayActivity::class.java, ReplayActivity.intent(app, app.cameras[0])).setup().visible()
        controller.windowFocusChanged(true)
        val screen = controller.get()
        val video = screen.findViewById<View>(R.id.video)
        fun paused() = "❚❚" in screen.text(R.id.status)
        fun focus() = screen.window.decorView.findFocus()?.id
        settle()
        screen.press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertTrue("appui court", paused())
        screen.holdOk()
        assertTrue("reste en pause", paused())
        assertEquals(R.id.option_speed, focus())
        screen.press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals("Vitesse × 2", screen.text(R.id.option_speed))
        assertTrue(paused() && "× 2" in screen.text(R.id.status))
        screen.capture("options-revoir")
        screen.press(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals("Vitesse × ½", screen.text(R.id.option_speed))
        screen.press(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER)
        shadowOf(lastDialog()).clickOnItem(lastDialog().listView.count - 2)
        waitFor("vidéo gardée") { "Frigate garde" in screen.text(R.id.status) }
        val (from, to) = Regex("start/([\\d.]+)/end/([\\d.]+)").find(kept.single())!!.destructured
        assertTrue("5 minutes, sans dépasser le présent", to.toDouble() - from.toDouble() in 150.0..301.0)
        assertTrue(kept.single(), "POST /api/export/cam1/" in kept.single() && "Caméra 1 · " in kept.single())
        screen.holdOk()
        screen.press(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(3840, video.layoutParams.width)
        assertEquals(View.GONE, screen.findViewById<View>(R.id.info).visibility)
        screen.press(KeyEvent.KEYCODE_BACK)
        assertEquals(1920, video.layoutParams.width)
        screen.holdOk()
        screen.press(KeyEvent.KEYCODE_BACK)
        assertEquals(View.GONE, screen.findViewById<View>(R.id.options).visibility)
        assertFalse(screen.isFinishing)
        controller.close()
    }

    @Test fun anEventCanBeKeptAndSeenAgain() {
        val event = Event("a", "cam1", "Chat", now - 60, now - 50, true, "a.jpg")
        val clip = Robolectric.buildActivity(ClipActivity::class.java, ClipActivity.intent(app, app.client()!!, event, "Caméra 1"))
            .setup().visible().also { it.windowFocusChanged(true) }
        clip.get().holdOk()
        clip.get().capture("options-alerte")
        clip.get().press(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER)
        waitFor("vidéo gardée") { "Frigate garde" in clip.get().text(R.id.status) }
        assertTrue(kept.single(), "Caméra 1 · Chat · " in kept.single())
        clip.close()

        val controller = Robolectric.buildActivity(EventsActivity::class.java).setup().visible().also { it.windowFocusChanged(true) }
        val screen = controller.get()
        screen.findViewById<View>(R.id.filter_kind).performClick()
        shadowOf(lastDialog()).clickOnItem(3)
        waitFor("vidéo") { screen.list(R.id.events).childCount == 1 }
        assertEquals(View.GONE, screen.findViewById<View>(R.id.filter_object).visibility)
        screen.capture("videos-gardees")
        screen.list(R.id.events).getChildAt(0).performClick()
        val opened = shadowOf(screen).nextStartedActivity
        assertTrue(opened.getStringExtra("clip")!!.endsWith("/exports/cam1_a.mp4"))
        val again = Robolectric.buildActivity(ClipActivity::class.java, opened).setup().visible()
        assertEquals("déjà gardée", View.GONE, again.get().findViewById<View>(R.id.option_keep).visibility)
        again.close()
        controller.close()
    }

    @Test fun camerasTakeTurns() {
        app.tourSeconds = 10
        val controller = openCamera("cam2")
        val screen = controller.get()
        fun wait(seconds: Long) = repeat(seconds.toInt()) { shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofSeconds(1)) }
        wait(12)
        assertEquals("sans ronde, rien ne bouge", "Caméra 2", screen.text(R.id.name))
        screen.press(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER)
        assertTrue("Ronde" in screen.text(R.id.status))
        wait(11)
        assertEquals("Caméra 3", screen.text(R.id.name))
        wait(10)
        assertEquals("Caméra 1", screen.text(R.id.name))
        screen.press(KeyEvent.KEYCODE_DPAD_CENTER)
        screen.capture("ronde")
        wait(30)
        assertEquals("les options suspendent la ronde", "Caméra 1", screen.text(R.id.name))
        screen.press(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER)
        wait(30)
        assertEquals("ronde arrêtée", "Caméra 1", screen.text(R.id.name))
        controller.close()
    }

    @Test fun startScreen() {
        fun opened(start: String?, known: Boolean = true): Intent? {
            app.start = start
            if (!known) app.allCameras = emptyList()
            val controller = Robolectric.buildActivity(GridActivity::class.java).setup()
            if (!known) waitFor("caméras") { app.allCameras.isNotEmpty() }
            settle()
            val next = shadowOf(controller.get()).nextStartedActivity
            assertNull("une seule fois", shadowOf(controller.get()).nextStartedActivity)
            controller.close()
            return next
        }
        assertNull(opened(null))
        assertEquals(MultiActivity::class.java.name, opened(App.START_MULTI)!!.component!!.className)
        assertTrue(opened(App.START_TOUR)!!.getBooleanExtra(PlayerActivity.EXTRA_TOUR, false))
        assertEquals("cam3", opened(App.START_CAMERA + "cam3", known = false)!!.getStringExtra(PlayerActivity.EXTRA_CAMERA))
        assertNull("caméra retirée", opened(App.START_CAMERA + "partie"))
        app.start = App.START_TOUR
        val event = Event("r", "cam2", "Chat", now - 60, now - 50, true, "a.webp")
        val alert = Robolectric.buildActivity(GridActivity::class.java, GridActivity.alertIntent(app, event, "Caméra 2")).setup()
        assertEquals(ClipActivity::class.java.name, shadowOf(alert.get()).nextStartedActivity.component!!.className)
        assertNull("une alerte passe avant", shadowOf(alert.get()).nextStartedActivity)
        alert.close()
    }

    @Test fun replayJumpsBetweenAlerts() {
        val controller = Robolectric.buildActivity(ReplayActivity::class.java, ReplayActivity.intent(app, app.cameras[0])).setup().visible()
        val screen = controller.get()
        val day = screen.findViewById<DayView>(R.id.day)
        waitFor("alertes du jour") { day.activities.isNotEmpty() }
        screen.press(KeyEvent.KEYCODE_DPAD_DOWN)
        waitFor("alerte précédente") { Math.abs(day.time - (now - 103)) < 1 }
        screen.press(KeyEvent.KEYCODE_DPAD_DOWN)
        // Il y a 7 h 30 : selon l'heure du test, elle est du jour affiché ou demandée à Frigate.
        waitFor("celle d'avant") { Math.abs(day.time - (now - 27_103)) < 1 }
        waitFor("sa journée") { day.activityAt(now - 27_095) != null }
        screen.capture("differe")
        screen.press(KeyEvent.KEYCODE_DPAD_UP)
        waitFor("alerte suivante") { Math.abs(day.time - (now - 103)) < 1 }
        screen.press(KeyEvent.KEYCODE_DPAD_UP)
        waitFor("rien après") { "Aucune alerte plus récente" in screen.text(R.id.status) }
        controller.close()
    }

    @Test fun aPreviewFollowsTheArrowsInReplay() {
        previews = 600
        val controller = Robolectric.buildActivity(ReplayActivity::class.java, ReplayActivity.intent(app, app.cameras[0])).setup().visible()
        val screen = controller.get()
        val preview = screen.findViewById<View>(R.id.preview)
        val timeline = screen.findViewById<TimelineView>(R.id.timeline)
        waitFor("mouvement") { timeline.motion.size > 200 && timeline.activities.any { it.isAlert } }
        assertEquals(View.GONE, preview.visibility)

        slowMs = 1500
        screen.press(KeyEvent.KEYCODE_DPAD_LEFT)
        waitFor("aperçu de l'heure en cours") { preview.visibility == View.VISIBLE }
        assertTrue(paths.last { "thumbnail" in it }.startsWith("/api/preview/preview_cam1-"))
        screen.capture("apercu")
        waitFor("la vidéo remplace l'aperçu", stepMs = 100) { preview.visibility == View.GONE }

        // Une heure plus tôt, l'image vient d'une vidéo.
        slowMs = 3000
        repeat(25) { screen.dispatchKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, it)) }
        waitFor("vidéo d'aperçu") { paths.any { it == "/clips/previews/cam1/a.mp4" } }
        assertEquals(TimelineView.HOUR_S, timeline.span, 0.0)
        repeat(2) { screen.dispatchKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, 45 + it)) }
        assertEquals("plus large quand on va vite", 4 * 3600.0, timeline.span, 0.0)
        assertEquals("une seule lecture de la vidéo", 1, paths.count { it == "/clips/previews/cam1/a.mp4" })
        controller.close()
    }

    @Test fun replayWorksWithoutPreviews() {
        val controller = Robolectric.buildActivity(ReplayActivity::class.java, ReplayActivity.intent(app, app.cameras[0])).setup().visible()
        val screen = controller.get()
        slowMs = 500
        repeat(4) { screen.press(KeyEvent.KEYCODE_DPAD_LEFT) }
        waitFor("aperçus demandés") { paths.any { it.endsWith("/frames") } }
        assertEquals(View.GONE, screen.findViewById<View>(R.id.preview).visibility)
        assertEquals("absents, ils ne sont pas redemandés à chaque touche", 1, paths.count { it.startsWith("/api/preview/") && it.endsWith("/frames") })
        assertTrue(screen.text(R.id.status), "il y a 2 min" in screen.text(R.id.status))
        controller.close()
    }

    @Test fun alertsCanBeHiddenFromTheGrid() {
        val controller = openGrid()
        val screen = controller.get()
        val alerts = screen.list(R.id.alerts)
        val button = screen.findViewById<TextView>(R.id.toggle_alerts)
        waitFor("alertes") { alerts.childCount > 0 }
        alerts.getChildAt(0).requestFocus()
        button.requestFocus()
        assertEquals("Masquer les alertes", button.text.toString())
        screen.press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(View.GONE, alerts.visibility)
        assertEquals("Afficher les alertes", button.text.toString())
        assertTrue("le bouton garde la télécommande", button.isFocused)
        screen.press(KeyEvent.KEYCODE_DPAD_RIGHT)
        screen.capture("mosaique-sans-alertes")
        assertNotNull("la bande n'est plus là : droite mène aux caméras", screen.list(R.id.grid).focused())
        controller.close()

        val again = openGrid()
        waitFor("alertes lues") { again.get().list(R.id.alerts).adapter!!.itemCount == 10 }
        assertEquals("choix gardé", View.GONE, again.get().list(R.id.alerts).visibility)
        again.get().findViewById<View>(R.id.toggle_alerts).performClick()
        assertEquals(View.VISIBLE, again.get().list(R.id.alerts).visibility)
        again.close()
    }

    @Test fun openingAnAlertMarksItSeen() {
        val controller = openGrid()
        val alerts = controller.get().list(R.id.alerts)
        fun unseen() = (0 until alerts.childCount).count { alerts.getChildAt(it).findViewById<View>(R.id.unseen).visibility == View.VISIBLE }
        waitFor("3 nouvelles") { unseen() == 3 }
        alerts.getChildAt(0).performClick()
        val clip = Robolectric.buildActivity(ClipActivity::class.java, shadowOf(controller.get()).nextStartedActivity).setup()
        waitFor("marquée dans Frigate") { seen.toList() == listOf("r0") }
        clip.close()
        controller.pause().stop().start().resume()
        waitFor("2 nouvelles") { unseen() == 2 && "(2 nouvelles)" in controller.get().text(R.id.activity) }
        controller.close()
    }

    @Test fun unseenAlertsAreWatchedInARow() {
        val grid = openGrid()
        val button = grid.get().findViewById<TextView>(R.id.summary)
        waitFor("bouton") { button.visibility == View.VISIBLE }
        assertEquals("3 nouvelles alertes", button.text.toString())
        grid.get().capture("mosaique-resume")
        button.requestFocus()
        grid.get().press(KeyEvent.KEYCODE_DPAD_CENTER)
        var opened: Intent? = null
        waitFor("lecture") { shadowOf(grid.get()).nextStartedActivity?.also { opened = it } != null }
        grid.pause().stop()

        val clip = Robolectric.buildActivity(ClipActivity::class.java, opened).setup().visible().also { it.windowFocusChanged(true) }
        val screen = clip.get()
        fun place() = screen.text(R.id.status).substringBefore("   ")
        assertEquals("1 / 3", place())
        waitFor("la plus ancienne d'abord") { seen.toList() == listOf("r6") }
        screen.capture("resume")
        screen.press(KeyEvent.KEYCODE_DPAD_UP)
        assertEquals("2 / 3", place())
        waitFor("la suivante est vue") { seen.toList() == listOf("r6", "r3") }
        screen.press(KeyEvent.KEYCODE_DPAD_DOWN)
        assertEquals("1 / 3", place())
        screen.press(KeyEvent.KEYCODE_DPAD_DOWN)
        assertEquals("la première recommence", "1 / 3", place())
        screen.press(KeyEvent.KEYCODE_DPAD_UP)

        // La fin d'une vidéo, qui n'est pas lue ici, mène à la suivante.
        ClipActivity::class.java.getDeclaredMethod("open", Int::class.java).apply { isAccessible = true }.invoke(screen, 2)
        assertEquals("3 / 3", place())
        waitFor("toutes vues") { seen.toSet() == setOf("r0", "r3", "r6") }
        clip.recreate()
        assertEquals("place gardée", "3 / 3", clip.get().text(R.id.status).substringBefore("   "))
        clip.get().press(KeyEvent.KEYCODE_DPAD_UP)
        assertTrue("fin de la suite", clip.get().isFinishing)
        clip.close()

        grid.start().resume()
        button.requestFocus()
        waitFor("plus rien à voir") { button.visibility == View.GONE }
        assertTrue("la télécommande reste dans le menu", grid.get().findViewById<View>(R.id.open_events).isFocused)
        grid.close()
    }

    @Test fun theMenuOpensOnTheLeft() {
        app.allCameras = emptyList()
        val controller = openGrid()
        val screen = controller.get()
        val grid = screen.list(R.id.grid)
        val menu = screen.findViewById<View>(R.id.menu)
        fun focus() = screen.window.decorView.findFocus()?.id
        assertFalse("replié pendant le chargement", menu.hasFocus())
        waitFor("tout le menu") { grid.focused() == 0 && MENU.all { screen.findViewById<View>(it).visibility == View.VISIBLE } }
        settle()
        val closed = menu.width
        val tile = grid.getChildAt(0).width
        screen.press(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT)
        val camera = grid.focused()!!
        screen.press(KeyEvent.KEYCODE_DPAD_LEFT)
        assertEquals("d'abord la caméra de gauche", camera - 1, grid.focused())
        screen.press(KeyEvent.KEYCODE_DPAD_LEFT)
        assertEquals(R.id.summary, focus())
        assertTrue("ouvert", menu.width > closed * 2)
        assertEquals("les caméras ne bougent pas", tile, grid.getChildAt(0).width)
        screen.press(KeyEvent.KEYCODE_DPAD_LEFT)
        assertEquals(R.id.summary, focus())

        // Toutes les entrées, dans l'ordre, puis on revient à la première.
        val order = MENU.map { focus().also { screen.press(KeyEvent.KEYCODE_DPAD_DOWN) } }
        assertEquals(MENU, order)
        assertEquals(R.id.summary, focus())
        screen.press(KeyEvent.KEYCODE_DPAD_UP)
        assertEquals("haut mène tout de suite aux réglages", R.id.settings, focus())

        screen.press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals("retour à la même caméra", camera - 1, grid.focused())
        assertEquals("replié", closed, menu.width)
        screen.press(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_BACK)
        assertEquals(camera - 1, grid.focused())
        assertFalse("retour ne quitte que le menu", screen.isFinishing)

        // Chaque entrée ouvre son écran, et le menu est replié au retour.
        val opens = mapOf(
            R.id.open_events to EventsActivity::class, R.id.open_day to DaySummaryActivity::class, R.id.multi to MultiActivity::class,
            R.id.tour to PlayerActivity::class, R.id.update to UpdateActivity::class, R.id.open_status to StatusActivity::class,
            R.id.settings to SettingsActivity::class,
        )
        for ((id, activity) in opens) {
            screen.press(KeyEvent.KEYCODE_DPAD_LEFT, *IntArray(MENU.indexOf(id)) { KeyEvent.KEYCODE_DPAD_DOWN }, KeyEvent.KEYCODE_DPAD_CENTER)
            val opened = shadowOf(screen).nextStartedActivity
            assertEquals(activity.java.name, opened.component!!.className)
            assertEquals(id == R.id.tour, opened.getBooleanExtra(PlayerActivity.EXTRA_TOUR, false))
            assertEquals(closed, menu.width)
            assertEquals(camera - 1, grid.focused())
        }

        // Depuis la bande des alertes aussi, et on y revient.
        while (screen.list(R.id.alerts).focused() == null) screen.press(KeyEvent.KEYCODE_DPAD_UP)
        repeat(12) { if (!menu.hasFocus()) screen.press(KeyEvent.KEYCODE_DPAD_LEFT) }
        assertTrue(menu.hasFocus())
        screen.press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals(0, screen.list(R.id.alerts).focused())
        // Tout en bas, le menu ne s'ouvre pas non plus.
        repeat(12) { screen.press(KeyEvent.KEYCODE_DPAD_DOWN) }
        assertNotNull(grid.focused())
        controller.close()
    }

    @Test fun nineCamerasFitUnderHiddenAlerts() {
        app.alertsInGrid = false
        app.allCameras = (1..9).map { Camera("cam$it", "Caméra $it", 0, emptyList()) }
        val controller = Robolectric.buildActivity(GridActivity::class.java).create().start().visible()
        val grid = controller.get().list(R.id.grid)
        grid.measure(View.MeasureSpec.makeMeasureSpec(grid.width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(grid.height, View.MeasureSpec.EXACTLY))
        val last = grid.findViewHolderForAdapterPosition(8)
        assertNotNull(last)
        assertTrue("la troisième ligne est entière", last!!.itemView.bottom <= grid.height)
        controller.close()
    }

    @Test fun everyButtonOfTheGridFitsInEveryLanguage() {
        val cut = Language.entries.mapNotNull { language ->
            app.language = language
            val grid = openGrid()
            val screen = grid.get()
            val buttons = MENU.map { screen.findViewById<TextView>(it) }
            waitFor("tous les boutons") { buttons.all { it.visibility == View.VISIBLE } }
            settle()
            buttons.first().requestFocus()
            settle()
            screen.capture("menu-${language.code}")
            val menu = screen.findViewById<View>(R.id.menu)
            val header = listOf<TextView>(screen.findViewById(R.id.title), screen.findViewById(R.id.activity))
            val problems = buttons.filter {
                it.bottom > menu.height || it.layout.getLineWidth(0) > it.width - it.compoundPaddingLeft - it.compoundPaddingRight + 1
            }.map { it.text } + header.filter { it.layout.getEllipsisCount(0) > 0 }.map { it.text }
            grid.close()
            if (problems.isEmpty()) null else "$language $problems"
        }
        assertEquals(emptyList<String>(), cut)
    }

    @Test fun aMissingVideoDoesNotStopTheRow() {
        val events = listOf("a", "b").map { Event(it, "cam1", "Chat", now - 60, now - 50, true, "$it.jpg") }
        val clip = Robolectric.buildActivity(ClipActivity::class.java, ClipActivity.intent(app, app.client()!!, events) { "Caméra 1" })
            .setup().visible()
        waitFor("première vidéo indisponible") { "indisponible" in clip.get().text(R.id.status) }
        assertTrue(clip.get().text(R.id.status).startsWith("1 / 2"))
        // L'image reste quelques secondes, puis la suivante arrive et l'écran se ferme après elle.
        val end = System.nanoTime() + 20_000_000_000
        while (!clip.get().isFinishing && System.nanoTime() < end) settle()
        assertTrue(clip.get().isFinishing)
        assertTrue(clip.get().text(R.id.status).startsWith("2 / 2"))
        clip.close()
    }

    @Test fun eventsAreFiltered() {
        app.allCameras = (1..3).map { Camera("cam$it", "Caméra $it", 0, emptyList(), listOf("person", "car")) }
        val controller = Robolectric.buildActivity(EventsActivity::class.java).setup().visible().also { it.windowFocusChanged(true) }
        val screen = controller.get()
        fun choose(button: Int, choice: Int) {
            screen.findViewById<View>(button).performClick()
            val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog() as android.app.AlertDialog
            shadowOf(dialog).clickOnItem(choice)
            settle()
        }
        fun last(path: String) = paths.last { it.startsWith(path) }
        waitFor("événements") { screen.list(R.id.events).childCount > 0 }
        assertEquals(R.id.filter_kind, screen.window.decorView.findFocus()!!.id)
        screen.press(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_DOWN)
        assertNotNull("bas mène aux événements", screen.list(R.id.events).focused())
        choose(R.id.filter_camera, 3)
        choose(R.id.filter_object, 1)
        choose(R.id.filter_day, 2)
        val asked = last("/api/events?")
        assertTrue(asked, "cameras=cam3&" in asked && "labels=person" in asked && "after=" in asked && "before=" in asked)
        assertEquals("Personne", screen.text(R.id.filter_object))
        assertEquals("Hier", screen.text(R.id.filter_day))
        screen.capture("evenements-filtres")
        choose(R.id.filter_camera, 0)
        choose(R.id.filter_object, 0)
        choose(R.id.filter_day, 0)
        choose(R.id.filter_kind, 2)
        waitFor("3 alertes non vues") { screen.list(R.id.events).adapter!!.itemCount == 3 }
        assertTrue("reviewed=0" in last("/api/review?"))
        screen.capture("alertes-non-vues")
        screen.findViewById<View>(R.id.mark_seen).performClick()
        (org.robolectric.shadows.ShadowDialog.getLatestDialog() as android.app.AlertDialog).getButton(-1).performClick()
        waitFor("tout est vu") { screen.text(R.id.message).startsWith("Rien") }
        assertEquals(setOf("r0", "r3", "r6"), seen.toSet())
        assertEquals(View.GONE, screen.findViewById<View>(R.id.mark_seen).visibility)
        controller.close()
    }

    @Test fun daySummary() {
        app.allCameras = (1..8).map { Camera("cam$it", "Caméra $it", 0, emptyList()) }
        val yesterday = dev.philmos.frigatetotv.core.Day.ago(1)
        fun alert(camera: Int, hour: Int, minute: Int, label: String) =
            """{"id":"cam$camera-$hour-$minute","camera":"cam$camera","start_time":${yesterday.start + hour * 3600 + minute * 60},
                "end_time":${yesterday.start + hour * 3600 + minute * 60 + 20},"severity":"alert","has_been_reviewed":true,
                "thumb_path":"/media/frigate/clips/review/thumb-$camera-$hour-$minute.webp","data":{"objects":["$label"]}}"""
        val controller = Robolectric.buildActivity(DaySummaryActivity::class.java).setup().visible().also { it.windowFocusChanged(true) }
        val screen = controller.get()
        val rows = screen.list(R.id.rows)
        val pictures = screen.list(R.id.events)
        waitFor("aucune alerte aujourd'hui") { screen.text(R.id.message).startsWith("Aucune") }
        assertEquals("Aujourd'hui", screen.text(R.id.day))

        dayAlerts = listOf(
            alert(8, 23, 10, "person"), alert(1, 18, 40, "car"), alert(1, 18, 5, "person"), alert(1, 18, 2, "person"), alert(3, 18, 0, "cat"),
            alert(1, 7, 30, "person"),
        ).joinToString(",", "[", "]")
        screen.findViewById<View>(R.id.day).performClick()
        shadowOf(org.robolectric.shadows.ShadowDialog.getLatestDialog() as android.app.AlertDialog).clickOnItem(1)
        waitFor("le tableau") { rows.focused() == 0 }
        assertEquals("Hier", screen.text(R.id.day))
        assertEquals("Personne 4 · Chat 1 · Voiture 1", screen.text(R.id.objects))
        assertEquals("Toutes les caméras · 6 alertes", screen.text(R.id.message))
        assertEquals("les 8 caméras tiennent à l'écran", 9, rows.childCount)
        assertTrue(rows.getChildAt(8).bottom <= rows.height)

        screen.press(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals("Toutes les caméras · 18 h · 4 alertes", screen.text(R.id.message))
        screen.press(KeyEvent.KEYCODE_DPAD_DOWN)
        assertEquals("Caméra 1 · 4 alertes", screen.text(R.id.message))
        screen.press(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals("Caméra 1 · 18 h · 3 alertes", screen.text(R.id.message))
        screen.capture("resume-heure")

        screen.press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(0, pictures.focused())
        screen.capture("resume-images")
        screen.press(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER)
        val clip = shadowOf(screen).nextStartedActivity
        assertEquals("Caméra 1 · Personne", clip.getStringExtra("title"))
        assertTrue(clip.getStringExtra("clip")!!.contains("/vod/cam1/start/${(yesterday.start + 18 * 3600 + 5 * 60 - 5).toLong()}"))
        // Le retour de la lecture relit la journée sans perdre la place.
        controller.pause().stop().start().resume()
        settle()
        assertEquals(1, pictures.focused())
        assertEquals("Caméra 1 · 18 h · 3 alertes", screen.text(R.id.message))

        screen.press(KeyEvent.KEYCODE_BACK)
        assertEquals("retour mène au tableau", 1, rows.focused())
        assertEquals("Caméra 1 · 18 h · 3 alertes", screen.text(R.id.message))
        screen.press(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_LEFT)
        assertEquals("Caméra 1 · 4 alertes", screen.text(R.id.message))

        // Rien à ouvrir sur une caméra sans alerte ; bas quitte la dernière ligne vers ses images.
        screen.press(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals("Caméra 2 · 0 alerte", screen.text(R.id.message))
        assertEquals(2, rows.focused())
        screen.press(*IntArray(6) { KeyEvent.KEYCODE_DPAD_DOWN })
        assertEquals(8, rows.focused())
        screen.press(KeyEvent.KEYCODE_DPAD_DOWN)
        assertEquals(0, pictures.focused())
        screen.press(KeyEvent.KEYCODE_DPAD_UP)
        assertEquals(8, rows.focused())
        screen.press(*IntArray(9) { KeyEvent.KEYCODE_DPAD_UP })
        assertEquals(R.id.day, screen.window.decorView.findFocus()!!.id)
        screen.press(KeyEvent.KEYCODE_DPAD_DOWN)
        assertEquals(0, rows.focused())
        screen.press(KeyEvent.KEYCODE_BACK)
        assertTrue(screen.isFinishing)
        controller.close()
    }

    @Test fun theDaySummaryFitsInEveryLanguage() {
        dayAlerts = """[{"id":"a","camera":"cam1","start_time":${dev.philmos.frigatetotv.core.Day.ago(0).start + 1},"end_time":null,
            "severity":"alert","thumb_path":"/a.webp","data":{"objects":["person"]}}]"""
        val cut = Language.entries.flatMap { language ->
            app.language = language
            val controller = Robolectric.buildActivity(DaySummaryActivity::class.java).setup().visible().also { it.windowFocusChanged(true) }
            val screen = controller.get()
            waitFor("le tableau") { screen.list(R.id.rows).focused() == 0 }
            val help = mutableListOf(screen.findViewById<TextView>(R.id.help), screen.findViewById(R.id.message),
                screen.list(R.id.rows).getChildAt(0).findViewById(R.id.title))
            val problems = help.filter { it.text.isEmpty() || it.lineCount > 1 || it.layout.getEllipsisCount(0) > 0 }.map { "$language ${it.text}" }
            controller.close()
            problems
        }
        assertEquals(emptyList<String>(), cut)
    }

    @Test fun daySummaryOpensFromTheEvents() {
        val controller = Robolectric.buildActivity(EventsActivity::class.java).setup().visible().also { it.windowFocusChanged(true) }
        val screen = controller.get()
        waitFor("événements") { screen.list(R.id.events).childCount > 0 }
        screen.press(KeyEvent.KEYCODE_DPAD_UP)
        assertEquals(R.id.open_day, screen.window.decorView.findFocus()!!.id)
        screen.press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(DaySummaryActivity::class.java.name, shadowOf(screen).nextStartedActivity.component!!.className)
        controller.close()
    }

    @Test fun multiView() {
        app.allCameras = (1..6).map { Camera("cam$it", "Caméra $it", 0, emptyList()) }
        val controller = Robolectric.buildActivity(MultiActivity::class.java).setup().visible().also { it.windowFocusChanged(true) }
        val screen = controller.get()
        settle()
        screen.capture("multi")
        fun name() = screen.window.decorView.findFocus()!!.contentDescription
        assertEquals("Caméra 1", name())
        screen.press(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals("Caméra 4", name())
        screen.press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals("page suivante", "Caméra 6", name())
        screen.press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals("cam6", shadowOf(screen).nextStartedActivity.getStringExtra(PlayerActivity.EXTRA_CAMERA))
        controller.close()
    }

    @Test fun alertFromTheHomeScreen() {
        val event = Event("r", "cam2", "Chat", now - 60, now - 50, true, "clips/review/a.webp")
        val controller = Robolectric.buildActivity(GridActivity::class.java, GridActivity.alertIntent(app, event, "Caméra 2")).setup()
        val clip = shadowOf(controller.get()).nextStartedActivity
        assertEquals("Caméra 2 · Chat", clip.getStringExtra("title"))
        assertTrue(clip.getStringExtra("clip")!!.contains("/vod/cam2/start/"))
        controller.close()
    }

    /** La fin d'une vidéo, qui n'est pas lue ici. */
    private fun ended(replay: ReplayActivity) {
        val listener = ReplayActivity::class.java.getDeclaredField("listener").apply { isAccessible = true }
        (listener.get(replay) as Player.Listener).onPlaybackStateChanged(Player.STATE_ENDED)
    }

    private fun openReplay(): Pair<org.robolectric.android.controller.ActivityController<ReplayActivity>, ReplayActivity> {
        val controller = Robolectric.buildActivity(ReplayActivity::class.java, ReplayActivity.intent(app, app.cameras[0])).setup().visible()
        val timeline = ReplayActivity::class.java.getDeclaredField("timeline").apply { isAccessible = true }
        waitFor("enregistrement") { timeline.get(controller.get()) != null }
        return controller to controller.get()
    }

    @Test fun replayReturnsToLiveAfterTheLastRecording() {
        // Une caméra qui n'enregistre que les mouvements : le dernier date de dix minutes.
        lastRecordingAgo = 600
        val (controller, screen) = openReplay()
        waitFor("dernier enregistrement") { "il y a 10 min" in screen.text(R.id.status) }
        ended(screen)
        waitFor("retour au direct") { screen.isFinishing }
        controller.close()

        val (again, other) = openReplay()
        other.press(KeyEvent.KEYCODE_DPAD_RIGHT)
        waitFor("retour au direct avec la touche droite") { other.isFinishing }
        again.close()
    }

    @Test fun replayContinuesAfterALongGap() {
        val (controller, screen) = openReplay()
        // Avant l'interruption d'une heure, il y a deux heures.
        repeat(38) { screen.dispatchKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, it)) }
        fun end() = paths.lastOrNull { it.startsWith("/vod/cam1/") }?.substringAfter("/end/")?.substringBefore("/")?.toDouble() ?: now
        waitFor("tranche d'avant l'interruption", stepMs = 100) { end() < now - 10_000 }
        ended(screen)
        waitFor("tranche d'après l'interruption", stepMs = 100) { end() > now - 7200 }
        assertFalse(screen.isFinishing)
        controller.close()
    }

    @Test fun aRequestLeftBehindIsNotAFailure() {
        slowMs = 400
        val camera = openCamera("cam1")
        settle()
        camera.get().dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT))
        val messages = HashSet<String>()
        waitFor("réponse") { messages += camera.get().text(R.id.events_message); messages.any { it.startsWith("Aucun") } }
        assertEquals(setOf("Chargement des événements…", "Aucun événement enregistré pour cette caméra."), messages)
        camera.close()
    }

    @Test fun anAlertLeftRunningOnTheHomeScreenKeepsItsEnd() {
        val alert = Event("r0", "cam1", "Personne", now - 100, null, true, "", isAlert = true)
        val controller = Robolectric.buildActivity(GridActivity::class.java, GridActivity.alertIntent(app, alert, "Caméra 1")).setup().visible()
        var opened: Intent? = null
        waitFor("vidéo de l'alerte") { shadowOf(controller.get()).nextStartedActivity?.also { opened = it } != null }
        val end = opened!!.getStringExtra("clip")!!.substringAfter("/end/").substringBefore("/").toDouble()
        assertEquals("fin de l'alerte, avec sa marge", now - 75, end, 0.1)
        controller.close()
    }

    @Test fun aVideoEndedBehindTheOptionsClosesWithThem() {
        val event = Event("a", "cam1", "Chat", now - 60, now - 50, true, "a.jpg")
        val clip = Robolectric.buildActivity(ClipActivity::class.java, ClipActivity.intent(app, app.client()!!, event, "Caméra 1"))
            .setup().visible().also { it.windowFocusChanged(true) }
        val screen = clip.get()
        screen.holdOk()
        // Un lecteur arrivé à la fin, puisque la vidéo n'est pas décodée ici.
        val field = ClipActivity::class.java.getDeclaredField("player").apply { isAccessible = true }
        (field.get(screen) as ExoPlayer).release()
        field.set(screen, java.lang.reflect.Proxy.newProxyInstance(javaClass.classLoader, arrayOf(ExoPlayer::class.java)) { _, method, _ ->
            when (method.returnType) {
                Int::class.java -> Player.STATE_ENDED
                Long::class.java -> 10_000L
                Boolean::class.java -> false
                else -> null
            }
        })
        settle()
        assertFalse("les options restent", screen.isFinishing)
        screen.press(KeyEvent.KEYCODE_BACK)
        assertTrue(screen.isFinishing)
        clip.close()
    }
}
