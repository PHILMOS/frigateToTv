package dev.philmos.frigatetotv

import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import dev.philmos.frigatetotv.core.FrigateClient
import java.util.concurrent.TimeUnit

/** Une vidéo de Frigate : un fichier s'il a été gardé, sinon un enregistrement. */
@OptIn(UnstableApi::class)
fun clipSource(client: FrigateClient, url: String): MediaSource =
    if (url.endsWith(".mp4")) ProgressiveMediaSource.Factory(files(client)).createMediaSource(MediaItem.fromUri(url))
    else hlsSource(client, url)

/** Un enregistrement de Frigate. Il prépare la vidéo à la demande, ce qui peut prendre quelques secondes. */
@OptIn(UnstableApi::class)
fun hlsSource(client: FrigateClient, url: String): HlsMediaSource =
    HlsMediaSource.Factory(files(client)).createMediaSource(MediaItem.fromUri(url))

/** Passe par la connexion à Frigate, avec son mot de passe et son certificat. */
@OptIn(UnstableApi::class)
private fun files(client: FrigateClient) =
    OkHttpDataSource.Factory(client.http.newBuilder().readTimeout(20, TimeUnit.SECONDS).build())
