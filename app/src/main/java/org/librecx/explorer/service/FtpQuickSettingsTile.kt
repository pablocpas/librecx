package org.librecx.explorer.service

import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.librecx.explorer.LibreCxApp
import org.librecx.explorer.R

/**
 * Android Quick Settings Tile: one tap from the notification shade to toggle LibreCX's
 * Wi-Fi FTP server ("Acceso PC") and see the live IP:port directly in the tile subtitle.
 */
class FtpQuickSettingsTile : TileService() {

    private var scope: CoroutineScope? = null

    override fun onStartListening() {
        super.onStartListening()
        updateTileUi()
    }

    override fun onClick() {
        super.onClick()
        val state = FtpServerService.state.value
        if (state.isRunning) {
            FtpServerService.stop(applicationContext)
            updateTileUi(forceActive = false, forceSubtitle = getString(R.string.action_stopped))
            return
        }

        val app = applicationContext as? LibreCxApp ?: return
        scope?.cancel()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO).also { sc ->
            sc.launch {
                val settings = runCatching { app.settingsRepository.settingsFlow.first() }.getOrNull()
                val rootPath = app.localFileRepository.primaryStorageRoot().absolutePath
                FtpServerService.start(
                    context = applicationContext,
                    port = settings?.ftpPort ?: 2121,
                    anonymous = settings?.ftpAnonymous ?: true,
                    username = settings?.ftpUsername ?: "librecx",
                    password = settings?.ftpPassword ?: "1234",
                    readOnly = settings?.ftpReadOnly ?: false,
                    rootPath = rootPath
                )
                val ip = EmbeddedFtpServer.getLocalIpv4Address()
                val port = settings?.ftpPort ?: 2121
                updateTileUi(forceActive = true, forceSubtitle = "$ip:$port")
            }
        }
    }

    override fun onStopListening() {
        scope?.cancel()
        scope = null
        super.onStopListening()
    }

    private fun updateTileUi(forceActive: Boolean? = null, forceSubtitle: String? = null) {
        val tile = qsTile ?: return
        val ftp = FtpServerService.state.value
        val active = forceActive ?: ftp.isRunning
        tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(R.string.shortcut_ftp)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = forceSubtitle ?: if (active) {
                ftp.url.removePrefix("ftp://").ifBlank { getString(R.string.action_active) }
            } else {
                getString(R.string.action_off)
            }
        }
        tile.updateTile()
    }
}
