package org.librecx.explorer.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.librecx.explorer.R
import org.librecx.explorer.data.model.AppSettings
import org.librecx.explorer.data.model.FtpServerState
import org.librecx.explorer.data.model.NetworkServerMode
import java.security.SecureRandom

/**
 * Dedicated CX Explorer "Access from network" screen modernized in Material 3:
 * Supports both Wi-Fi FTP Server (Windows Explorer / FileZilla) AND Web HTTP Server (any browser + streaming + upload).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccessFromNetworkScreen(
    settings: AppSettings,
    ftpState: FtpServerState,
    onBack: () -> Unit,
    onToggleServer: (mode: NetworkServerMode, port: Int, anonymous: Boolean, user: String, pass: String, readOnly: Boolean) -> Unit,
    onSaveConfig: (port: Int, anonymous: Boolean, user: String, pass: String, readOnly: Boolean) -> Unit,
    onCopiedUrl: (String) -> Unit
) {
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val addressCopiedMsg = stringResource(R.string.pc_address_copied)

    var serverMode by remember(ftpState.mode) { mutableStateOf(ftpState.mode) }
    var portText by remember(settings.ftpPort, ftpState.isRunning) {
        mutableStateOf(
            if (ftpState.isRunning) ftpState.port.toString()
            else if (serverMode == NetworkServerMode.HTTP) "8080" else settings.ftpPort.toString()
        )
    }
    var anonymous by remember(settings.ftpAnonymous) { mutableStateOf(settings.ftpAnonymous) }
    var username by remember(settings.ftpUsername) { mutableStateOf(settings.ftpUsername) }
    var password by remember(settings.ftpPassword) { mutableStateOf(settings.ftpPassword) }
    var readOnly by remember(settings.ftpReadOnly) { mutableStateOf(settings.ftpReadOnly) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.pc_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = if (ftpState.isRunning) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    }
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(72.dp)
                                .clip(CircleShape)
                                .background(
                                    if (ftpState.isRunning) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.surfaceContainerHigh
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WifiTethering,
                                contentDescription = null,
                                tint = if (ftpState.isRunning) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(38.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = if (ftpState.isRunning) {
                                stringResource(R.string.pc_service_active, stringResource(ftpState.mode.labelRes))
                            } else {
                                stringResource(R.string.pc_service_stopped)
                            },
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (ftpState.isRunning) {
                                if (ftpState.mode == NetworkServerMode.HTTP) {
                                    stringResource(R.string.pc_http_running_desc, ftpState.activeConnections)
                                } else {
                                    stringResource(R.string.pc_ftp_running_desc, ftpState.activeConnections)
                                }
                            } else {
                                stringResource(R.string.pc_idle_desc)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        if (ftpState.isRunning) {
                            Spacer(modifier = Modifier.height(16.dp))
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surface
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = ftpState.url,
                                            style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace),
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = if (ftpState.anonymous) {
                                                if (ftpState.readOnly) {
                                                    stringResource(R.string.pc_anonymous_readonly)
                                                } else {
                                                    stringResource(R.string.pc_anonymous_readwrite)
                                                }
                                            } else {
                                                stringResource(R.string.pc_credentials_line, ftpState.username, ftpState.password)
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(onClick = {
                                        clipboard.setText(AnnotatedString(ftpState.url))
                                        onCopiedUrl(addressCopiedMsg)
                                    }) {
                                        Icon(Icons.Rounded.ContentCopy, contentDescription = stringResource(R.string.pc_copy_url))
                                    }
                                }
                            }
                        }

                        ftpState.errorMessage?.let { err ->
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        }

                        Spacer(modifier = Modifier.height(18.dp))
                        Button(
                            onClick = {
                                val fallbackPort = if (serverMode == NetworkServerMode.HTTP) 8080 else 2121
                                onToggleServer(
                                    serverMode,
                                    portText.toIntOrNull() ?: fallbackPort,
                                    anonymous,
                                    username,
                                    password,
                                    readOnly
                                )
                            },
                            colors = if (ftpState.isRunning) {
                                ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                            } else {
                                ButtonDefaults.buttonColors()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(stringResource(if (ftpState.isRunning) R.string.pc_stop_service else R.string.pc_start_service))
                        }
                    }
                }
            }

            // Configuration options (disabled while server is active, matching CX UX clarity)
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.pc_protocol_options),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            NetworkServerMode.entries.forEachIndexed { idx, mode ->
                                SegmentedButton(
                                    selected = serverMode == mode,
                                    enabled = !ftpState.isRunning,
                                    onClick = {
                                        serverMode = mode
                                        if (mode == NetworkServerMode.HTTP && portText == settings.ftpPort.toString()) {
                                            portText = "8080"
                                        } else if (mode == NetworkServerMode.FTP && portText == "8080") {
                                            portText = settings.ftpPort.toString()
                                        }
                                    },
                                    shape = SegmentedButtonDefaults.itemShape(idx, NetworkServerMode.entries.size)
                                ) { Text(stringResource(mode.labelRes)) }
                            }
                        }
                        OutlinedTextField(
                            value = portText,
                            onValueChange = { portText = it.filter(Char::isDigit) },
                            label = { Text(stringResource(R.string.pc_port_label)) },
                            enabled = !ftpState.isRunning,
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.pc_anonymous_access), style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    stringResource(R.string.pc_anonymous_access_sub),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = anonymous,
                                enabled = !ftpState.isRunning,
                                onCheckedChange = { anonymous = it }
                            )
                        }
                        if (!anonymous) {
                            OutlinedTextField(
                                value = username,
                                onValueChange = { username = it },
                                label = { Text(stringResource(R.string.net_username)) },
                                enabled = !ftpState.isRunning,
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(
                                    value = password,
                                    onValueChange = { password = it },
                                    label = { Text(stringResource(R.string.net_password)) },
                                    enabled = !ftpState.isRunning,
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Password,
                                        autoCorrectEnabled = false
                                    ),
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                IconButton(
                                    enabled = !ftpState.isRunning,
                                    onClick = {
                                        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghjkmnpqrstuvwxyz23456789"
                                        val rng = SecureRandom()
                                        password = (1..8).map { chars[rng.nextInt(chars.length)] }.joinToString("")
                                    }
                                ) {
                                    Icon(Icons.Rounded.Shuffle, contentDescription = stringResource(R.string.pc_random_password))
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.pc_readonly_mode), style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    stringResource(R.string.pc_readonly_mode_sub),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = readOnly,
                                enabled = !ftpState.isRunning,
                                onCheckedChange = { readOnly = it }
                            )
                        }
                        if (!ftpState.isRunning) {
                            FilledTonalButton(
                                onClick = {
                                    val fallbackPort = if (serverMode == NetworkServerMode.HTTP) 8080 else 2121
                                    onSaveConfig(
                                        (portText.toIntOrNull() ?: fallbackPort).coerceIn(1025, 65535),
                                        anonymous,
                                        username,
                                        password,
                                        readOnly
                                    )
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(stringResource(R.string.pc_save_config))
                            }
                        }
                    }
                }
            }
        }
    }
}
