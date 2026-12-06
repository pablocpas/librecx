package org.librecx.explorer.data.repository

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.os.Process
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.CompressionMethod
import org.librecx.explorer.data.model.InstalledAppInfo
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

class AppManagerRepository(private val context: Context) {

    private companion object {
        val UNSAFE_FILENAME_CHARS = Regex("[^a-zA-Z0-9._-]")
    }

    fun hasUsageStatsAccess(): Boolean = runCatching {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            @Suppress("DEPRECATION")
            appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        }
        mode == AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)

    private fun queryLastUsedMap(): Map<String, Long> {
        if (!hasUsageStatsAccess()) return emptyMap()
        return runCatching {
            val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return emptyMap()
            val now = System.currentTimeMillis()
            val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_YEARLY, now - TimeUnit.DAYS.toMillis(365), now)
                ?: return emptyMap()
            val map = HashMap<String, Long>(stats.size)
            for (s in stats) {
                val prev = map[s.packageName] ?: 0L
                if (s.lastTimeUsed > prev) map[s.packageName] = s.lastTimeUsed
            }
            map
        }.getOrDefault(emptyMap())
    }

    suspend fun getInstalledApps(includeSystem: Boolean): List<InstalledAppInfo> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val usageMap = queryLastUsedMap()
        val packages = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getInstalledPackages(0)
        }

        packages.mapNotNull { pkgInfo ->
            coroutineContext.ensureActive()
            val appInfo = pkgInfo.applicationInfo ?: return@mapNotNull null
            // Android 15+ archived/stub apps may have null sourceDir
            val sourceDir = appInfo.sourceDir?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            if (!includeSystem && isSystem) return@mapNotNull null
            val baseFile = File(sourceDir)
            val splitFiles = appInfo.splitSourceDirs?.map { File(it) }.orEmpty()
            val totalApkSize = (if (baseFile.exists()) baseFile.length() else 0L) +
                splitFiles.sumOf { if (it.exists()) it.length() else 0L }
            val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pkgInfo.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                pkgInfo.versionCode.toLong()
            }
            InstalledAppInfo(
                packageName = pkgInfo.packageName,
                name = appInfo.loadLabel(pm).toString().ifBlank { pkgInfo.packageName },
                versionName = pkgInfo.versionName ?: "—",
                versionCode = versionCode,
                apkPath = sourceDir,
                apkSize = totalApkSize,
                installedTime = pkgInfo.firstInstallTime,
                updatedTime = pkgInfo.lastUpdateTime,
                isSystemApp = isSystem,
                lastUsedTime = usageMap[pkgInfo.packageName] ?: 0L
            )
        }.sortedBy { it.name.lowercase() }
    }

    /**
     * Backs up single-APK apps as `.apk`, and modern split-APK apps (`splitSourceDirs`)
     * as complete reinstallable `.apks` bundles (STORED, zero recompression overhead)!
     */
    suspend fun backupApk(app: InstalledAppInfo): Result<File> = withContext(Dispatchers.IO) {
        FileUtils.runCatchingCancellable {
            // Query fresh ApplicationInfo so an app updated in background won't fail with stale paths
            val freshAppInfo = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    context.packageManager.getApplicationInfo(app.packageName, PackageManager.ApplicationInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    context.packageManager.getApplicationInfo(app.packageName, 0)
                }
            }.getOrNull()
            val resolvedBasePath = freshAppInfo?.sourceDir?.takeIf { it.isNotBlank() } ?: app.apkPath
            val baseSource = File(resolvedBasePath)
            check(baseSource.exists()) { "No se encuentra el archivo APK de origen" }
            val downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            val backupDir = File(downloads, "LibreCX_Backups")
            check(backupDir.isDirectory || backupDir.mkdirs()) { "No se pudo crear la carpeta de backups" }

            val sanitizedName = app.name.replace(UNSAFE_FILENAME_CHARS, "_").trim('.').ifBlank { app.packageName }
            val sanitizedVersion = app.versionName.replace(UNSAFE_FILENAME_CHARS, "_").trim('.').ifBlank { "1" }

            val splitPaths = freshAppInfo?.splitSourceDirs?.map { File(it) }?.filter { it.exists() }.orEmpty()

            val target = if (splitPaths.isNotEmpty()) {
                val bundleTarget = FileUtils.uniqueTargetFile(backupDir, "${sanitizedName}_v${sanitizedVersion}.apks")
                try {
                    ZipFile(bundleTarget).use { zip ->
                        val params = ZipParameters().apply {
                            compressionMethod = CompressionMethod.STORE
                        }
                        zip.addFile(baseSource, ZipParameters(params).apply { fileNameInZip = "base.apk" })
                        splitPaths.forEachIndexed { idx, split ->
                            coroutineContext.ensureActive()
                            val name = split.name.ifBlank { "split_$idx.apk" }
                            zip.addFile(split, ZipParameters(params).apply { fileNameInZip = name })
                        }
                    }
                    bundleTarget
                } catch (t: Throwable) {
                    runCatching { bundleTarget.delete() }
                    throw t
                }
            } else {
                val apkTarget = FileUtils.uniqueTargetFile(backupDir, "${sanitizedName}_v${sanitizedVersion}.apk")
                FileUtils.streamCopyFile(baseSource, apkTarget)
                apkTarget
            }
            MediaScannerHelper.scanFile(context, target)
            target
        }
    }
}
