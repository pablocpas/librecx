package org.librecx.explorer.service

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.librecx.explorer.LibreCxApp
import org.librecx.explorer.MainActivity
import org.librecx.explorer.data.repository.HybridMediaDataSourceFactory

/**
 * Official Google Media3 MediaSessionService for background audio playback:
 * Provides automatic system media notification, lock-screen controls, Bluetooth headset buttons,
 * audio focus management, and direct SMB/WebDAV/SFTP streaming via [HybridMediaDataSourceFactory].
 */
class AudioPlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        val app = application as LibreCxApp
        val dsFactory = HybridMediaDataSourceFactory(
            context = this,
            remoteRepo = app.remoteFileRepository,
            locationLookup = { locId ->
                runCatching {
                    runBlocking { app.settingsRepository.networkLocationsFlow.first() }
                        .firstOrNull { it.id == locId }
                }.getOrNull()
            }
        )
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dsFactory))
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .build()

        val activityIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(activityIntent)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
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
