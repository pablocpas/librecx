package org.librecx.explorer.data.repository

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import org.librecx.explorer.data.model.TrashEntry
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.BasicFileAttributes
import java.util.UUID
import kotlin.coroutines.coroutineContext

class RecycleBinRepository(val trashRootDir: File) {

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    private val itemsDir: File get() = File(trashRootDir, "items")
    private val manifestFile: File get() = File(trashRootDir, "manifest.json")

    private fun ensureDirs() {
        if (!trashRootDir.exists()) trashRootDir.mkdirs()
        if (!itemsDir.exists()) itemsDir.mkdirs()
    }

    private fun safeTrashedFile(trashedFileName: String): File? {
        if (trashedFileName.isBlank() || trashedFileName.contains('/') || trashedFileName.contains('\\') ||
            trashedFileName == "." || trashedFileName == ".."
        ) return null
        val candidate = File(itemsDir, trashedFileName)
        val itemsCanon = runCatching { itemsDir.canonicalPath }.getOrNull() ?: return null
        val candCanon = runCatching { candidate.canonicalPath }.getOrNull() ?: return null
        return if (candCanon.startsWith(itemsCanon + File.separator)) candidate else null
    }

    private fun existsNoFollow(file: File): Boolean =
        runCatching { Files.exists(file.toPath(), LinkOption.NOFOLLOW_LINKS) }.getOrElse { file.exists() }

    private fun loadManifestLocked(): MutableList<TrashEntry> {
        ensureDirs()
        if (!manifestFile.exists()) return mutableListOf()
        return runCatching {
            json.decodeFromString<List<TrashEntry>>(manifestFile.readText()).toMutableList()
        }.getOrElse { mutableListOf() }
    }

    private fun saveManifestLocked(entries: List<TrashEntry>) {
        ensureDirs()
        val payload = json.encodeToString(entries).toByteArray(Charsets.UTF_8)
        val tempFile = File(trashRootDir, "manifest.json.tmp")
        FileOutputStream(tempFile).use { fos ->
            fos.write(payload)
            fos.flush()
            runCatching { fos.fd.sync() }
        }
        val moved = runCatching {
            Files.move(
                tempFile.toPath(),
                manifestFile.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING
            )
            true
        }.getOrElse {
            runCatching {
                Files.move(
                    tempFile.toPath(),
                    manifestFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING
                )
                true
            }.getOrDefault(false)
        }
        if (!moved) {
            manifestFile.writeBytes(payload)
            tempFile.delete()
        }
    }

