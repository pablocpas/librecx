package org.librecx.explorer.ui.screens

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.librecx.explorer.BuildConfig
import org.librecx.explorer.R
import org.librecx.explorer.data.model.AppSettings
import org.librecx.explorer.data.model.ThemeMode
import org.librecx.explorer.data.model.ViewMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    hasAllFilesAccess: Boolean,
    onBack: () -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
    onDynamicColorChange: (Boolean) -> Unit,
    onViewModeChange: (ViewMode) -> Unit,
    onShowHiddenChange: (Boolean) -> Unit,
    onShowThumbnailsChange: (Boolean) -> Unit,
    onHideGridFilenameChange: (Boolean) -> Unit,
    onUseRecycleBinChange: (Boolean) -> Unit,
    onShowRecycleConfirmChange: (Boolean) -> Unit,
    onFoldersFirstChange: (Boolean) -> Unit,
    onInternalImageViewerChange: (Boolean) -> Unit,
    onInternalVideoPlayerChange: (Boolean) -> Unit,
    onInternalMusicPlayerChange: (Boolean) -> Unit,
    onInternalTextEditorChange: (Boolean) -> Unit,
    onRequestAllFilesAccess: () -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.action_settings)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                SettingsSectionCard(title = stringResource(R.string.settings_appearance)) {
                    Text(stringResource(R.string.settings_theme), style = MaterialTheme.typography.labelLarge)
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(selected = settings.themeMode == mode, onClick = { onThemeModeChange(mode) }, label = { Text(stringResource(mode.labelRes)) })
                        }
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        Spacer(modifier = Modifier.height(8.dp))
                        SettingsSwitchRow(
                            title = stringResource(R.string.settings_dynamic_color),
                            subtitle = stringResource(R.string.settings_dynamic_color_sub),
                            checked = settings.dynamicColor,
                            onCheckedChange = onDynamicColorChange
                        )
                    }
                }
            }

            item {
                SettingsSectionCard(title = stringResource(R.string.settings_builtin_apps)) {
                    SettingsSwitchRow(stringResource(R.string.settings_image_viewer), stringResource(R.string.settings_image_viewer_sub), settings.useInternalImageViewer, onInternalImageViewerChange)
                    SettingsSwitchRow(stringResource(R.string.settings_video_player), stringResource(R.string.settings_video_player_sub), settings.useInternalVideoPlayer, onInternalVideoPlayerChange)
                    SettingsSwitchRow(stringResource(R.string.settings_music_player), stringResource(R.string.settings_music_player_sub), settings.useInternalMusicPlayer, onInternalMusicPlayerChange)
                    SettingsSwitchRow(stringResource(R.string.settings_text_editor), stringResource(R.string.settings_text_editor_sub), settings.useInternalTextEditor, onInternalTextEditorChange)
                }
            }

            item {
                SettingsSectionCard(title = stringResource(R.string.settings_recycle_bin)) {
                    SettingsSwitchRow(stringResource(R.string.settings_use_recycle), stringResource(R.string.settings_use_recycle_sub), settings.useRecycleBin, onUseRecycleBinChange)
                    SettingsSwitchRow(stringResource(R.string.settings_recycle_confirm), stringResource(R.string.settings_recycle_confirm_sub), settings.showRecycleConfirmation, onShowRecycleConfirmChange)
                }
            }

            item {
                SettingsSectionCard(title = stringResource(R.string.settings_file_browser)) {
                    Text(stringResource(R.string.settings_default_view), style = MaterialTheme.typography.labelLarge)
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ViewMode.entries.forEach { mode ->
                            FilterChip(selected = settings.viewMode == mode, onClick = { onViewModeChange(mode) }, label = { Text(stringResource(mode.labelRes)) })
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    SettingsSwitchRow(stringResource(R.string.view_show_hidden), stringResource(R.string.settings_show_hidden_sub), settings.showHiddenFiles, onShowHiddenChange)
                    SettingsSwitchRow(stringResource(R.string.view_show_thumbnails), stringResource(R.string.settings_show_thumbnails_sub), settings.showThumbnails, onShowThumbnailsChange)
                    SettingsSwitchRow(stringResource(R.string.view_hide_grid_names), stringResource(R.string.settings_hide_grid_names_sub), settings.hideGridFilename, onHideGridFilenameChange)
                    SettingsSwitchRow(stringResource(R.string.view_folders_first), stringResource(R.string.settings_folders_first_sub), settings.foldersFirst, onFoldersFirstChange)
                }
            }

            item {
                SettingsSectionCard(title = stringResource(R.string.settings_storage_permissions)) {
                    Text(
                        text = if (hasAllFilesAccess) stringResource(R.string.settings_all_files_granted)
                        else stringResource(R.string.settings_all_files_denied),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(onClick = onRequestAllFilesAccess) { Text(stringResource(R.string.settings_manage_permission)) }
                }
            }

            item {
                SettingsSectionCard(title = stringResource(R.string.settings_about)) {
                    Text("${stringResource(R.string.app_name)} v${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.settings_about_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(title: String, content: @Composable () -> Unit) {
    Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
            Spacer(modifier = Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
