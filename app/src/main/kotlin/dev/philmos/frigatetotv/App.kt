package dev.philmos.frigatetotv

import android.app.Activity as Screen
import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import dev.philmos.frigatetotv.core.AlertFilter
import dev.philmos.frigatetotv.core.Camera
import dev.philmos.frigatetotv.core.CameraChoice
import dev.philmos.frigatetotv.core.Credentials
import dev.philmos.frigatetotv.core.Event
import dev.philmos.frigatetotv.core.FrigateClient
import dev.philmos.frigatetotv.core.FrigateException
import dev.philmos.frigatetotv.core.GridColumns
import dev.philmos.frigatetotv.core.Language
import dev.philmos.frigatetotv.core.PinCode
import dev.philmos.frigatetotv.core.PinGuard
import dev.philmos.frigatetotv.core.ServerAddress
import dev.philmos.frigatetotv.core.UpdateClient
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import java.io.IOException

/** Réglages et état partagés entre les écrans. */
class App : Application() {
    private val prefs by lazy { getSharedPreferences("settings", MODE_PRIVATE) }
    private val http by lazy { FrigateClient.defaultHttp() }

    val scope = MainScope()
    val images = ImageCache()

    /** Toutes les caméras de Frigate, y compris celles masquées sur cette télévision. */
    var allCameras: List<Camera> = emptyList()

    /** Les caméras à montrer, dans l'ordre choisi. */
    val cameras: List<Camera> get() = cameraChoice.apply(allCameras)

    /** Les caméras à montrer, ou null si aucune n'est masquée : Frigate n'a alors rien à trier. */
    val shownCameras: List<Camera>? get() = cameras.takeIf { it.size < allCameras.size }

    /** Alertes vues ici, tant que Frigate ne les a pas encore renvoyées comme telles. */
    private val seen = HashSet<String>()

    val alerts by lazy { AlertCenter(this) }
    val homeChannel by lazy { HomeChannel(this) }
    val updater by lazy { Updater(this, UpdateClient(http)) }

    override fun onCreate() {
        super.onCreate()
        languageChanged()
        registerActivityLifecycleCallbacks(leaving)
    }

    /** Code à donner pour ouvrir l'application, ou null s'il n'y en a pas. */
    var pin: PinCode?
        get() = prefs.getString("pin", null)?.let(PinCode::parse)
        set(value) {
            prefs.edit().putString("pin", value?.toString()).apply()
            unlocked = true
            homeChannel.settingChanged()
        }

    val pinGuard = PinGuard()
    private var unlocked = false

    /** Vrai tant que le code attendu n'a pas été donné. */
    var locked: Boolean
        get() = !unlocked && pin != null
        set(value) {
            unlocked = !value
        }

    /** Redemande le code dès que l'application n'est plus à l'écran, y compris quand la télévision s'éteint. */
    private val leaving = object : ActivityLifecycleCallbacks {
        private val started = HashSet<Screen>()

        override fun onActivityStarted(activity: Screen) {
            started += activity
        }

        override fun onActivityStopped(activity: Screen) {
            started -= activity
            // Un écran refait, par exemple dans une autre langue, s'arrête un instant sans être quitté.
            if (started.isEmpty() && !activity.isChangingConfigurations) unlocked = false
        }

        override fun onActivityCreated(activity: Screen, savedInstanceState: Bundle?) = Unit
        override fun onActivityResumed(activity: Screen) = Unit
        override fun onActivityPaused(activity: Screen) = Unit
        override fun onActivitySaveInstanceState(activity: Screen, outState: Bundle) = Unit
        override fun onActivityDestroyed(activity: Screen) = Unit
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        languageChanged()
    }

    /** Langue choisie, ou null pour suivre la télévision : en anglais si l'application n'a pas sa langue. */
    var language: Language?
        get() = Language.entries.find { it.name == prefs.getString("language", null) }
        set(value) {
            prefs.edit().putString("language", value?.name).apply()
            languageChanged()
            if (showsOnHome) homeChannel.settingChanged()
        }

    private fun languageChanged() {
        Language.current = Language.of(localized().getString(R.string.language_code))
    }

    val account by lazy { Account(this) }

    var address: String?
        get() = prefs.getString("address", null)
        set(value) {
            prefs.edit().putString("address", value).apply()
            client = null
            alerts.reset()
        }

    /** Retient un serveur qui a répondu, et comment s'y connecter. */
    fun connected(address: String, credentials: Credentials?, certificate: String?) {
        account.credentials = credentials
        account.certificate = certificate
        this.address = address
    }

    var columns: Int
        get() = prefs.getInt("columns", GridColumns.AUTO)
        set(value) = prefs.edit().putInt("columns", value).apply()

    var cameraChoice: CameraChoice
        get() = CameraChoice(
            prefs.getString("cameras_order", null)?.split('\n') ?: formerFirst(),
            prefs.getStringSet("cameras_hidden", null).orEmpty().toSet(),
        )
        set(value) {
            val sameCameras = value.hidden == cameraChoice.hidden
            prefs.edit().putString("cameras_order", value.order.joinToString("\n")).putStringSet("cameras_hidden", value.hidden).apply()
            if (!sameCameras) alerts.reset()
        }

