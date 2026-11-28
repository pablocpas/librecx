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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.librecx.explorer.BuildConfig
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
                title = { Text("Ajustes") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver")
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
                SettingsSectionCard(title = "Apariencia (Material 3)") {
                    Text("Tema", style = MaterialTheme.typography.labelLarge)
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(selected = settings.themeMode == mode, onClick = { onThemeModeChange(mode) }, label = { Text(mode.label) })
                        }
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        Spacer(modifier = Modifier.height(8.dp))
                        SettingsSwitchRow(
                            title = "Color dinámico (Material You)",
                            subtitle = "Adapta los colores al fondo de pantalla del sistema",
                            checked = settings.dynamicColor,
                            onCheckedChange = onDynamicColorChange
                        )
                    }
                }
            }

            item {
                SettingsSectionCard(title = "Aplicaciones integradas") {
                    SettingsSwitchRow("Visor de imágenes", "Zoom, rotación, presentación y EXIF", settings.useInternalImageViewer, onInternalImageViewerChange)
                    SettingsSwitchRow("Reproductor de vídeo (Media3)", "Velocidad, doble toque ±10s y ajuste de pantalla", settings.useInternalVideoPlayer, onInternalVideoPlayerChange)
                    SettingsSwitchRow("Reproductor de música (Media3)", "Lista de pistas, repetir, aleatorio y velocidad", settings.useInternalMusicPlayer, onInternalMusicPlayerChange)
                    SettingsSwitchRow("Editor de texto y código", "Búsqueda, codificación y ajuste de línea", settings.useInternalTextEditor, onInternalTextEditorChange)
                }
            }

            item {
                SettingsSectionCard(title = "Papelera de reciclaje") {
                    SettingsSwitchRow("Usar papelera por defecto", "Guarda los archivos borrados antes de eliminarlos definitivamente", settings.useRecycleBin, onUseRecycleBinChange)
                    SettingsSwitchRow("Mostrar confirmación al mover", "Pide confirmación antes de enviar archivos a la papelera", settings.showRecycleConfirmation, onShowRecycleConfirmChange)
                }
            }

            item {
                SettingsSectionCard(title = "Explorador de archivos") {
                    Text("Vista predeterminada", style = MaterialTheme.typography.labelLarge)
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ViewMode.entries.forEach { mode ->
                            FilterChip(selected = settings.viewMode == mode, onClick = { onViewModeChange(mode) }, label = { Text(mode.label) })
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    SettingsSwitchRow("Mostrar archivos ocultos", "Muestra archivos y carpetas que empiezan por punto (.)", settings.showHiddenFiles, onShowHiddenChange)
                    SettingsSwitchRow("Mostrar miniaturas", "Miniaturas de imágenes y fotogramas de vídeo", settings.showThumbnails, onShowThumbnailsChange)
                    SettingsSwitchRow("Ocultar nombres en cuadrícula", "Vista limpia de galería en modo cuadrícula", settings.hideGridFilename, onHideGridFilenameChange)
                    SettingsSwitchRow("Carpetas primero", "Coloca siempre los directorios al principio", settings.foldersFirst, onFoldersFirstChange)
                }
            }

            item {
                SettingsSectionCard(title = "Permisos de almacenamiento") {
                    Text(
                        text = if (hasAllFilesAccess) "Acceso completo a todos los archivos: Concedido"
                        else "Acceso completo: No concedido (modo MediaStore + SAF activo)",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(onClick = onRequestAllFilesAccess) { Text("Gestionar permiso en el sistema") }
                }
            }

            item {
                SettingsSectionCard(title = "Acerca de LibreCX") {
                    Text("LibreCX v${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Alternativa de código abierto (Apache 2.0) con paridad técnica completa respecto a CX File Explorer, construida con Kotlin, Jetpack Compose, Material 3, Media3 ExoPlayer, SMBJ, JSch, OkHttp y Apache Commons Compress. Sin anuncios ni rastreadores.",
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
