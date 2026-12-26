package dev.philmos.frigatetotv

import android.app.Application
import android.content.Context
import dev.philmos.frigatetotv.core.AlertFilter
import dev.philmos.frigatetotv.core.Camera
import dev.philmos.frigatetotv.core.CameraChoice
import dev.philmos.frigatetotv.core.FrigateClient
import dev.philmos.frigatetotv.core.FrigateException
import dev.philmos.frigatetotv.core.GridColumns
import dev.philmos.frigatetotv.core.RemoteKey
import dev.philmos.frigatetotv.core.ServerAddress
import dev.philmos.frigatetotv.core.UpdateClient
import kotlinx.coroutines.MainScope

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

    val alerts by lazy { AlertCenter(this) }
    val homeChannel by lazy { HomeChannel(this) }
    val updater by lazy { Updater(this, UpdateClient(http)) }

    var address: String?
        get() = prefs.getString("address", null)
        set(value) {
            prefs.edit().putString("address", value).apply()
            alerts.reset()
        }

    var columns: Int
        get() = prefs.getInt("columns", GridColumns.AUTO)
        set(value) = prefs.edit().putInt("columns", value).apply()

    var cameraChoice: CameraChoice
        get() = CameraChoice(
            prefs.getStringSet("cameras_first", null).orEmpty().toSet(),
            prefs.getStringSet("cameras_hidden", null).orEmpty().toSet(),
        )
        set(value) {
            prefs.edit().putStringSet("cameras_first", value.first).putStringSet("cameras_hidden", value.hidden).apply()
            alerts.reset()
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

    /** Montrer les dernières alertes sur l'écran d'accueil de la télévision. */
    var onHomeScreen: Boolean
        get() = prefs.getBoolean("home_screen", true)
        set(value) = prefs.edit().putBoolean("home_screen", value).apply()

    /** Nombre de caméras en direct à la fois dans [MultiActivity]. */
    var multiCount: Int
        get() = prefs.getInt("multi", 4)
        set(value) = prefs.edit().putInt("multi", value).apply()

    /** Touche qui ouvre l'application, si [RemoteService] est autorisé. */
    var remoteKey: RemoteKey?
        get() = RemoteKey.parse(prefs.getString("remote_key", null))
        set(value) {
            prefs.edit().putString("remote_key", value?.toString()).apply()
            alerts.service?.updateKeys()
        }

    var sound: Boolean
        get() = prefs.getBoolean("sound", false)
        set(value) = prefs.edit().putBoolean("sound", value).apply()

    fun client(): FrigateClient? = address?.let(ServerAddress::parse)?.let(::client)

    fun client(url: okhttp3.HttpUrl) = FrigateClient(url, http)
}

val Context.app: App get() = applicationContext as App

fun Context.describe(error: FrigateException, url: okhttp3.HttpUrl): String = when (error.reason) {
    FrigateException.Reason.UNREACHABLE -> getString(R.string.error_unreachable, "${url.host}:${url.port}")
    FrigateException.Reason.LOGIN_REQUIRED -> getString(R.string.error_login)
    FrigateException.Reason.NOT_FRIGATE -> getString(R.string.error_not_frigate, "${url.host}:${url.port}")
}
