package org.librecx.explorer.data.repository

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import org.librecx.explorer.data.model.TrashEntry
import java.io.File
import java.util.UUID

class RecycleBinRepository(private val trashRootDir: File) {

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

    private fun loadManifestLocked(): MutableList<TrashEntry> {
        ensureDirs()
        if (!manifestFile.exists()) return mutableListOf()
        return runCatching {
            json.decodeFromString<List<TrashEntry>>(manifestFile.readText()).toMutableList()
        }.getOrElse { mutableListOf() }
    }

    private fun saveManifestLocked(entries: List<TrashEntry>) {
        ensureDirs()
        manifestFile.writeText(json.encodeToString(entries))
    }

    suspend fun listTrash(): List<TrashEntry> = withContext(Dispatchers.IO) {
        synchronized(this@RecycleBinRepository) {
            val entries = loadManifestLocked()
            val valid = entries.filter { File(itemsDir, it.trashedFileName).exists() }
            if (valid.size != entries.size) {
                saveManifestLocked(valid)
            }
            valid.sortedByDescending { it.deletedAtMillis }
        }
    }

    suspend fun totalTrashSize(): Long = withContext(Dispatchers.IO) {
        listTrash().sumOf { it.sizeBytes }
    }

    suspend fun moveToTrash(files: List<File>): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            synchronized(this@RecycleBinRepository) {
                ensureDirs()
                val manifest = loadManifestLocked()
                var movedCount = 0
                for (source in files) {
                    if (!source.exists()) continue
                    // Do not trash files already inside trash directory
                    val trashCanon = trashRootDir.canonicalPath
                    val srcCanon = source.canonicalPath
                    if (srcCanon == trashCanon || srcCanon.startsWith(trashCanon + File.separator)) continue
                    val id = UUID.randomUUID().toString()
                    val safeFileName = "${id}_${source.name}"
                    val target = File(itemsDir, safeFileName)
                    val size = if (source.isDirectory) FileUtils.calculateDirectorySize(source).first else source.length()
                    val isDir = source.isDirectory

                    val moved = source.renameTo(target)
                    if (!moved) {
                        if (isDir) {
                            source.copyRecursively(target, overwrite = true)
                            source.deleteRecursively()
                        } else {
                            source.copyTo(target, overwrite = true)
                            source.delete()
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
                saveManifestLocked(manifest)
                movedCount
            }
        }
    }

    suspend fun restore(entry: TrashEntry): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            synchronized(this@RecycleBinRepository) {
                val trashed = File(itemsDir, entry.trashedFileName)
                check(trashed.exists()) { "El archivo en la papelera ya no existe" }
                val originalFile = File(entry.originalPath)
                val parent = originalFile.parentFile ?: error("Ruta de restauración no válida")
                if (!parent.exists()) parent.mkdirs()
                val destination = FileUtils.uniqueTargetFile(parent, originalFile.name)

                val moved = trashed.renameTo(destination)
                if (!moved) {
                    if (trashed.isDirectory) {
                        trashed.copyRecursively(destination, overwrite = false)
                        trashed.deleteRecursively()
                    } else {
                        trashed.copyTo(destination, overwrite = false)
                        trashed.delete()
                    }
                }

                val updated = loadManifestLocked().filterNot { it.id == entry.id }
                saveManifestLocked(updated)
                destination
            }
        }
    }

    suspend fun deletePermanently(entry: TrashEntry): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            synchronized(this@RecycleBinRepository) {
                val trashed = File(itemsDir, entry.trashedFileName)
                if (trashed.exists()) {
                    if (trashed.isDirectory) trashed.deleteRecursively() else trashed.delete()
                }
                val updated = loadManifestLocked().filterNot { it.id == entry.id }
                saveManifestLocked(updated)
            }
        }
    }

    suspend fun emptyTrash(): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            synchronized(this@RecycleBinRepository) {
                val manifest = loadManifestLocked()
                val count = manifest.size
                itemsDir.listFiles()?.forEach { child ->
                    if (child.isDirectory) child.deleteRecursively() else child.delete()
                }
                saveManifestLocked(emptyList())
                count
            }
        }
    }
}
