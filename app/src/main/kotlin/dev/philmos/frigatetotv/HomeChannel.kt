package dev.philmos.frigatetotv

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.tvprovider.media.tv.PreviewChannel
import androidx.tvprovider.media.tv.PreviewChannelHelper
import androidx.tvprovider.media.tv.PreviewProgram
import androidx.tvprovider.media.tv.TvContractCompat
import dev.philmos.frigatetotv.core.Event
import dev.philmos.frigatetotv.core.EventTime
import dev.philmos.frigatetotv.core.Language
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.util.UUID

/**
 * La ligne « Frigate TV » de l'écran d'accueil d'Android TV, avec les dernières alertes. L'accueil de
 * Google TV n'affiche pas ces lignes ; rien d'autre n'en dépend.
 */
class HomeChannel(private val app: App) {
    private val prefs = app.getSharedPreferences("home", 0)
    private val lock = Mutex()
    private val posters = File(app.cacheDir, POSTERS)

    /** Applique le réglage, et programme une mise à jour régulière même quand l'application est fermée. */
    fun settingChanged() {
        val jobs = app.getSystemService(JobScheduler::class.java)
        if (app.showsOnHome) {
            if (jobs.allPendingJobs.none { it.id == JOB }) {
                jobs.schedule(
                    JobInfo.Builder(JOB, ComponentName(app, HomeChannelJob::class.java))
                        .setPeriodic(PERIOD_MS)
                        .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                        .build()
                )
            }
            app.scope.launch { refresh() }
        } else {
            jobs.cancel(JOB)
            app.scope.launch { lock.withLock { runInterruptible(Dispatchers.IO, ::remove) } }
        }
    }

    suspend fun refresh() {
        val client = app.client() ?: return
        try {
            val alerts = runInterruptible(Dispatchers.IO) {
                if (app.allCameras.isEmpty()) app.allCameras = client.cameras()
                client.lastAlerts(COUNT, app.cameras.takeIf { it.isNotEmpty() })
            }
            publish(alerts)
        } catch (_: IOException) {
            // Frigate injoignable : la ligne garde ses dernières alertes.
        }
    }

    /** Remplace les vignettes si les alertes ont changé. */
    suspend fun publish(alerts: List<Event>) {
        if (!app.showsOnHome || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val client = app.client() ?: return
        lock.withLock {
            val signature = Language.current.name + alerts.joinToString { "${it.id}/${it.end}" }
            if (signature == prefs.getString("shown", "")) return
            val pictures = alerts.map { app.images.thumbnail(client, it) }
            // Le réglage a pu changer pendant la lecture des images.
            if (!app.showsOnHome) return
            try {
                runInterruptible(Dispatchers.IO) { write(alerts, pictures) }
                prefs.edit().putString("shown", signature).apply()
            } catch (_: Exception) {
                // Certaines télévisions n'ont pas de lignes sur leur accueil, et chacune le dit à sa façon.
            }
        }
    }

    private fun write(alerts: List<Event>, pictures: List<Bitmap?>) {
        val helper = PreviewChannelHelper(app)
        val channel = channel(helper)
        app.contentResolver.delete(TvContractCompat.buildPreviewProgramsUriForChannel(channel), null, null)
        posters.deleteRecursively()
        posters.mkdirs()
        alerts.forEachIndexed { i, alert ->
            val name = app.allCameras.find { it.id == alert.camera }?.name ?: alert.camera
            val program = PreviewProgram.Builder()
                .setChannelId(channel)
                .setType(TvContractCompat.PreviewPrograms.TYPE_CLIP)
                .setTitle("$name · ${alert.title}")
                .setDescription(listOfNotNull(EventTime.day(alert.start), EventTime.duration(alert)).joinToString(" · "))
                .setPosterArtAspectRatio(TvContractCompat.PreviewPrograms.ASPECT_RATIO_16_9)
                .setIntent(GridActivity.alertIntent(app, alert, name))
                .setWeight(alerts.size - i)
            pictures[i]?.let { program.setPosterArtUri(save(it)) }
            helper.publishPreviewProgram(program.build())
        }
    }

    private fun channel(helper: PreviewChannelHelper): Long {
        val name = app.localized().getString(R.string.home_channel)
        val known = prefs.getLong("channel", -1)
        val current = if (known >= 0) helper.getPreviewChannel(known) else null
        if (current != null) {
            // La langue a pu changer. Garder la même ligne conserve sa place sur l'accueil.
            if (current.displayName != name) {
                helper.updatePreviewChannel(known, PreviewChannel.Builder(current).setDisplayName(name).build())
            }
            return known
        }
        val icon = ContextCompat.getDrawable(app, R.drawable.icon)!!
        val logo = Bitmap.createBitmap(LOGO_PX, LOGO_PX, Bitmap.Config.ARGB_8888)
        icon.setBounds(0, 0, LOGO_PX, LOGO_PX)
        icon.draw(Canvas(logo))
        val id = helper.publishDefaultChannel(
            PreviewChannel.Builder()
                .setDisplayName(name)
                .setAppLinkIntent(Intent(app, GridActivity::class.java))
                .setLogo(logo)
                .build()
        )
        prefs.edit().putLong("channel", id).apply()
        return id
    }

    private fun remove() {
        val known = prefs.getLong("channel", -1)
        prefs.edit().clear().apply()
        posters.deleteRecursively()
        if (known >= 0) runCatching { PreviewChannelHelper(app).deletePreviewChannel(known) }
    }

    private fun save(picture: Bitmap): Uri {
        val name = "${UUID.randomUUID()}.jpg"
        File(posters, name).outputStream().use { picture.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        return "content://${app.packageName}.posters/$name".toUri()
    }

    companion object {
        const val POSTERS = "posters"
        private const val COUNT = 10
        private const val JOB = 1
        private const val PERIOD_MS = 15 * 60_000L
        private const val LOGO_PX = 160
    }
}

class HomeChannelJob : JobService() {
    private var work: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        work = app.scope.launch {
            app.homeChannel.refresh()
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        work?.cancel()
        return false
    }
}

/**
 * Donne à l'écran d'accueil les vignettes qu'il affiche. Il doit être ouvert à toutes les applications,
 * car celle de l'accueil varie : les noms sont donc tirés au hasard, et rien ne permet de les lister.
 */
class PosterProvider : ContentProvider() {
    override fun onCreate() = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val name = uri.lastPathSegment?.takeIf { NAME.matches(it) } ?: throw FileNotFoundException()
        if (mode != "r") throw FileNotFoundException()
        return ParcelFileDescriptor.open(
            File(File(context!!.cacheDir, HomeChannel.POSTERS), name), ParcelFileDescriptor.MODE_READ_ONLY
        )
    }

    override fun getType(uri: Uri) = "image/jpeg"
    override fun query(uri: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, s: String?, a: Array<String>?) = 0

    private companion object {
        val NAME = Regex("[0-9a-f-]{36}\\.jpg")
    }
}
