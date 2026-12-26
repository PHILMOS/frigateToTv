package dev.philmos.frigatetotv

import android.media.MediaCodecList
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import dev.philmos.frigatetotv.core.FrigateClient
import dev.philmos.frigatetotv.core.MseStream

/** Donne à ExoPlayer le flux direct de Frigate comme un fichier MP4 sans fin. */
@OptIn(UnstableApi::class)
class MseDataSource(private val client: FrigateClient, private val source: String) : BaseDataSource(true) {
    private var stream: MseStream? = null
    private var uri: Uri? = null

    override fun open(dataSpec: DataSpec): Long {
        uri = dataSpec.uri
        transferInitializing(dataSpec)
        stream = client.openLive(source, codecs)
        transferStarted(dataSpec)
        return C.LENGTH_UNSET.toLong()
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        stream!!.read(buffer, offset, length).also { bytesTransferred(it) }

    override fun getUri(): Uri? = uri

    override fun close() {
        uri = null
        stream?.let {
            it.close()
            stream = null
            transferEnded()
        }
    }

    class Factory(private val client: FrigateClient, private val source: String) : DataSource.Factory {
        override fun createDataSource() = MseDataSource(client, source)
    }

    private companion object {
        /** H.265 n'est demandé que si la télévision sait le décoder. */
        val codecs: String by lazy {
            val hevc = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { info ->
                !info.isEncoder && info.supportedTypes.any { it.equals("video/hevc", ignoreCase = true) }
            }
            listOfNotNull(
                "avc1.640029", "avc1.64002A", "avc1.640033",
                "hvc1.1.6.L153.B0".takeIf { hevc },
                "mp4a.40.2", "mp4a.40.5", "flac", "opus",
            ).joinToString(",")
        }
    }
}
