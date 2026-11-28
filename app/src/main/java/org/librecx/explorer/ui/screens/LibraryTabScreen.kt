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
import org.librecx.explorer.data.model.LibraryCategory
import org.librecx.explorer.data.model.LibraryCategorySummary
import org.librecx.explorer.data.repository.FileUtils
import org.librecx.explorer.ui.components.CxDashboardTile
import org.librecx.explorer.ui.components.CxIcons

@Composable
fun LibraryTabScreen(
    summaries: List<LibraryCategorySummary>,
    onSelectCategory: (LibraryCategory) -> Unit
) {
    val summaryMap = remember(summaries) { summaries.associateBy { it.category } }

    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        items(LibraryCategory.entries, key = { it.name }) { category ->
            val summary = summaryMap[category]
            val subtitle = if (summary != null) {
                FileUtils.formatSize(summary.totalBytes)
            } else {
                "—"
            }
            val badge = summary?.count?.takeIf { it > 0 }?.let { count ->
                if (count > 999) "999+" else count.toString()
            }
            CxDashboardTile(
                title = stringResource(category.titleRes),
                subtitle = subtitle,
                badge = badge,
                iconContent = { CxIcons.LibraryCategoryIcon(category) },
                onClick = { onSelectCategory(category) }
            )
        }
    }
}
