package dev.philmos.frigatetotv.core

import okhttp3.Authenticator
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.Route
import org.json.JSONObject
import java.io.IOException

data class Credentials(val user: String, val password: String)

/**
 * Se connecte à Frigate quand il le demande, puis à nouveau quand la session a expiré. Le mot de passe n'est
 * envoyé qu'à [baseUrl]. [http] sert à la connexion elle-même, donc sans passer par ici.
 */
internal class FrigateLogin(
    private val baseUrl: HttpUrl,
    private val credentials: Credentials,
    private val http: OkHttpClient,
) : Authenticator, CookieJar {
    private val cookies = HashMap<String, Cookie>()
    private var retryAt = 0L

    override fun loadForRequest(url: HttpUrl): List<Cookie> =
        synchronized(cookies) { cookies.values.filter { isFrigate(url) && it.matches(url) } }

    // Frigate renouvelle de lui-même une session qui va expirer.
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (isFrigate(url)) synchronized(this.cookies) { cookies.associateByTo(this.cookies) { it.name } }
    }

    /** Plusieurs images peuvent demander la connexion à la fois : une seule la fait, et les autres en profitent. */
    @Synchronized
    override fun authenticate(route: Route?, response: Response): Request? {
        val request = response.request
        if (!isFrigate(request.url) || response.priorResponse != null) return null
        val sent = response.networkResponse?.request?.header("Cookie").orEmpty()
        val known = loadForRequest(request.url)
        if (known.isNotEmpty() && known.any { it.value !in sent }) return request
        // Un refus ne doit pas faire insister : Frigate peut bloquer après trop d'essais.
        if (System.nanoTime() / 1_000_000 < retryAt) return null
        return if (login()) request else {
            retryAt = System.nanoTime() / 1_000_000 + RETRY_MS
            null
        }
    }

    private fun login(): Boolean {
        val url = baseUrl.newBuilder().addPathSegments("api/login").build()
        val body = JSONObject().put("user", credentials.user).put("password", credentials.password).toString()
        val request = Request.Builder().url(url).header("X-CSRF-TOKEN", "1").post(body.toRequestBody("application/json".toMediaType()))
        return try {
            http.newCall(request.build()).execute().use { response ->
                val received = if (response.isSuccessful) Cookie.parseAll(url, response.headers) else emptyList()
                saveFromResponse(url, received)
                received.isNotEmpty()
            }
        } catch (_: IOException) {
            false
        }
    }

    private fun isFrigate(url: HttpUrl) =
        url.host == baseUrl.host && url.port == baseUrl.port && url.isHttps == baseUrl.isHttps

    private companion object {
        const val RETRY_MS = 30_000L
    }
}
