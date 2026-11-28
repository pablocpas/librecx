package org.librecx.explorer.data.repository

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.lingala.zip4j.ZipFile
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

/**
 * Multi-format archive engine with full CX File Explorer parity:
 * - ZIP (creation & extraction, including AES-256 / Standard password protection via zip4j)
 * - 7Z (browsing & extraction via Apache Commons Compress + Tukaani XZ/LZMA2)
 * - TAR, TAR.GZ / TGZ, TAR.BZ2, TAR.XZ, GZ, BZ2, XZ
 * - Built-in Zip Slip / Path Traversal protection on all archive formats.
 */
object ArchiveEngine {

    private val supportedArchiveExts = setOf("zip", "7z", "tar", "tgz", "gz", "bz2", "xz")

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
        runCatching {
            val target = if (destinationZip.exists()) {
                FileUtils.uniqueTargetFile(destinationZip.parentFile!!, destinationZip.name)
            } else {
                destinationZip
            }
            val zipFile = if (!password.isNullOrEmpty()) {
                ZipFile(target, password.toCharArray())
            } else {
                ZipFile(target)
            }
            val params = ZipParameters().apply {
                if (!password.isNullOrEmpty()) {
                    isEncryptFiles = true
                    encryptionMethod = EncryptionMethod.AES
                    aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256
                }
            }
            for (source in sources) {
                if (!source.exists()) continue
                if (source.isDirectory) {
                    zipFile.addFolder(source, params)
                } else {
                    zipFile.addFile(source, params)
                }
            }
            target
        }
    }

    suspend fun listEntries(archiveFile: File, password: String? = null): Result<List<ArchiveEntryInfo>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val lower = archiveFile.name.lowercase(Locale.ROOT)
                when {
                    lower.endsWith(".zip") -> {
                        val zf = if (!password.isNullOrEmpty()) ZipFile(archiveFile, password.toCharArray()) else ZipFile(archiveFile)
                        zf.fileHeaders.map { h ->
                            ArchiveEntryInfo(
                                name = h.fileName,
                                isDirectory = h.isDirectory,
                                size = h.uncompressedSize.coerceAtLeast(0L),
                                compressedSize = h.compressedSize.coerceAtLeast(0L),
                                isEncrypted = h.isEncrypted
                            )
                        }
                    }

                    lower.endsWith(".7z") -> {
                        val builder = SevenZFile.builder().setFile(archiveFile)
                        if (!password.isNullOrEmpty()) builder.setPassword(password.toCharArray())
                        builder.get().use { sz ->
                            sz.entries.map { e ->
                                ArchiveEntryInfo(
                                    name = e.name,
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
                                list.add(
                                    ArchiveEntryInfo(
                                        name = entry.name,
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
                }.sortedWith(compareByDescending<ArchiveEntryInfo> { it.isDirectory }.thenBy { it.name.lowercase() })
            }
        }

    suspend fun extract(
        archiveFile: File,
        destinationDir: File,
        password: String? = null
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            if (!destinationDir.exists()) destinationDir.mkdirs()
            val canonicalDest = destinationDir.canonicalPath
            val lower = archiveFile.name.lowercase(Locale.ROOT)

            when {
                lower.endsWith(".zip") -> {
                    val zf = if (!password.isNullOrEmpty()) ZipFile(archiveFile, password.toCharArray()) else ZipFile(archiveFile)
                    // Verify every header against Zip Slip before extracting
                    for (header in zf.fileHeaders) {
                        verifySafeTarget(destinationDir, canonicalDest, header.fileName)
                    }
                    zf.extractAll(destinationDir.absolutePath)
                }

                lower.endsWith(".7z") -> {
                    val builder = SevenZFile.builder().setFile(archiveFile)
                    if (!password.isNullOrEmpty()) builder.setPassword(password.toCharArray())
                    builder.get().use { sz ->
                        var entry = sz.nextEntry
                        while (entry != null) {
                            val outFile = verifySafeTarget(destinationDir, canonicalDest, entry.name)
                            if (entry.isDirectory) {
                                outFile.mkdirs()
                            } else {
                                outFile.parentFile?.mkdirs()
                                BufferedOutputStream(FileOutputStream(outFile)).use { bos ->
                                    val buf = ByteArray(8192)
                                    while (true) {
                                        val r = sz.read(buf)
                                        if (r <= 0) break
                                        bos.write(buf, 0, r)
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
                            val outFile = verifySafeTarget(destinationDir, canonicalDest, entry.name)
                            if (entry.isDirectory) {
                                outFile.mkdirs()
                            } else {
                                outFile.parentFile?.mkdirs()
                                BufferedOutputStream(FileOutputStream(outFile)).use { bos ->
                                    tar.copyTo(bos)
                                }
                            }
                            entry = tar.nextEntry
                        }
                    }
                }

                lower.endsWith(".gz") -> extractSingleCompressed(
                    GzipCompressorInputStream(BufferedInputStream(FileInputStream(archiveFile))),
                    File(destinationDir, archiveFile.nameWithoutExtension)
                )

                lower.endsWith(".bz2") -> extractSingleCompressed(
                    BZip2CompressorInputStream(BufferedInputStream(FileInputStream(archiveFile))),
                    File(destinationDir, archiveFile.nameWithoutExtension)
                )

                lower.endsWith(".xz") -> extractSingleCompressed(
                    XZCompressorInputStream(BufferedInputStream(FileInputStream(archiveFile))),
                    File(destinationDir, archiveFile.nameWithoutExtension)
                )

                else -> error("Formato de archivo no soportado: ${archiveFile.name}")
            }
            destinationDir
        }
    }

    private fun extractSingleCompressed(input: InputStream, outputFile: File) {
        input.use { ins ->
            outputFile.parentFile?.mkdirs()
            BufferedOutputStream(FileOutputStream(outputFile)).use { bos ->
                ins.copyTo(bos)
            }
        }
    }

    private fun openTarStream(file: File, lowerName: String): TarArchiveInputStream {
        val raw = BufferedInputStream(FileInputStream(file))
        val decompressed: InputStream = when {
            lowerName.endsWith(".tar.gz") || lowerName.endsWith(".tgz") -> GzipCompressorInputStream(raw)
            lowerName.endsWith(".tar.bz2") -> BZip2CompressorInputStream(raw)
            lowerName.endsWith(".tar.xz") -> XZCompressorInputStream(raw)
            else -> raw
        }
        return TarArchiveInputStream(decompressed)
    }

    private fun verifySafeTarget(destDir: File, canonicalDest: String, entryName: String): File {
        val outFile = File(destDir, entryName)
        val canonicalOut = outFile.canonicalPath
        check(canonicalOut == canonicalDest || canonicalOut.startsWith(canonicalDest + File.separator)) {
            "Entrada insegura detectada (Zip Slip): $entryName"
        }
        return outFile
    }
}