    /** Jusqu'à la 1.15, des caméras pouvaient passer en premier, sans autre ordre que celui de Frigate. */
    private fun formerFirst(): List<String> {
        val first = prefs.getStringSet("cameras_first", null).orEmpty()
        return allCameras.map { it.id }.filter { it in first }
    }

    var alertMode: AlertMode
        get() = AlertMode.entries.find { it.name == prefs.getString("alerts", null) } ?: AlertMode.IN_APP
        set(value) {
            prefs.edit().putString("alerts", value.name).apply()
            alerts.update()
        }

    var alertFilter: AlertFilter
        get() = AlertFilter(
            prefs.getStringSet("muted_cameras", null).orEmpty().toSet(),
            prefs.getStringSet("muted_objects", null).orEmpty().toSet(),
            prefs.getInt("quiet_from", -1).takeIf { it >= 0 },
            prefs.getInt("quiet_to", 7),
        )
        set(value) = prefs.edit()
            .putStringSet("muted_cameras", value.mutedCameras)
            .putStringSet("muted_objects", value.mutedObjects)
            .putInt("quiet_from", value.quietFrom ?: -1)
            .putInt("quiet_to", value.quietTo)
            .apply()

    var alertSound: Boolean
        get() = prefs.getBoolean("alert_sound", false)
        set(value) = prefs.edit().putBoolean("alert_sound", value).apply()

    /** Combien de secondes une alerte ouvre sa caméra en plein écran, ou 0 pour s'en tenir au bandeau. */
    var alertOpenSeconds: Int
        get() = prefs.getInt("alert_open", 0)
        set(value) = prefs.edit().putInt("alert_open", value).apply()

    /** Montrer les dernières alertes sur l'écran d'accueil de la télévision. */
    var onHomeScreen: Boolean
        get() = prefs.getBoolean("home_screen", true)
        set(value) = prefs.edit().putBoolean("home_screen", value).apply()

    /** L'accueil est visible sans code : avec un code, il ne montre plus d'images. */
    val showsOnHome get() = onHomeScreen && pin == null

    /** Montrer la bande des dernières alertes au-dessus de la mosaïque. */
    var alertsInGrid: Boolean
        get() = prefs.getBoolean("alerts_in_grid", true)
        set(value) = prefs.edit().putBoolean("alerts_in_grid", value).apply()

    /** Nombre de caméras en direct à la fois dans [MultiActivity]. */
    var multiCount: Int
        get() = prefs.getInt("multi", 4)
        set(value) = prefs.edit().putInt("multi", value).apply()

    /** Durée d'affichage d'une caméra pendant la ronde, en secondes. */
    var tourSeconds: Int
        get() = prefs.getInt("tour", 20)
        set(value) = prefs.edit().putInt("tour", value).apply()

    /** Écran à ouvrir au démarrage : null pour la mosaïque, [START_MULTI], [START_TOUR], ou [START_CAMERA] suivi d'une caméra. */
    var start: String?
        get() = prefs.getString("start", null)
        set(value) = prefs.edit().putString("start", value).apply()

    var sound: Boolean
        get() = prefs.getBoolean("sound", false)
        set(value) = prefs.edit().putBoolean("sound", value).apply()

    fun isSeen(alert: String) = alert in seen

    /** Tient compte des alertes qui viennent d'être vues ici. */
    fun withSeen(alerts: List<Event>) = alerts.map { if (it.unseen && isSeen(it.id)) it.copy(unseen = false) else it }

    fun markSeen(alert: String) {
        val client = client() ?: return
        seen += alert
        scope.launch {
            try {
                reading { client.markSeen(listOf(alert)) }
            } catch (_: IOException) {
                // Elle reste signalée : mieux vaut la revoir que la croire vue dans Frigate.
                seen -= alert
            }
        }
    }

    private var client: FrigateClient? = null

    /** Toujours le même tant que l'adresse ne change pas, car il retient la session. */
    fun client(): FrigateClient? = synchronized(this) {
        client ?: address?.let { ServerAddress.parse(it) }?.let { client(it, account.credentials, account.certificate) }?.also { client = it }
    }

    fun client(url: okhttp3.HttpUrl, credentials: Credentials?, certificate: String?) = FrigateClient(url, http, credentials, certificate)

    companion object {
        const val START_MULTI = "multi"
        const val START_TOUR = "tour"
        const val START_CAMERA = "camera:"
        val TOUR_SECONDS = listOf(10, 20, 30, 60)
        val ALERT_OPEN_SECONDS = listOf(0, 15, 30, 60)
    }
}

val Context.app: App get() = applicationContext as App

fun Context.describe(error: FrigateException, url: okhttp3.HttpUrl): String = when (error.reason) {
    FrigateException.Reason.UNREACHABLE -> getString(R.string.error_unreachable, "${url.host}:${url.port}")
    FrigateException.Reason.LOGIN_REQUIRED -> getString(R.string.error_login)
    FrigateException.Reason.LOGIN_REFUSED -> getString(R.string.error_login_refused)
    FrigateException.Reason.UNTRUSTED -> getString(R.string.error_untrusted)
    FrigateException.Reason.NOT_SECURE -> getString(R.string.error_not_secure, url.toString().replaceFirst("https:", "http:"))
    FrigateException.Reason.SERVER_ERROR -> getString(R.string.error_server, "${url.host}:${url.port}")
    FrigateException.Reason.NOT_FRIGATE -> getString(R.string.error_not_frigate, "${url.host}:${url.port}")
}
