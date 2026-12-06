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
import kotlinx.coroutines.withContext
import org.librecx.explorer.LibreCxApp
import org.librecx.explorer.R
import org.librecx.explorer.data.model.FtpServerState

/**
 * Android Quick Settings Tile: one tap from the notification shade to toggle LibreCX's
 * Wi-Fi FTP server ("Access from Network") and observe live IP:port updates.
 * Requires unlocking the device before starting the server to prevent locked-phone data theft.
 */
class FtpQuickSettingsTile : TileService() {

    private var listenScope: CoroutineScope? = null
    private val actionScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartListening() {
        super.onStartListening()
        listenScope?.cancel()
        listenScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).also { sc ->
            sc.launch {
                FtpServerService.state.collect { state ->
                    updateTileUi(state)
                }
            }
        }
    }

    override fun onClick() {
        super.onClick()
        val state = FtpServerService.state.value
        if (state.isRunning) {
            FtpServerService.stop(applicationContext)
            return
        }
        // Security: never allow exposing phone storage over Wi-Fi from a locked screen!
        if (isLocked) {
            unlockAndRun { startFtpFromTile() }
        } else {
            startFtpFromTile()
        }
    }

    private fun startFtpFromTile() {
        val app = applicationContext as? LibreCxApp ?: return
        actionScope.launch {
            val settings = runCatching { app.settingsRepository.settingsFlow.first() }.getOrNull()
            val rootPath = app.localFileRepository.primaryStorageRoot().absolutePath
            withContext(Dispatchers.Main.immediate) {
                FtpServerService.start(
                    context = applicationContext,
                    port = settings?.ftpPort ?: 2121,
                    anonymous = settings?.ftpAnonymous ?: true,
                    username = settings?.ftpUsername ?: "librecx",
                    password = settings?.ftpPassword ?: "1234",
                    readOnly = settings?.ftpReadOnly ?: false,
                    rootPath = rootPath
                )
            }
        }
    }

    override fun onStopListening() {
        listenScope?.cancel()
        listenScope = null
        super.onStopListening()
    }

    override fun onDestroy() {
        listenScope?.cancel()
        actionScope.cancel()
        super.onDestroy()
    }

    private fun updateTileUi(ftp: FtpServerState) {
        val tile = qsTile ?: return
        val active = ftp.isRunning
        tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(R.string.shortcut_ftp)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = if (active) {
                ftp.url.removePrefix("ftp://").removePrefix("http://").ifBlank { getString(R.string.action_active) }
            } else {
                getString(R.string.action_off)
            }
        }
        tile.updateTile()
    }
}
