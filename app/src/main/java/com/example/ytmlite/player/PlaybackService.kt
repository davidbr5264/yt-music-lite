package com.example.ytmlite.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.example.ytmlite.YtmApplication
import com.example.ytmlite.data.YtmRepository

class PlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()

        val upstreamFactory = OkHttpDataSource.Factory(YtmApplication.okHttpClient)

        // Resolves fresh googlevideo.com stream URLs right before ExoPlayer opens the stream
        val resolvingFactory = ResolvingDataSource.Factory(upstreamFactory) { dataSpec ->
            val rawUri = dataSpec.uri.toString()
            if (rawUri.contains("youtube.com/watch") || rawUri.contains("youtu.be/")) {
                val resolvedStreamUrl = YtmRepository.resolveAudioStreamUrlBlocking(rawUri)
                dataSpec.withUri(Uri.parse(resolvedStreamUrl))
            } else {
                dataSpec
            }
        }

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(resolvingFactory))
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()

        mediaSession = MediaSession.Builder(this, player).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onDestroy() {
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        super.onDestroy()
    }
}
