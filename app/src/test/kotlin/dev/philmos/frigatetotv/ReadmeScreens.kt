package dev.philmos.frigatetotv

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.view.KeyEvent
import android.view.View
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import androidx.test.platform.app.InstrumentationRegistry
import dev.philmos.frigatetotv.core.Day
import dev.philmos.frigatetotv.core.EventParser
import dev.philmos.frigatetotv.core.FrigateClient
import dev.philmos.frigatetotv.core.UpdateClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration

private const val TV = "w960dp-h540dp-land-television-xhdpi"

@Config(qualifiers = "fr-$TV")
class FrenchReadmeScreens : ReadmeScreens(
    "fr", listOf("Entrée", "Allée", "Jardin", "Terrasse", "Garage", "Portail", "Rue", "Salon", "Atelier")
)

@Config(qualifiers = "en-$TV")
class EnglishReadmeScreens : ReadmeScreens(
    "en", listOf("Front door", "Driveway", "Garden", "Terrace", "Garage", "Gate", "Street", "Living room", "Workshop")
)

/**
 * Refait les captures du README avec les caméras fictives de `tools/demo_scenes.py`. Ne fait rien sans les
 * dossiers SCENES (images des caméras) et SCREENS (captures, dans un sous-dossier par langue).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [31])
abstract class ReadmeScreens(language: String, cameraNames: List<String>) {
    private val server = MockWebServer()
    private val app get() = RuntimeEnvironment.getApplication() as App
    private val scenes = System.getenv("SCENES")?.let(::File)
    private val screens = System.getenv("SCREENS")?.let { File(it, language) }
    private val now = System.currentTimeMillis() / 1000.0
    @Volatile private var visitor = false

    private val names =
        listOf("entree", "allee", "jardin", "terrasse", "garage", "portail", "rue", "salon", "atelier").zip(cameraNames).toMap()

    /** Ce que les caméras ont vu, du plus récent au plus ancien : le lieu, l'objet, et il y a combien de minutes. */
    private val seen = listOf(
        Triple("jardin", "cat", 4), Triple("entree", "package", 21), Triple("entree", "person", 23), Triple("allee", "car", 38),
        Triple("rue", "car", 52), Triple("salon", "dog", 75), Triple("jardin", "person", 96), Triple("garage", "car", 121),
        Triple("terrasse", "cat", 150), Triple("allee", "person", 188), Triple("jardin", "dog", 233), Triple("rue", "person", 290),
        Triple("atelier", "person", 340), Triple("entree", "person", 395), Triple("jardin", "cat", 470), Triple("portail", "car", 610),
        Triple("portail", "person", 655), Triple("terrasse", "person", 1130), Triple("garage", "person", 1300), Triple("salon", "person", 1420),
    )

    /** La journée d'hier, pour son résumé : le lieu, l'objet et l'heure. */
    private val busyDay = listOf(
        "entree person" to listOf(8.1, 8.4, 12.5, 12.6, 16.7, 18.2, 18.3, 18.6, 18.9, 20.1), "entree package" to listOf(11.2),
        "allee car" to listOf(7.7, 8.5, 12.3, 18.1, 18.4, 21.3), "allee person" to listOf(7.6, 18.5),
        "jardin cat" to listOf(2.3, 5.8, 6.1, 14.2, 22.4, 22.7), "jardin dog" to listOf(9.3, 15.1, 15.4), "jardin person" to listOf(15.2, 16.1),
        "terrasse person" to listOf(13.1, 13.5, 19.8), "terrasse cat" to listOf(5.5),
        "garage car" to listOf(7.6, 18.4), "portail person" to listOf(8.0, 10.4, 18.1, 18.2), "portail car" to listOf(7.7, 18.4),
        "rue car" to listOf(0.2, 7.1, 7.4, 7.9, 8.2, 8.6, 8.8, 12.1, 13.9, 17.2, 17.5, 17.7, 17.9, 18.0, 18.5, 23.1),
        "rue person" to listOf(8.3, 17.4), "salon dog" to listOf(10.2, 14.6),
    ).flatMap { (what, hours) -> hours.map { Triple(what.substringBefore(' '), what.substringAfter(' '), it) } }

    private fun event(i: Int): String {
        val (camera, label, minutes) = seen[i]
        val start = now - minutes * 60
        return """{"id":"$camera-$label-$i","camera":"$camera","label":"$label","sub_label":null,"start_time":$start,
            "end_time":${start + 14 + i * 7 % 40},"has_clip":true}"""
    }

    private fun review(camera: String, label: String, start: Double, i: Int) =
        """{"id":"r$i","camera":"$camera","start_time":$start,"end_time":${start + 14 + i * 7 % 40},"severity":"alert",
            "thumb_path":"/media/frigate/clips/review/thumb-$camera-$label-$i.webp","has_been_reviewed":${i > 2},"data":{"objects":["$label"]}}"""

    @Before fun start() {
        assumeTrue(scenes != null && screens != null)
        screens!!.mkdirs()
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val url = request.requestUrl!!
                val path = url.encodedPath
                val cameras = url.queryParameter("cameras")?.split(",") ?: names.keys.toList()
                val before = url.queryParameter("before")?.toDouble() ?: now
                val after = url.queryParameter("after")?.toDouble() ?: 0.0
                fun shown(i: Int) = seen[i].first in cameras && now - seen[i].third * 60 in after..before
                return when {
                    path == "/version.json" -> MockResponse().setResponseCode(404)
                    path == "/api/config" -> MockResponse().setBody(
                        names.entries.withIndex().joinToString(",", "{\"cameras\":{", "}}") { (i, it) ->
                            """"${it.key}":{"friendly_name":"${it.value}","ui":{"order":$i},"objects":{"track":["person","car","cat","dog","package"]}}"""
                        })
                    path == "/api/stats" -> MockResponse().setBody(
                        names.keys.joinToString(",", "{\"cameras\":{", "},") { """"$it":{"camera_fps":${if (it == "atelier") 0 else 5}}""" } +
                            """"detectors":{"coral":{"inference_speed":8.4}},"cpu_usages":{"frigate.full_system":{"cpu":"23.4","mem":"41.0"}},
                                "gpu_usages":{"intel-vaapi":{"gpu":"7.0%"}},"service":{"uptime":1054800,"version":"0.18.4",
                                "storage":{"/media/frigate/recordings":{"total":1907729.0,"used":1430796.0,"free":476933.0}}}}""")
                    path == "/api/events" -> MockResponse().setBody(seen.indices.filter(::shown).joinToString(",", "[", "]", transform = ::event))
                    path == "/api/review" && url.queryParameter("severity") == "alert" && url.queryParameter("limit") == null ->
                        MockResponse().setBody(busyDay.withIndex().joinToString(",", "[", "]") { (i, it) ->
                            review(it.first, it.second, Day.ago(1).start + it.third * 3600, i + 10)
                        })
                    path == "/api/review" -> {
                        val found = seen.indices.filter(::shown).take(url.queryParameter("limit")?.toInt() ?: seen.size)
                            .map { review(seen[it].first, seen[it].second, now - seen[it].third * 60, it) }
                        val latest = if (visitor) listOf(review("portail", "person", now - 5, -1)) else emptyList()
                        MockResponse().setBody((latest + found).joinToString(",", "[", "]"))
                    }
                    path == "/api/exports" -> MockResponse().setBody(
                        listOf(2, 7, 10, 15).joinToString(",", "[", "]") {
                            val (camera, label, minutes) = seen[it]
                            """{"id":"$it","camera":"$camera","name":"${names[camera]} · ${EventParser.objectName(label)}","date":${(now - minutes * 60).toLong()},
                                "in_progress":false,"video_path":"/media/frigate/exports/$it.mp4",
                                "thumb_path":"/media/frigate/clips/export/$camera-$label.webp"}"""
                        })
                    path == "/api/review/activity/motion" -> {
                        // Un peu de mouvement partout, et beaucoup autour de ce que la caméra a vu.
                        val moments = seen.filter { it.first in cameras }.map { now - it.third * 60 }
                        MockResponse().setBody(generateSequence(now) { it - 30 }.takeWhile { it > after }.filter { it < before }.toList().reversed()
                            .withIndex().joinToString(",", "[", "]") { (i, it) ->
                                val near = moments.minOfOrNull { seen -> Math.abs(it - seen) } ?: 1e9
                                """{"start_time":${it.toLong()},"motion":${(i * 37 % 23 + maxOf(0.0, 77 - near / 3)).toInt()},"camera":"${cameras[0]}"}"""
                            })
                    }
                    path.endsWith("/frames") -> MockResponse().setBody(
                        (0..240).joinToString(",", "[", "]") { "\"preview_entree-${now - 7200 + it * 30}.webp\"" })
                    path.endsWith("/thumbnail.webp") -> MockResponse().setBody(Buffer().write(File(scenes, "entree-person.jpg").readBytes()))
                    path.startsWith("/api/preview/") && !path.endsWith(".webp") -> MockResponse().setResponseCode(404)
                    path.endsWith("/recordings") -> MockResponse().setBody(
                        generateSequence(now - 20) { it - 10 }.takeWhile { it > after }.filter { it - 10 < before }.toList().reversed()
                            .joinToString(",", "[", "]") { """{"start_time":${it - 10},"end_time":$it}""" })
                    path.startsWith("/vod") || path.startsWith("/live") -> MockResponse().setResponseCode(404)
                    else -> MockResponse().setBody(Buffer().write(scene(path).readBytes()))
                }
            }
        }
        server.start()
        app.updater.client = UpdateClient(FrigateClient.defaultHttp(), server.url("/version.json"), server.url("/tv.apk"))
        app.address = server.url("/").toString()
        app.allCameras = app.client()!!.cameras()
    }

    @After fun stop() = server.shutdown()

    /** L'image d'un événement si le chemin nomme un objet, sinon celle de la caméra. */
    private fun scene(path: String): File {
        val camera = names.keys.first { it in path }
        val label = LABELS.find { "$camera-$it" in path } ?: NOW[camera]
        return File(scenes, if (label == null) "$camera.jpg" else "$camera-$label.jpg")
    }

    private fun settle() = repeat(40) {
        shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(10))
        Thread.sleep(10)
    }

    private fun waitFor(what: String, stepMs: Long = 20, condition: () -> Boolean) {
        repeat(200) {
            shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(stepMs))
            if (condition()) return
            Thread.sleep(10)
        }
        fail("Attendu : $what")
    }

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

    private fun Activity.list(id: Int) = findViewById<RecyclerView>(id)

    private fun <T : Activity> open(controller: ActivityController<T>): T {
        controller.setup().visible().windowFocusChanged(true)
        settle()
        return controller.get()
    }

    private inline fun <reified T : Activity> open(intent: Intent = Intent(app, T::class.java)): T =
        open(Robolectric.buildActivity(T::class.java, intent))

    /** [before] retouche l'écran juste avant la capture, car il se met à jour tout seul. */
    private fun Activity.capture(name: String, before: () -> Unit = {}) {
        settle()
        before()
        captureNow(name)
    }

    private fun Activity.captureNow(name: String) {
        val root = window.decorView
        val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        File(screens, "$name.jpg").outputStream().use {
            Bitmap.createScaledBitmap(bitmap, 1280, 720, true).compress(Bitmap.CompressFormat.JPEG, 88, it)
        }
    }

    /** La vidéo n'est pas décodée ici : la scène prend sa place, et l'état devient celui d'une lecture qui marche. */
    private fun Activity.playing(scene: String, message: Int, state: String?) {
        findViewById<View>(R.id.video).background = BitmapDrawable(resources, BitmapFactory.decodeFile(File(scenes, "$scene.jpg").path))
        val status = findViewById<TextView>(R.id.status)
        status.text = status.text.split(SEPARATOR).mapNotNull { if (it == getString(message)) state else it }.joinToString(SEPARATOR)
    }

    @Test fun grid() {
        app.allCameras = emptyList()
        val screen = open<GridActivity>()
        waitFor("alertes") { screen.list(R.id.alerts).childCount > 3 }
        settle()
        screen.capture("mosaique")
        screen.press(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_DOWN)
        screen.capture("menu")
        screen.press(KeyEvent.KEYCODE_DPAD_RIGHT)
        visitor = true
        waitFor("bandeau", stepMs = 100) { screen.findViewById<View>(R.id.label) != null }
        screen.capture("alerte")
    }

    @Test fun camera() {
        val screen = open<PlayerActivity>(Intent(app, PlayerActivity::class.java).putExtra(PlayerActivity.EXTRA_CAMERA, "jardin"))
        waitFor("événements") { screen.list(R.id.events).childCount > 2 }
        screen.press(KeyEvent.KEYCODE_DPAD_CENTER)
        screen.capture("camera") { screen.playing("jardin-cat", R.string.mode_no_stream, app.getString(R.string.mode_live)) }
    }

    @Test fun replay() {
        val screen = open<ReplayActivity>(ReplayActivity.intent(app, app.cameras.first { it.id == "entree" }))
        waitFor("frise") { screen.findViewById<DayView>(R.id.day).activities.isNotEmpty() }
        screen.press(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_MENU)
        screen.capture("revoir") { screen.playing("entree-person", R.string.clip_loading, null) }
    }

    @Test fun preview() {
        val screen = open<ReplayActivity>(ReplayActivity.intent(app, app.cameras.first { it.id == "entree" }))
        waitFor("frise") { screen.findViewById<TimelineView>(R.id.timeline).motion.isNotEmpty() }
        // Jusqu'au passage de la personne. La touche est encore enfoncée : rien n'est lu, et l'aperçu reste.
        repeat(45) { screen.dispatchKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, it % 15)) }
        val preview = screen.findViewById<View>(R.id.preview)
        val time = screen.findViewById<TextView>(R.id.preview_time)
        waitFor("aperçu", stepMs = 1) { preview.visibility == View.VISIBLE && time.text in screen.findViewById<TextView>(R.id.status).text }
        screen.playing("entree", R.string.clip_loading, screen.getString(R.string.clip_loading))
        screen.captureNow("frise")
    }

    @Test fun multiView() {
        app.multiCount = 9
        open<MultiActivity>().capture("multi-vue")
    }

    @Test fun events() {
        val screen = open<EventsActivity>()
        waitFor("événements") { screen.list(R.id.events).childCount > 5 }
        screen.press(KeyEvent.KEYCODE_DPAD_DOWN)
        screen.capture("evenements")
    }

    @Test fun day() {
        val screen = open<DaySummaryActivity>()
        // Hier, pour une journée entière quelle que soit l'heure.
        screen.findViewById<View>(R.id.day).performClick()
        shadowOf(org.robolectric.shadows.ShadowDialog.getLatestDialog() as android.app.AlertDialog).clickOnItem(1)
        waitFor("tableau") { screen.list(R.id.rows).hasFocus() }
        screen.press(KeyEvent.KEYCODE_DPAD_DOWN)
        screen.press(*IntArray(5) { KeyEvent.KEYCODE_DPAD_RIGHT })
        screen.capture("resume")
    }

    @Test fun status() {
        val screen = open<StatusActivity>()
        waitFor("caméras") { screen.findViewById<android.view.ViewGroup>(R.id.cameras).childCount == names.size }
        screen.capture("etat-systeme")
    }

    @Test fun pin() {
        val screen = open<LockActivity>()
        screen.press(KeyEvent.KEYCODE_2, KeyEvent.KEYCODE_0)
        screen.capture("code-pin")
    }

    @Test fun login() {
        val screen = open<SetupActivity>()
        screen.findViewById<TextView>(R.id.address).text = "192.168.1.10"
        screen.findViewById<TextView>(R.id.user).text = "salon"
        screen.findViewById<TextView>(R.id.password).text = "frigate-tv"
        screen.capture("connexion")
    }

    @Test fun settings() {
        val screen = open<CameraChoiceActivity>()
        screen.press(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT)
        screen.press(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_DPAD_UP)
        settle()
        screen.capture("cameras")
    }

    private companion object {
        const val SEPARATOR = "   ·   "
        val LABELS = listOf("person", "car", "cat", "dog", "package")
        /** Ce que les caméras montrent en direct. Les autres sont vides. */
        val NOW = mapOf("jardin" to "cat", "garage" to "car", "salon" to "dog", "portail" to "person")
    }
}
