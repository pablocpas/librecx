package org.librecx.explorer.data.repository

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.model.FileHeader
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.AesKeyStrength
import net.lingala.zip4j.model.enums.EncryptionMethod
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream
import org.librecx.explorer.data.model.ArchiveEntryInfo
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.Locale
import kotlin.coroutines.coroutineContext

/**
 * Multi-format archive engine with full CX File Explorer parity:
 * - ZIP (creation & extraction, including AES-256 / Standard password protection via zip4j)
 * - 7Z (browsing & extraction via Apache Commons Compress + Tukaani XZ/LZMA2)
 * - TAR, TAR.GZ / TGZ, TAR.BZ2, TAR.XZ, GZ, BZ2, XZ
 * - Built-in Zip Slip / Symlink Escape / Zip Bomb protection and cooperative cancellation on all formats.
 */
object ArchiveEngine {

    private val supportedArchiveExts = setOf("zip", "7z", "tar", "tgz", "gz", "bz2", "xz")
    private const val MAX_EXTRACTED_ENTRIES = 100_000
    private const val MAX_EXTRACTED_BYTES = 16L * 1024L * 1024L * 1024L // 16 GB safety ceiling

    fun isSupportedArchive(name: String): Boolean {
        val lower = name.lowercase(Locale.ROOT)
        if (lower.endsWith(".tar.gz") || lower.endsWith(".tar.bz2") || lower.endsWith(".tar.xz")) return true
        return lower.substringAfterLast('.', "") in supportedArchiveExts
    }

    fun isZip(name: String): Boolean = name.lowercase(Locale.ROOT).endsWith(".zip")

    suspend fun compressToZip(
        sources: List<File>,
        destinationZip: File,
        password: String? = null
    ): Result<File> = withContext(Dispatchers.IO) {
        FileUtils.runCatchingCancellable {
            val validSources = sources.filter { it.exists() }
            require(validSources.isNotEmpty()) { "No hay archivos válidos para comprimir" }
            val parent = destinationZip.parentFile ?: File(".")
            val target = if (destinationZip.exists()) {
                FileUtils.uniqueTargetFile(parent, destinationZip.name)
            } else {
                destinationZip
            }
            val params = ZipParameters().apply {
                if (!password.isNullOrEmpty()) {
                    isEncryptFiles = true
                    encryptionMethod = EncryptionMethod.AES
                    aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256
                }
            }
            try {
                val zf = if (!password.isNullOrEmpty()) ZipFile(target, password.toCharArray()) else ZipFile(target)
                zf.use { zipFile ->
                    for (source in validSources) {
                        coroutineContext.ensureActive()
                        if (source.isDirectory) {
                            zipFile.addFolder(source, params)
                        } else {
                            zipFile.addFile(source, params)
                        }
                    }
                }
            } catch (t: Throwable) {
                runCatching { target.delete() }
                throw t
            }
            target
        }
    }

    suspend fun listEntries(archiveFile: File, password: String? = null): Result<List<ArchiveEntryInfo>> =
        withContext(Dispatchers.IO) {
            FileUtils.runCatchingCancellable {
                val lower = archiveFile.name.lowercase(Locale.ROOT)
                when {
                    lower.endsWith(".zip") -> {
                        val zf = if (!password.isNullOrEmpty()) ZipFile(archiveFile, password.toCharArray()) else ZipFile(archiveFile)
                        zf.use { zip ->
                            zip.fileHeaders.map { h ->
                                ArchiveEntryInfo(
                                    name = h.fileName.orEmpty(),
                                    isDirectory = h.isDirectory,
                                    size = h.uncompressedSize.coerceAtLeast(0L),
                                    compressedSize = h.compressedSize.coerceAtLeast(0L),
                                    isEncrypted = h.isEncrypted
                                )
                            }
                        }
                    }

                    lower.endsWith(".7z") -> {
                        val builder = SevenZFile.builder().setFile(archiveFile)
                        if (!password.isNullOrEmpty()) builder.setPassword(password.toCharArray())
                        builder.get().use { sz ->
                            sz.entries.mapNotNull { e ->
                                val name = e.name ?: return@mapNotNull null
                                ArchiveEntryInfo(
                                    name = name,
                                    isDirectory = e.isDirectory,
                                    size = e.size.coerceAtLeast(0L),
                                    compressedSize = 0L
                                )
                            }
                        }
                    }

                    lower.endsWith(".tar") || lower.endsWith(".tar.gz") || lower.endsWith(".tgz") ||
                        lower.endsWith(".tar.bz2") || lower.endsWith(".tar.xz") -> {
                        val list = mutableListOf<ArchiveEntryInfo>()
                        openTarStream(archiveFile, lower).use { tar ->
                            var entry = tar.nextEntry
                            while (entry != null) {
                                coroutineContext.ensureActive()
                                list.add(
                                    ArchiveEntryInfo(
                                        name = entry.name.orEmpty(),
                                        isDirectory = entry.isDirectory,
                                        size = entry.size.coerceAtLeast(0L),
                                        compressedSize = 0L
                                    )
                                )
                                entry = tar.nextEntry
                            }
                        }
                        list
                    }

                    lower.endsWith(".gz") || lower.endsWith(".bz2") || lower.endsWith(".xz") -> {
                        listOf(
                            ArchiveEntryInfo(
                                name = archiveFile.nameWithoutExtension,
                                isDirectory = false,
                                size = archiveFile.length(),
                                compressedSize = archiveFile.length()
                            )
                        )
                    }

                    else -> error("Formato de archivo no soportado: ${archiveFile.name}")
                }.sortedWith(compareByDescending<ArchiveEntryInfo> { it.isDirectory }.thenBy { it.name.lowercase(Locale.ROOT) })
            }
        }

