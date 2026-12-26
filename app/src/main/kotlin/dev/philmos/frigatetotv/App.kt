package dev.philmos.frigatetotv

import android.app.Application
import android.content.Context
import dev.philmos.frigatetotv.core.Camera
import dev.philmos.frigatetotv.core.FrigateClient
import dev.philmos.frigatetotv.core.FrigateException
import dev.philmos.frigatetotv.core.GridColumns
import dev.philmos.frigatetotv.core.ServerAddress

/** Réglages et état partagés entre les écrans. */
class App : Application() {
    private val prefs by lazy { getSharedPreferences("settings", MODE_PRIVATE) }
    private val http by lazy { FrigateClient.defaultHttp() }

    val images = ImageCache()
    var cameras: List<Camera> = emptyList()

    var address: String?
        get() = prefs.getString("address", null)
        set(value) = prefs.edit().putString("address", value).apply()

    var columns: Int
        get() = prefs.getInt("columns", GridColumns.AUTO)
        set(value) = prefs.edit().putInt("columns", value).apply()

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
