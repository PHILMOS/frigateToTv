package dev.philmos.frigatetotv

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import androidx.core.content.IntentCompat
import dev.philmos.frigatetotv.core.AppVersion
import dev.philmos.frigatetotv.core.UpdateClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runInterruptible
import java.io.IOException

/** Cherche une version plus récente sur GitHub et la remet à l'installateur d'Android, qui demande confirmation. */
class Updater(private val app: App, var client: UpdateClient) {
    sealed interface State {
        data object Ready : State
        data class Downloading(val percent: Int) : State
        data object Confirming : State
        data class Failed(val reason: String?) : State
    }

    val state = MutableStateFlow<State>(State.Ready)

    /** La version proposée, ou null si l'application est à jour. */
    val available = MutableStateFlow<AppVersion?>(null)

    /** La dernière version publiée, même si c'est celle-ci. */
    var latest: AppVersion? = null
        private set
    private var checkedAt = 0L

    /** Ne redemande à GitHub que toutes les six heures, sauf avec [force]. Renvoie faux en cas d'échec. */
    suspend fun check(force: Boolean = false): Boolean {
        val now = System.nanoTime() / 1_000_000
        if (!force && checkedAt != 0L && now - checkedAt < PERIOD_MS) return true
        return try {
            val latest = runInterruptible(Dispatchers.IO) { client.latest() }
            this.latest = latest
            available.value = latest.takeIf { it.code > BuildConfig.VERSION_CODE }
            checkedAt = now
            true
        } catch (_: IOException) {
            false
        }
    }

    suspend fun install() {
        if (state.value is State.Downloading) return
        state.value = State.Downloading(0)
        val installer = app.packageManager.packageInstaller
        var session = 0
        try {
            runInterruptible(Dispatchers.IO) {
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
                params.setAppPackageName(app.packageName)
                session = installer.createSession(params)
                installer.openSession(session).use(::fill)
            }
            state.value = State.Confirming
        } catch (e: Exception) {
            if (session != 0) runCatching { installer.abandonSession(session) }
            // Une coupure réseau a son propre message ; le reste vient de l'installateur d'Android.
            state.value = State.Failed(if (e is IOException) null else e.message.orEmpty())
        }
    }

    private fun fill(session: PackageInstaller.Session) {
        client.download { input, size ->
            session.openWrite("app", 0, size).use { output ->
                val buffer = ByteArray(1 shl 16)
                var done = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    output.write(buffer, 0, read)
                    done += read
                    if (size > 0) state.value = State.Downloading((done * 100 / size).toInt())
                }
                session.fsync(output)
            }
        }
        // Android complète cette intention avec le résultat : elle doit rester modifiable.
        val mutable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        val result = PendingIntent.getBroadcast(
            app, 0, Intent(app, InstallReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or mutable
        )
        session.commit(result.intentSender)
    }

    private companion object {
        const val PERIOD_MS = 6 * 3_600_000L
    }
}

class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val updater = context.app.updater
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION ->
                IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                    ?.let { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            PackageInstaller.STATUS_FAILURE_ABORTED -> updater.state.value = Updater.State.Ready
            PackageInstaller.STATUS_SUCCESS -> updater.state.value = Updater.State.Ready
            else -> updater.state.value =
                Updater.State.Failed(intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty())
        }
    }
}