    private fun copyNoFollow(source: File, target: File) {
        val attrs = Files.readAttributes(source.toPath(), BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
        if (attrs.isSymbolicLink) {
            val linkTarget = Files.readSymbolicLink(source.toPath())
            Files.createSymbolicLink(target.toPath(), linkTarget)
            return
        }
        if (!attrs.isDirectory) {
            source.copyTo(target, overwrite = false)
            return
        }
        if (!target.exists() && !target.mkdirs()) {
            throw IOException("Could not create trash directory ${target.name}")
        }
        val stack = ArrayDeque<Pair<java.nio.file.Path, File>>()
        stack.add(source.toPath() to target)
        while (stack.isNotEmpty()) {
            val (srcPath, dstDir) = stack.removeLast()
            Files.newDirectoryStream(srcPath).use { entries ->
                for (child in entries) {
                    val childAttrs = Files.readAttributes(child, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
                    if (childAttrs.isSymbolicLink) continue
                    val childName = child.fileName?.toString() ?: continue
                    val childTarget = File(dstDir, childName)
                    if (childAttrs.isDirectory) {
                        if (!childTarget.exists() && !childTarget.mkdirs()) {
                            throw IOException("Could not create subdirectory $childName")
                        }
                        stack.add(child to childTarget)
                    } else if (childAttrs.isRegularFile) {
                        child.toFile().copyTo(childTarget, overwrite = false)
                    }
                }
            }
        }
    }

    suspend fun listTrash(): List<TrashEntry> = withContext(Dispatchers.IO) {
        synchronized(this@RecycleBinRepository) {
            val entries = loadManifestLocked()
            val valid = entries.filter { entry ->
                val f = safeTrashedFile(entry.trashedFileName)
                f != null && existsNoFollow(f)
            }
            if (valid.size != entries.size) {
                saveManifestLocked(valid)
            }
            valid.sortedByDescending { it.deletedAtMillis }
        }
    }

    suspend fun totalTrashSize(): Long = listTrash().sumOf { it.sizeBytes }

    suspend fun moveToTrash(files: List<File>): Result<Int> = withContext(Dispatchers.IO) {
        FileUtils.runCatchingCancellable {
            synchronized(this@RecycleBinRepository) {
                ensureDirs()
                val manifest = loadManifestLocked()
                val trashCanon = trashRootDir.canonicalPath
                var movedCount = 0
                try {
                    for (source in files) {
                        coroutineContext.ensureActive()
                        if (!existsNoFollow(source)) continue
                        val srcCanon = source.canonicalPath
                        // Never trash anything inside trashRootDir OR any ancestor directory containing trashRootDir!
                        val srcPrefix = if (srcCanon == File.separator) File.separator else srcCanon + File.separator
                        if (srcCanon == trashCanon ||
                            srcCanon.startsWith(trashCanon + File.separator) ||
                            trashCanon.startsWith(srcPrefix)
                        ) {
                            continue
                        }
                        val id = UUID.randomUUID().toString()
                        // Use short UUID-based filename to avoid ENAMETOOLONG (>255 UTF-8 bytes)
                        val ext = source.name.substringAfterLast('.', "").take(16).filter { it.isLetterOrDigit() }
                        val safeFileName = if (ext.isNotEmpty() && !source.isDirectory) "$id.$ext" else id
                        val target = File(itemsDir, safeFileName)
                        val isDir = !Files.isSymbolicLink(source.toPath()) && source.isDirectory
                        val size = if (isDir) FileUtils.calculateDirectorySize(source).first else source.length()

                        val moved = source.renameTo(target)
                        if (!moved) {
                            try {
                                copyNoFollow(source, target)
                                check(FileUtils.deleteRecursivelyNoFollow(source)) {
                                    "Failed to remove original after copying to trash: ${source.name}"
                                }
                            } catch (t: Throwable) {
                                FileUtils.deleteRecursivelyNoFollow(target)
                                throw t
                            }
                        }

                        manifest.add(
                            TrashEntry(
                                id = id,
                                originalPath = source.absolutePath,
                                originalName = source.name,
                                trashedFileName = safeFileName,
                                isDirectory = isDir,
                                sizeBytes = size,
                                deletedAtMillis = System.currentTimeMillis()
                            )
                        )
                        movedCount++
                    }
                } finally {
                    // Persist any successfully moved items even if a later file in the batch fails!
                    if (movedCount > 0) {
                        saveManifestLocked(manifest)
                    }
                }
                movedCount
            }
        }
    }

    suspend fun restore(entry: TrashEntry): Result<File> = withContext(Dispatchers.IO) {
        FileUtils.runCatchingCancellable {
            synchronized(this@RecycleBinRepository) {
                val trashed = safeTrashedFile(entry.trashedFileName)
                    ?: error("Ruta de papelera no válida")
                check(existsNoFollow(trashed)) { "El archivo en la papelera ya no existe" }
                val originalFile = File(entry.originalPath)
                val parent = originalFile.parentFile ?: error("Ruta de restauración no válida")
                if (!parent.exists()) {
                    check(parent.mkdirs()) { "No se pudo crear la carpeta de destino" }
                }
                check(parent.isDirectory) { "La ruta de restauración no es una carpeta" }
                val destination = FileUtils.uniqueTargetFile(parent, originalFile.name)

                val moved = trashed.renameTo(destination)
                if (!moved) {
                    try {
                        copyNoFollow(trashed, destination)
                        check(FileUtils.deleteRecursivelyNoFollow(trashed)) {
                            "No se pudo limpiar el archivo restaurado de la papelera"
                        }
                    } catch (t: Throwable) {
                        FileUtils.deleteRecursivelyNoFollow(destination)
                        throw t
                    }
                }

                val updated = loadManifestLocked().filterNot { it.id == entry.id }
                saveManifestLocked(updated)
                destination
            }
        }
    }

    suspend fun deletePermanently(entry: TrashEntry): Result<Unit> = withContext(Dispatchers.IO) {
        FileUtils.runCatchingCancellable {
            synchronized(this@RecycleBinRepository) {
                val trashed = safeTrashedFile(entry.trashedFileName)
                if (trashed != null && existsNoFollow(trashed)) {
                    check(FileUtils.deleteRecursivelyNoFollow(trashed)) {
                        "No se pudo eliminar permanentemente ${entry.originalName}"
                    }
                }
                val updated = loadManifestLocked().filterNot { it.id == entry.id }
                saveManifestLocked(updated)
            }
        }
    }

    suspend fun emptyTrash(): Result<Int> = withContext(Dispatchers.IO) {
        FileUtils.runCatchingCancellable {
            synchronized(this@RecycleBinRepository) {
                val manifest = loadManifestLocked()
                var deletedCount = 0
                val remaining = mutableListOf<TrashEntry>()
                for (entry in manifest) {
                    val trashed = safeTrashedFile(entry.trashedFileName)
                    if (trashed == null || !existsNoFollow(trashed) || FileUtils.deleteRecursivelyNoFollow(trashed)) {
                        deletedCount++
                    } else {
                        remaining.add(entry)
                    }
                }
                // Also clean any stray orphaned files in itemsDir not tracked in remaining
                val keptNames = remaining.map { it.trashedFileName }.toSet()
                itemsDir.listFiles()?.forEach { child ->
                    if (child.name !in keptNames) {
                        FileUtils.deleteRecursivelyNoFollow(child)
                    }
                }
                saveManifestLocked(remaining)
                deletedCount
            }
        }
    }
}
