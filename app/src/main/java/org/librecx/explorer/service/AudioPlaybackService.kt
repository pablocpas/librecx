package org.librecx.explorer.service

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.librecx.explorer.LibreCxApp
import org.librecx.explorer.MainActivity
import org.librecx.explorer.data.model.NetworkLocation
import org.librecx.explorer.data.repository.HybridMediaDataSourceFactory
import java.util.concurrent.atomic.AtomicReference

/**
 * Official Google Media3 MediaSessionService for background audio playback:
 * Provides automatic system media notification, lock-screen controls, Bluetooth headset buttons,
 * audio focus management, and direct SMB/WebDAV/SFTP streaming via [HybridMediaDataSourceFactory].
 * Restricts media item mutation commands to LibreCX itself so third-party apps cannot probe files.
 */
class AudioPlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val locationsById = AtomicReference<Map<String, NetworkLocation>>(emptyMap())

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        val app = application as? LibreCxApp ?: return
        // Maintain an O(1) in-memory map instead of calling runBlocking + Keystore decryption on every seek!
        serviceScope.launch {
            app.settingsRepository.networkLocationsFlow.collect { list ->
                locationsById.set(list.associateBy { it.id })
            }
        }

        val dsFactory = HybridMediaDataSourceFactory(
            context = this,
            remoteRepo = app.remoteFileRepository,
            locationLookup = { locId -> locationsById.get()[locId] }
        )
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dsFactory))
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        val activityIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val callback = object : MediaSession.Callback {
            override fun onConnect(
                session: MediaSession,
                controller: MediaSession.ControllerInfo
            ): MediaSession.ConnectionResult {
                val base = super.onConnect(session, controller)
                if (controller.packageName == packageName) {
                    return base
                }
                // External controllers (SystemUI, Bluetooth, Wear) only get transport controls — never set/change media URIs!
                val restrictedPlayerCommands = base.availablePlayerCommands.buildUpon()
                    .remove(Player.COMMAND_SET_MEDIA_ITEM)
                    .remove(Player.COMMAND_CHANGE_MEDIA_ITEMS)
                    .build()
                return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                    .setAvailablePlayerCommands(restrictedPlayerCommands)
                    .setAvailableSessionCommands(base.availableSessionCommands)
                    .build()
            }
        }
        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(activityIntent)
            .setCallback(callback)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null ||
            !player.playWhenReady ||
            player.mediaItemCount == 0 ||
            player.playbackState == Player.STATE_ENDED ||
            player.playbackState == Player.STATE_IDLE
        ) {
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        serviceScope.cancel()
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        super.onDestroy()
    }
}
