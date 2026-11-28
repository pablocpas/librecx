package org.librecx.explorer.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.librecx.explorer.R
import org.librecx.explorer.data.model.BookmarkItem
import org.librecx.explorer.data.model.StorageVolumeInfo
import org.librecx.explorer.data.repository.FileUtils
import org.librecx.explorer.ui.components.CxDashboardTile
import org.librecx.explorer.ui.components.CxIcons

/**
 * Exact CX File Explorer Local tab shortcuts:
 * - Almacenamiento principal (+ Tarjeta SD / USB if mounted)
 * - Descargas
 * - Aplicaciones
 * - Papelera
 * (+ any user-pinned Favoritos)
 */
@Composable
fun LocalTabScreen(
    volumes: List<StorageVolumeInfo>,
    trashCount: Int,
    trashTotalBytes: Long,
    bookmarks: List<BookmarkItem>,
    onOpenVolume: (StorageVolumeInfo) -> Unit,
    onOpenPrimaryStorage: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenApps: () -> Unit,
    onOpenRecycleBin: () -> Unit,
    onOpenPath: (String) -> Unit
) {
    val primary = remember(volumes) { volumes.firstOrNull { it.isPrimary } ?: volumes.firstOrNull() }
    val removableVolumes = remember(volumes) { volumes.filter { !it.isPrimary } }

    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item(key = "main_storage") {
            CxDashboardTile(
                title = stringResource(R.string.label_storage),
                subtitle = primary?.let {
                    stringResource(R.string.local_free_space, FileUtils.formatSize(it.freeBytes))
                } ?: stringResource(R.string.local_internal),
                iconContent = { CxIcons.MainStorageIcon(usageFraction = primary?.usageFraction ?: 0.5f) },
                onClick = onOpenPrimaryStorage
            )
        }

        items(removableVolumes, key = { "vol_${it.id}" }) { vol ->
            CxDashboardTile(
                title = vol.name,
                subtitle = stringResource(R.string.local_free_space, FileUtils.formatSize(vol.freeBytes)),
                iconContent = { CxIcons.SdCardIcon() },
                onClick = { onOpenVolume(vol) }
            )
        }

        item(key = "downloads") {
            CxDashboardTile(
                title = stringResource(R.string.local_downloads),
                subtitle = stringResource(R.string.local_downloads_sub),
                iconContent = { CxIcons.DownloadsIcon() },
                onClick = onOpenDownloads
            )
        }

        item(key = "apps") {
            CxDashboardTile(
                title = stringResource(R.string.local_apps),
                subtitle = stringResource(R.string.local_apps_sub),
                iconContent = { CxIcons.AppsIcon() },
                onClick = onOpenApps
            )
        }

        item(key = "recycle_bin") {
            CxDashboardTile(
                title = stringResource(R.string.local_recycle_bin),
                subtitle = if (trashCount == 0) stringResource(R.string.local_recycle_empty) else FileUtils.formatSize(trashTotalBytes),
                badge = if (trashCount > 0) trashCount.toString() else null,
                iconContent = { CxIcons.RecycleBinIcon() },
                onClick = onOpenRecycleBin
            )
        }

        items(bookmarks, key = { "bm_${it.path}" }) { bm ->
            CxDashboardTile(
                title = bm.name,
                subtitle = stringResource(R.string.local_bookmark),
                iconContent = { CxIcons.BookmarkFolderIcon() },
                onClick = { onOpenPath(bm.path) }
            )
        }
    }
}
