package org.librecx.explorer.data.repository

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.widget.Toast
import androidx.core.content.IntentCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import net.lingala.zip4j.ZipFile
import java.io.File
import java.io.InputStream
import java.util.Locale
import kotlin.coroutines.coroutineContext

/**
 * Native Android PackageInstaller session handler supporting plain .apk AND split bundles
 * (.apks, .xapk, .apkm) using zip4j (already bundled, zero extra dependencies).
 */
object SplitApkInstaller {

    private val splitBundleExtensions = setOf("apks", "xapk", "apkm")

    fun isSplitApkBundle(name: String): Boolean =
        name.substringAfterLast('.', "").lowercase(Locale.ROOT) in splitBundleExtensions

    fun isInstallablePackage(name: String): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext == "apk" || ext in splitBundleExtensions
    }

    suspend fun installPackage(context: Context, file: File): Result<Unit> = withContext(Dispatchers.IO) {
        FileUtils.runCatchingCancellable {
            check(file.exists() && file.isFile) { "El archivo de instalación no existe" }
            val ext = file.extension.lowercase(Locale.ROOT)
            val appCtx = context.applicationContext
            val installer = appCtx.packageManager.packageInstaller

            if (ext == "apk") {
                val totalSize = file.length().coerceAtLeast(0L)
                val params = buildSessionParams(totalSize)
                val sessionId = installer.createSession(params)
                var committed = false
                try {
                    installer.openSession(sessionId).use { session ->
                        writeToSession(session, "base.apk", totalSize) { file.inputStream() }
                        commitSession(appCtx, session, sessionId)
                        committed = true
                    }
                } finally {
                    if (!committed) runCatching { installer.abandonSession(sessionId) }
                }
            } else {
                // Validate bundle and compute total size BEFORE creating a PackageInstaller session!
                ZipFile(file).use { zip ->
                    val apkHeaders = zip.fileHeaders.filter {
                        !it.isDirectory && it.fileName.endsWith(".apk", ignoreCase = true)
                    }
                    require(apkHeaders.isNotEmpty()) { "No se encontraron archivos APK dentro de ${file.name}" }
                    val totalSize = apkHeaders.sumOf { it.uncompressedSize.coerceAtLeast(0L) }
                    val params = buildSessionParams(totalSize)
                    val sessionId = installer.createSession(params)
                    var committed = false
                    try {
                        installer.openSession(sessionId).use { session ->
                            apkHeaders.forEachIndexed { index, header ->
                                coroutineContext.ensureActive()
                                val baseName = IncomingContent.sanitizeFileName(
                                    header.fileName.substringAfterLast('/'),
                                    fallback = "split_$index.apk"
                                )
                                val uniqueEntryName = "split_${index}_$baseName"
                                val size = if (header.uncompressedSize > 0L) header.uncompressedSize else -1L
                                writeToSession(session, uniqueEntryName, size) { zip.getInputStream(header) }
                            }
                            commitSession(appCtx, session, sessionId)
                            committed = true
                        }
                    } finally {
                        if (!committed) runCatching { installer.abandonSession(sessionId) }
                    }
                }
            }
        }
    }

    private fun buildSessionParams(totalSizeBytes: Long): PackageInstaller.SessionParams =
        PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            if (totalSizeBytes > 0L) setSize(totalSizeBytes)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        }

    private fun commitSession(context: Context, session: PackageInstaller.Session, sessionId: Int) {
        val callbackIntent = Intent(context, InstallResultReceiver::class.java).apply {
            action = ACTION_INSTALL_RESULT
        }
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val pending = PendingIntent.getBroadcast(context, sessionId, callbackIntent, flags)
        session.commit(pending.intentSender)
    }

    private suspend fun writeToSession(
        session: PackageInstaller.Session,
        name: String,
        sizeBytes: Long,
        openStream: () -> InputStream
    ) {
        val buf = ByteArray(65_536)
        openStream().use { input ->
            session.openWrite(name, 0, sizeBytes).use { out ->
                while (true) {
                    coroutineContext.ensureActive()
                    val read = input.read(buf)
                    if (read <= 0) break
                    out.write(buf, 0, read)
                }
                session.fsync(out)
            }
        }
    }

    const val ACTION_INSTALL_RESULT = "org.librecx.explorer.action.PACKAGE_INSTALL_RESULT"
}

class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != SplitApkInstaller.ACTION_INSTALL_RESULT) return
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmIntent = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                if (confirmIntent != null) {
                    runCatching {
                        context.startActivity(confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }
            }
            PackageInstaller.STATUS_SUCCESS -> {
                Toast.makeText(context, "Aplicación instalada correctamente", Toast.LENGTH_SHORT).show()
            }
            PackageInstaller.STATUS_FAILURE_ABORTED -> Unit
            else -> {
                val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "Error al instalar el paquete"
                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            }
        }
    }
}
