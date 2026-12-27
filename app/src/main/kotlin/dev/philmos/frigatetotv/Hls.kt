package dev.philmos.frigatetotv

import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource

/** Une vidéo de Frigate : un fichier s'il a été gardé, sinon un enregistrement. */
@OptIn(UnstableApi::class)
fun clipSource(url: String): MediaSource =
    if (url.endsWith(".mp4")) ProgressiveMediaSource.Factory(DefaultHttpDataSource.Factory()).createMediaSource(MediaItem.fromUri(url))
    else hlsSource(url)

/** Un enregistrement de Frigate. Il prépare la vidéo à la demande, ce qui peut prendre quelques secondes. */
@OptIn(UnstableApi::class)
fun hlsSource(url: String): HlsMediaSource =
    HlsMediaSource.Factory(DefaultHttpDataSource.Factory().setReadTimeoutMs(20_000)).createMediaSource(MediaItem.fromUri(url))
