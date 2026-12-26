package dev.philmos.frigatetotv

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.KeyEvent
import android.view.View
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import androidx.test.platform.app.InstrumentationRegistry
import dev.philmos.frigatetotv.core.Camera
import dev.philmos.frigatetotv.core.Event
import dev.philmos.frigatetotv.core.FrigateClient
import dev.philmos.frigatetotv.core.RemoteKey
import dev.philmos.frigatetotv.core.UpdateClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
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
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Duration
import java.util.concurrent.ConcurrentLinkedQueue

/** Parcourt les écrans touche par touche, face à un faux Frigate. La vidéo elle-même n'est pas décodée ici. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [31], qualifiers = "fr-w960dp-h540dp-land-television-xhdpi")
class RemoteControlTest {
    private val server = MockWebServer()
    private val paths = ConcurrentLinkedQueue<String>()
    private val app get() = RuntimeEnvironment.getApplication() as App
    @Volatile private var newAlert = false
    private val now = System.currentTimeMillis() / 1000.0

    private fun event(camera: String, i: Int) =
        """{"id":"$camera-$i","camera":"$camera","label":"${listOf("person", "car", "cat")[i % 3]}","sub_label":null,
            "start_time":${now - 60 - i * 5000},"end_time":${if (i == 0) null else now - 48 - i * 5000},"has_clip":${i != 2}}"""

    private fun review(i: Int) =
        """{"id":"r$i","camera":"cam${if (i < 0) 3 else i % 12 + 1}","start_time":${now - 100 - i * 9000},"end_time":${now - 80 - i * 9000},
            "severity":"${if (i < 0 || i % 3 == 0) "alert" else "detection"}","thumb_path":"/media/frigate/clips/review/thumb-r$i.webp",
            "data":{"objects":["${if (i < 0 || i % 2 == 0) "person" else "car"}"]}}"""

    @Before fun start() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val url = request.requestUrl!!
                paths += request.path!!
                val path = url.encodedPath
                return when {
                    path == "/version.json" ->
                        MockResponse().setBody("""{"versionCode":99,"versionName":"9.9","notes":"Une nouveauté."}""")
                    path == "/api/config" -> MockResponse().setBody(
                        (1..12).joinToString(",", "{\"cameras\":{", "}}") { "\"cam$it\":{\"ui\":{\"order\":$it},\"objects\":{\"track\":[\"person\",\"car\"]}}" })
                    path == "/api/events" -> {
                        val first = if (url.queryParameter("before") == null) 0 else 50
                        val camera = url.queryParameter("cameras")!!
                        val range = if (camera == "cam2") IntRange.EMPTY else first until if (first == 0) 50 else 60
                        MockResponse().setBody(range.joinToString(",", "[", "]") { event(camera, it) })
                    }
                    path == "/api/review" -> {
                        val alerts = url.queryParameter("severity") == "alert"
                        val all = (0 until 40).filter { !alerts || it % 3 == 0 }.take(if (alerts) 10 else 40)
                        val latest = if (newAlert) listOf(-1) else emptyList()
                        MockResponse().setBody((latest + all).joinToString(",", "[", "]", transform = ::review))
                    }
                    path.endsWith("/recordings") -> {
                        val from = url.queryParameter("after")!!.toDouble()
                        val to = url.queryParameter("before")!!.toDouble()
                        // Une interruption d'une heure, il y a deux heures.
                        val parts = generateSequence(now - 20) { it - 10 }.takeWhile { it > from }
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
        assertEquals("40 activités en 2 jours, dont 14 alertes", screen.text(R.id.activity))
        screen.press(KeyEvent.KEYCODE_DPAD_UP)
        assertNotNull("haut mène aux alertes", alerts.focused())
        screen.press(*IntArray(12) { KeyEvent.KEYCODE_DPAD_LEFT }, KeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals(1, alerts.focused())
        screen.capture("mosaique")
        screen.press(KeyEvent.KEYCODE_DPAD_CENTER)
        val clip = shadowOf(screen).nextStartedActivity
        assertTrue(clip.getStringExtra("clip")!!.contains("/vod/cam4/start/"))
        screen.press(KeyEvent.KEYCODE_DPAD_UP)
        assertTrue(screen.window.decorView.findFocus()!!.id in listOf(R.id.update, R.id.multi, R.id.settings))
        screen.press(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_DOWN)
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
        newAlert = true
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

    @Test fun remoteKeyOpensTheApp() {
        val service = Robolectric.setupService(RemoteService::class.java)
        fun send(key: Int, scan: Int = 0) = listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP).map {
            RemoteService::class.java.getDeclaredMethod("onKeyEvent", KeyEvent::class.java).apply { isAccessible = true }
                .invoke(service, KeyEvent(0, 0, it, key, 0, 0, 0, scan)) as Boolean
        }
        var learnt: RemoteKey? = null
        service.learn = { learnt = it }
        assertEquals("OK ne peut pas être pris", listOf(false, false), send(KeyEvent.KEYCODE_DPAD_CENTER))
        assertNull(learnt)
        assertEquals(listOf(true, true), send(KeyEvent.KEYCODE_UNKNOWN, 240))
        assertEquals(RemoteKey(0, 240), learnt)
        service.learn = null
        app.remoteKey = learnt
        assertEquals(listOf(false, false), send(KeyEvent.KEYCODE_UNKNOWN, 241))
        assertNull(shadowOf(app).nextStartedActivity)
        assertEquals(listOf(true, true), send(KeyEvent.KEYCODE_UNKNOWN, 240))
        assertEquals(GridActivity::class.java.name, shadowOf(app).nextStartedActivity.component!!.className)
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
        assertEquals(AlertMode.EVERYWHERE, app.alertMode)
        assertTrue("explique l'autorisation", org.robolectric.shadows.ShadowDialog.getLatestDialog().isShowing)
        settings.close()

        val choice = Robolectric.buildActivity(CameraChoiceActivity::class.java).setup().visible().also { it.windowFocusChanged(true) }
        settle()
        choice.get().press(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_DPAD_CENTER)
        choice.get().press(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_CENTER)
        choice.get().capture("cameras")
        choice.close()
        assertEquals(listOf("cam3", "cam2"), app.cameras.map { it.id })
    }

    @Test fun updateIsOffered() {
        val controller = openGrid()
        val button = controller.get().findViewById<View>(R.id.update)
        waitFor("bouton de mise à jour") { button.visibility == View.VISIBLE }
        controller.close()
        val update = Robolectric.buildActivity(UpdateActivity::class.java).setup().visible()
        settle()
        assertEquals("Version 9.9 disponible", update.get().text(R.id.title))
        update.get().capture("mise-a-jour")
        update.close()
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
        screen.press(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER)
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

    @Test fun replayGoesBackAndCrossesGaps() {
        val camera = app.cameras[0]
        val controller = Robolectric.buildActivity(ReplayActivity::class.java, ReplayActivity.intent(app, camera)).setup().visible()
        val screen = controller.get()
        fun lastVod() = paths.lastOrNull { it.startsWith("/vod/cam1/") }
        waitFor("premier enregistrement") { lastVod() != null }
        waitFor("absence de vidéo signalée", stepMs = 100) { "indisponible" in screen.text(R.id.status) }
        screen.press(KeyEvent.KEYCODE_DPAD_LEFT)
        assertTrue(screen.text(R.id.status), "il y a 1 min" in screen.text(R.id.status))
        screen.capture("differe")
        val before = lastVod()
        // Maintenue, la touche traverse l'interruption et retrouve l'enregistrement d'avant.
        repeat(38) { screen.dispatchKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, it)) }
        waitFor("tranche plus ancienne", stepMs = 100) { lastVod() != before }
        val end = lastVod()!!.substringAfter("/end/").substringBefore("/").toDouble()
        assertEquals("fin avant l'interruption", now - 10_800, end, 15.0)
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

    @Test fun miniWindowClosesWhenTheAppReturns() {
        val service = Robolectric.buildService(RemoteService::class.java).create().get()
        app.alerts.service = service
        service.openMini(app.client()!!, app.cameras[1])
        assertEquals("cam2", service.watchedCamera)
        val controller = openCamera("cam1")
        assertNull(service.watchedCamera)
        controller.close()
        app.alerts.service = null
    }

    @Test fun alertFromTheHomeScreen() {
        val event = Event("r", "cam2", "Chat", now - 60, now - 50, true, "clips/review/a.webp")
        val controller = Robolectric.buildActivity(GridActivity::class.java, GridActivity.alertIntent(app, event, "Caméra 2")).setup()
        val clip = shadowOf(controller.get()).nextStartedActivity
        assertEquals("Caméra 2 · Chat", clip.getStringExtra("title"))
        assertTrue(clip.getStringExtra("clip")!!.contains("/vod/cam2/start/"))
        controller.close()
    }
}
