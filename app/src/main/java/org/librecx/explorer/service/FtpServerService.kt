package org.librecx.explorer.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Environment
import android.os.IBinder
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.librecx.explorer.MainActivity
import org.librecx.explorer.R
import org.librecx.explorer.data.model.FtpServerState
import org.librecx.explorer.data.model.NetworkServerMode
import java.io.File

class FtpServerService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var startJob: Job? = null

    @Volatile
    private var ftpServer: EmbeddedFtpServer? = null

    @Volatile
    private var httpServer: EmbeddedHttpServer? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopServers(removeForeground = true)
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_START -> {
                val modeName = intent.getStringExtra(EXTRA_SERVER_MODE) ?: NetworkServerMode.FTP.name
                val mode = runCatching { NetworkServerMode.valueOf(modeName) }.getOrDefault(NetworkServerMode.FTP)
                val port = intent.getIntExtra(EXTRA_PORT, if (mode == NetworkServerMode.HTTP) 8080 else 2121)
                val anonymous = intent.getBooleanExtra(EXTRA_ANONYMOUS, true)
                val username = intent.getStringExtra(EXTRA_USERNAME) ?: "librecx"
                val password = intent.getStringExtra(EXTRA_PASSWORD) ?: "1234"
                val readOnly = intent.getBooleanExtra(EXTRA_READ_ONLY, false)
                val rootPath = intent.getStringExtra(EXTRA_ROOT_PATH)
                    ?: Environment.getExternalStorageDirectory().absolutePath
                startServer(mode, port, anonymous, username, password, readOnly, rootPath)
                return START_NOT_STICKY
            }

            else -> {
                // Null or unrecognized intent (e.g., process restart): never leave a zombie FGS without calling startForeground
                stopSelf()
                return START_NOT_STICKY
            }
        }
    }

    /**
     * Required for Android 15+ (API 35+) `dataSync` foreground services:
     * gracefully stop the server when the system 6-hour FGS quota expires instead of crashing with RemoteServiceException.
     */
    override fun onTimeout(startId: Int, fgsType: Int) {
        stopServers(removeForeground = true)
        stopSelf()
    }

    private fun startServer(
        mode: NetworkServerMode,
        port: Int,
        anonymous: Boolean,
        username: String,
        password: String,
        readOnly: Boolean,
        rootPath: String
    ) {
        createNotificationChannel()

        // Immediately enter foreground on Main Thread before offloading socket bind to Dispatchers.IO
        val startingNotification = buildNotification(mode, getString(R.string.svc_starting_port, port))
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, startingNotification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else {
                startForeground(NOTIFICATION_ID, startingNotification)
            }
        } catch (e: Exception) {
            _state.value = FtpServerState(
                isRunning = false,
                mode = mode,
                errorMessage = getString(R.string.svc_start_error, getString(mode.labelRes), e.message.orEmpty())
            )
            stopSelf()
            return
        }

        startJob?.cancel()
        startJob = serviceScope.launch {
            stopServers(removeForeground = false)
            val rootDir = File(rootPath)
            val ip = EmbeddedFtpServer.getLocalIpv4Address()

            try {
                val actualPort: Int
                val url: String
                if (mode == NetworkServerMode.HTTP) {
                    lateinit var http: EmbeddedHttpServer
                    http = EmbeddedHttpServer(
                        rootDir = rootDir,
                        port = port,
                        anonymous = anonymous,
                        username = username,
                        password = password,
                        readOnly = readOnly,
                        onConnectionCountChanged = { count ->
                            if (httpServer === http) {
                                _state.update { it.copy(activeConnections = count) }
                            }
                        }
                    )
                    http.start()
                    httpServer = http
                    actualPort = http.actualPort
                    url = "http://$ip:$actualPort"
                } else {
                    lateinit var ftp: EmbeddedFtpServer
                    ftp = EmbeddedFtpServer(
                        rootDir = rootDir,
                        port = port,
                        anonymous = anonymous,
                        username = username,
                        password = password,
                        readOnly = readOnly,
                        onConnectionCountChanged = { count ->
                            if (ftpServer === ftp) {
                                _state.update { it.copy(activeConnections = count) }
                            }
                        }
                    )
                    ftp.start()
                    ftpServer = ftp
                    actualPort = ftp.actualPort
                    url = "ftp://$ip:$actualPort"
                }

                _state.value = FtpServerState(
                    isRunning = true,
                    mode = mode,
                    url = url,
                    port = actualPort,
                    rootPath = rootPath,
                    activeConnections = 0,
                    anonymous = anonymous,
                    username = username,
                    password = password,
                    readOnly = readOnly,
                    errorMessage = null
                )

                val nm = getSystemService(NotificationManager::class.java)
                nm?.notify(NOTIFICATION_ID, buildNotification(mode, url))
            } catch (e: Exception) {
                _state.value = FtpServerState(
                    isRunning = false,
                    mode = mode,
                    errorMessage = getString(R.string.svc_start_error, getString(mode.labelRes), e.message.orEmpty())
                )
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    private fun stopServers(removeForeground: Boolean) {
        val ftp = ftpServer
        ftpServer = null
        ftp?.stop()
        val http = httpServer
        httpServer = null
        http?.stop()
        _state.update { FtpServerState(isRunning = false, mode = it.mode) }
        if (removeForeground) {
            runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        }
    }

    override fun onDestroy() {
        startJob?.cancel()
        stopServers(removeForeground = true)
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.svc_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.svc_channel_desc)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(mode: NetworkServerMode, url: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, FtpServerService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(getString(R.string.svc_notif_title, getString(mode.labelRes)))
            .setContentText(getString(R.string.svc_notif_text, url))
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, getString(R.string.action_stop), stopIntent)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "librecx_ftp_channel"
        private const val NOTIFICATION_ID = 4021

        const val ACTION_START = "org.librecx.explorer.action.START_FTP"
        const val ACTION_STOP = "org.librecx.explorer.action.STOP_FTP"
        const val EXTRA_SERVER_MODE = "extra_server_mode"
        const val EXTRA_PORT = "extra_port"
        const val EXTRA_ANONYMOUS = "extra_anonymous"
        const val EXTRA_USERNAME = "extra_username"
        const val EXTRA_PASSWORD = "extra_password"
        const val EXTRA_READ_ONLY = "extra_read_only"
        const val EXTRA_ROOT_PATH = "extra_root_path"

        private val _state = MutableStateFlow(FtpServerState())
        val state: StateFlow<FtpServerState> = _state.asStateFlow()

        fun start(
            context: Context,
            port: Int,
            anonymous: Boolean,
            username: String,
            password: String,
            readOnly: Boolean,
            rootPath: String,
            mode: NetworkServerMode = NetworkServerMode.FTP
        ) {
            val intent = Intent(context, FtpServerService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_SERVER_MODE, mode.name)
                putExtra(EXTRA_PORT, port)
                putExtra(EXTRA_ANONYMOUS, anonymous)
                putExtra(EXTRA_USERNAME, username)
                putExtra(EXTRA_PASSWORD, password)
                putExtra(EXTRA_READ_ONLY, readOnly)
                putExtra(EXTRA_ROOT_PATH, rootPath)
            }
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }.onFailure { e ->
                _state.update {
                    it.copy(
                        isRunning = false,
                        mode = mode,
                        errorMessage = context.getString(R.string.svc_start_error, context.getString(mode.labelRes), e.message.orEmpty())
                    )
                }
            }
        }

        fun stop(context: Context) {
            // stopService() is always safe from background contexts on Android 8+ (unlike startService)
            runCatching {
                context.stopService(Intent(context, FtpServerService::class.java))
            }
            _state.update { FtpServerState(isRunning = false, mode = it.mode) }
        }
    }
}