    suspend fun extract(
        archiveFile: File,
        destinationDir: File,
        password: String? = null
    ): Result<File> = withContext(Dispatchers.IO) {
        FileUtils.runCatchingCancellable {
            if (!destinationDir.exists()) destinationDir.mkdirs()
            val canonicalDest = destinationDir.canonicalPath
            val lower = archiveFile.name.lowercase(Locale.ROOT)
            val copyBuf = ByteArray(65_536)
            var totalExtractedBytes = 0L
            var totalEntries = 0

            suspend fun copyBounded(input: InputStream, outputFile: File) {
                outputFile.parentFile?.mkdirs()
                BufferedOutputStream(FileOutputStream(outputFile)).use { bos ->
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(copyBuf)
                        if (read <= 0) break
                        totalExtractedBytes += read
                        check(totalExtractedBytes <= MAX_EXTRACTED_BYTES) {
                            "El archivo excede el límite seguro de descompresión"
                        }
                        bos.write(copyBuf, 0, read)
                    }
                }
            }

            when {
                lower.endsWith(".zip") -> {
                    val zf = if (!password.isNullOrEmpty()) ZipFile(archiveFile, password.toCharArray()) else ZipFile(archiveFile)
                    zf.use { zip ->
                        for (header in zip.fileHeaders) {
                            coroutineContext.ensureActive()
                            totalEntries++
                            check(totalEntries <= MAX_EXTRACTED_ENTRIES) { "Demasiadas entradas en el archivo" }
                            // Skip symlink entries to prevent two-stage Zip Slip escapes
                            if (isZipSymlink(header)) continue
                            val entryName = header.fileName ?: continue
                            val outFile = verifySafeTarget(destinationDir, canonicalDest, entryName)
                            if (header.isDirectory) {
                                outFile.mkdirs()
                            } else {
                                zip.getInputStream(header).use { zis ->
                                    copyBounded(zis, outFile)
                                }
                            }
                        }
                    }
                }

                lower.endsWith(".7z") -> {
                    val builder = SevenZFile.builder().setFile(archiveFile)
                    if (!password.isNullOrEmpty()) builder.setPassword(password.toCharArray())
                    builder.get().use { sz ->
                        var entry = sz.nextEntry
                        while (entry != null) {
                            coroutineContext.ensureActive()
                            totalEntries++
                            check(totalEntries <= MAX_EXTRACTED_ENTRIES) { "Demasiadas entradas en el archivo" }
                            val entryName = entry.name
                            if (!entryName.isNullOrBlank()) {
                                val outFile = verifySafeTarget(destinationDir, canonicalDest, entryName)
                                if (entry.isDirectory) {
                                    outFile.mkdirs()
                                } else {
                                    outFile.parentFile?.mkdirs()
                                    BufferedOutputStream(FileOutputStream(outFile)).use { bos ->
                                        while (true) {
                                            coroutineContext.ensureActive()
                                            val r = sz.read(copyBuf)
                                            if (r <= 0) break
                                            totalExtractedBytes += r
                                            check(totalExtractedBytes <= MAX_EXTRACTED_BYTES) {
                                                "El archivo excede el límite seguro de descompresión"
                                            }
                                            bos.write(copyBuf, 0, r)
                                        }
                                    }
                                }
                            }
                            entry = sz.nextEntry
                        }
                    }
                }

                lower.endsWith(".tar") || lower.endsWith(".tar.gz") || lower.endsWith(".tgz") ||
                    lower.endsWith(".tar.bz2") || lower.endsWith(".tar.xz") -> {
                    openTarStream(archiveFile, lower).use { tar ->
                        var entry = tar.nextEntry
                        while (entry != null) {
                            coroutineContext.ensureActive()
                            totalEntries++
                            check(totalEntries <= MAX_EXTRACTED_ENTRIES) { "Demasiadas entradas en el archivo" }
                            // Skip symlinks, hard links, device nodes and FIFOs
                            if (!entry.isDirectory && !entry.isFile) {
                                entry = tar.nextEntry
                                continue
                            }
                            val entryName = entry.name
                            if (!entryName.isNullOrBlank()) {
                                val outFile = verifySafeTarget(destinationDir, canonicalDest, entryName)
                                if (entry.isDirectory) {
                                    outFile.mkdirs()
                                } else {
                                    copyBounded(tar, outFile)
                                }
                            }
                            entry = tar.nextEntry
                        }
                    }
                }

                lower.endsWith(".gz") -> {
                    val outFile = verifySafeTarget(destinationDir, canonicalDest, archiveFile.nameWithoutExtension)
                    openSingleCompressor(archiveFile) { GzipCompressorInputStream(it, true) }.use { ins ->
                        copyBounded(ins, outFile)
                    }
                }

                lower.endsWith(".bz2") -> {
                    val outFile = verifySafeTarget(destinationDir, canonicalDest, archiveFile.nameWithoutExtension)
                    openSingleCompressor(archiveFile) { BZip2CompressorInputStream(it, true) }.use { ins ->
                        copyBounded(ins, outFile)
                    }
                }

                lower.endsWith(".xz") -> {
                    val outFile = verifySafeTarget(destinationDir, canonicalDest, archiveFile.nameWithoutExtension)
                    openSingleCompressor(archiveFile) { XZCompressorInputStream(it, true) }.use { ins ->
                        copyBounded(ins, outFile)
                    }
                }

                else -> error("Formato de archivo no soportado: ${archiveFile.name}")
            }
            destinationDir
        }
    }

    private fun isZipSymlink(header: FileHeader): Boolean {
        val extAttr = header.externalFileAttributes ?: return false
        if (extAttr.size < 4) return false
        val unixMode = ((extAttr[3].toInt() and 0xFF) shl 8) or (extAttr[2].toInt() and 0xFF)
        return (unixMode and 0xF000) == 0xA000
    }

    private fun openSingleCompressor(file: File, wrap: (InputStream) -> InputStream): InputStream {
        val raw = BufferedInputStream(FileInputStream(file))
        return try {
            wrap(raw)
        } catch (t: Throwable) {
            runCatching { raw.close() }
            throw t
        }
    }

    private fun openTarStream(file: File, lowerName: String): TarArchiveInputStream {
        val raw = BufferedInputStream(FileInputStream(file))
        return try {
            val decompressed: InputStream = when {
                lowerName.endsWith(".tar.gz") || lowerName.endsWith(".tgz") -> GzipCompressorInputStream(raw, true)
                lowerName.endsWith(".tar.bz2") -> BZip2CompressorInputStream(raw, true)
                lowerName.endsWith(".tar.xz") -> XZCompressorInputStream(raw, true)
                else -> raw
            }
            TarArchiveInputStream(decompressed)
        } catch (t: Throwable) {
            runCatching { raw.close() }
            throw t
        }
    }

    private fun verifySafeTarget(destDir: File, canonicalDest: String, entryName: String): File {
        val normalized = entryName.replace('\\', '/')
        check(!normalized.contains('\u0000')) { "Entrada insegura detectada (Zip Slip): $entryName" }
        val segments = normalized.split('/')
        check(segments.none { it == ".." }) { "Entrada insegura detectada (Zip Slip): $entryName" }
        val cleanRelative = normalized.trimStart('/')
        check(cleanRelative.isNotBlank() && cleanRelative != ".") { "Entrada insegura detectada (Zip Slip): $entryName" }
        val outFile = File(destDir, cleanRelative)
        val canonicalOut = outFile.canonicalPath
        val destPrefix = if (canonicalDest == File.separator) File.separator else canonicalDest + File.separator
        check(canonicalOut == canonicalDest || canonicalOut.startsWith(destPrefix)) {
            "Entrada insegura detectada (Zip Slip): $entryName"
        }
        return outFile
    }
}
