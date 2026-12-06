package org.librecx.explorer.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.TextButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.librecx.explorer.R
import org.librecx.explorer.data.model.DiscoveredHost
import org.librecx.explorer.data.model.FtpServerState
import org.librecx.explorer.data.model.NetworkLocation
import org.librecx.explorer.data.model.NetworkProtocol
import org.librecx.explorer.data.repository.IncomingContent
import org.librecx.explorer.data.repository.RemoteFileRepository
import java.io.File
import java.util.UUID
import org.librecx.explorer.ui.components.CxDashboardTile
import org.librecx.explorer.ui.components.CxIcons
import org.librecx.explorer.ui.theme.CatApksColor
import org.librecx.explorer.ui.theme.CatAppsColor
import org.librecx.explorer.ui.theme.CatArchivesColor
import org.librecx.explorer.ui.theme.CatDocumentsColor
import org.librecx.explorer.ui.theme.CatFolderColor
import org.librecx.explorer.ui.theme.CatImagesColor

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NetworkTabScreen(
    ftpState: FtpServerState,
    locations: List<NetworkLocation>,
    discoveredHosts: List<DiscoveredHost>,
    isScanningLan: Boolean,
    onOpenAccessFromNetwork: () -> Unit,
    onOpenLocation: (NetworkLocation) -> Unit,
    onDeleteLocation: (String) -> Unit,
    onSaveLocation: (NetworkLocation) -> Unit,
    onAddSafCloudProvider: () -> Unit,
    onScanLan: () -> Unit
) {
    var showNewLocationSheet by remember { mutableStateOf(false) }
    var editingLocation by remember { mutableStateOf<NetworkLocation?>(null) }
    var contextMenuLocation by remember { mutableStateOf<NetworkLocation?>(null) }
    var pendingDeleteLocation by remember { mutableStateOf<NetworkLocation?>(null) }
    var prefillHost by remember { mutableStateOf("") }
    var prefillProtocol by remember { mutableStateOf(NetworkProtocol.SMB) }
    var showRemoteFormDialog by remember { mutableStateOf(false) }

    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item(key = "access_from_network") {
            CxDashboardTile(
                title = stringResource(R.string.net_access_pc),
                subtitle = stringResource(if (ftpState.isRunning) R.string.action_active else R.string.net_ftp_server),
                badge = if (ftpState.isRunning) stringResource(R.string.net_on_badge) else null,
                iconContent = { CxIcons.AccessPcIcon() },
                onClick = onOpenAccessFromNetwork
            )
        }

        item(key = "new_location") {
            CxDashboardTile(
                title = stringResource(R.string.net_new_location),
                subtitle = stringResource(R.string.net_lan_cloud),
                iconContent = { CxIcons.AddLocationIcon() },
                onClick = { showNewLocationSheet = true }
            )
        }

        items(locations, key = { it.id }) { loc ->
            CxDashboardTile(
                title = loc.name,
                subtitle = stringResource(loc.protocol.labelRes),
                iconContent = { CxIcons.NetworkProtocolIcon(loc.protocol) },
                onClick = { onOpenLocation(loc) },
                onLongClick = { contextMenuLocation = loc }
            )
        }
    }

    contextMenuLocation?.let { loc ->
        ModalBottomSheet(onDismissRequest = { contextMenuLocation = null }) {
            Column(modifier = Modifier.padding(bottom = 24.dp)) {
                Text(loc.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
                HorizontalDivider()
                ListItem(
                    headlineContent = { Text(stringResource(R.string.action_open)) },
                    leadingContent = { Icon(Icons.Rounded.FolderOpen, null) },
                    modifier = Modifier.clickable { contextMenuLocation = null; onOpenLocation(loc) }
                )
                if (loc.protocol != NetworkProtocol.SAF_CLOUD) {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.net_edit_connection)) },
                        leadingContent = { Icon(Icons.Rounded.Edit, null) },
                        modifier = Modifier.clickable {
                            editingLocation = loc
                            contextMenuLocation = null
                            showRemoteFormDialog = true
                        }
                    )
                }
                ListItem(
                    headlineContent = { Text(stringResource(R.string.net_delete_location), color = MaterialTheme.colorScheme.error) },
                    leadingContent = { Icon(Icons.Rounded.Delete, null, tint = MaterialTheme.colorScheme.error) },
                    modifier = Modifier.clickable {
                        contextMenuLocation = null
                        pendingDeleteLocation = loc
                    }
                )
            }
        }
    }

    pendingDeleteLocation?.let { loc ->
        AlertDialog(
            onDismissRequest = { pendingDeleteLocation = null },
            title = { Text(stringResource(R.string.net_delete_location)) },
            text = { Text(loc.name) },
            confirmButton = {
                Button(
                    onClick = {
                        pendingDeleteLocation = null
                        onDeleteLocation(loc.id)
                    }
                ) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteLocation = null }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }

    if (showNewLocationSheet) {
        NewLocationPickerSheet(
            discoveredHosts = discoveredHosts,
            isScanningLan = isScanningLan,
            onScanLan = onScanLan,
            onPickRemoteProtocol = { protocol, host ->
                editingLocation = null
                prefillProtocol = protocol
                prefillHost = host
                showNewLocationSheet = false
                showRemoteFormDialog = true
            },
            onPickSafCloud = {
                showNewLocationSheet = false
                onAddSafCloudProvider()
            },
            onDismiss = { showNewLocationSheet = false }
        )
    }

    if (showRemoteFormDialog) {
        RemoteLocationFormDialog(
            existing = editingLocation,
            initialHost = prefillHost,
            initialProtocol = prefillProtocol,
            onSave = { loc ->
                onSaveLocation(loc)
                showRemoteFormDialog = false
                editingLocation = null
            },
            onDismiss = {
                showRemoteFormDialog = false
                editingLocation = null
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NewLocationPickerSheet(
    discoveredHosts: List<DiscoveredHost>,
    isScanningLan: Boolean,
    onScanLan: () -> Unit,
    onPickRemoteProtocol: (NetworkProtocol, String) -> Unit,
    onPickSafCloud: () -> Unit,
    onDismiss: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf(
        stringResource(R.string.net_tab_lan),
        stringResource(R.string.net_tab_remote),
        stringResource(R.string.net_tab_cloud)
    )

    // CX Explorer parity: auto-scan local Wi-Fi network as soon as the "Local network" tab is opened!
    LaunchedEffect(selectedTab) {
        if (selectedTab == 0 && discoveredHosts.isEmpty() && !isScanningLan) {
            onScanLan()
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 28.dp)
        ) {
            Text(stringResource(R.string.net_new_location), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
            PrimaryTabRow(selectedTabIndex = selectedTab) {
                tabs.forEachIndexed { idx, label ->
                    Tab(selected = selectedTab == idx, onClick = { selectedTab = idx }, text = { Text(label) })
                }
            }
            Spacer(modifier = Modifier.height(12.dp))

            when (selectedTab) {
                0 -> {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = onScanLan, enabled = !isScanningLan, modifier = Modifier.weight(1f)) {
                                if (isScanningLan) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(stringResource(R.string.net_scanning))
                                } else {
                                    Icon(Icons.Rounded.Radar, null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.net_scan_wifi))
                                }
                            }
                            OutlinedButton(onClick = { onPickRemoteProtocol(NetworkProtocol.SMB, "") }) { Text(stringResource(R.string.net_smb_manual)) }
                        }

                        if (discoveredHosts.isEmpty() && !isScanningLan) {
                            Text(
                                text = stringResource(R.string.net_lan_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            discoveredHosts.forEach { host ->
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    modifier = Modifier.fillMaxWidth().clickable {
                                        val proto = when {
                                            445 in host.openPorts -> NetworkProtocol.SMB
                                            22 in host.openPorts -> NetworkProtocol.SFTP
                                            21 in host.openPorts || 2121 in host.openPorts -> NetworkProtocol.FTP
                                            else -> NetworkProtocol.WEBDAV
                                        }
                                        onPickRemoteProtocol(proto, host.ipAddress)
                                    }
                                ) {
                                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Rounded.Computer, null, tint = MaterialTheme.colorScheme.primary)
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(host.hostName, style = MaterialTheme.typography.titleSmall)
                                            Text(
                                                stringResource(R.string.net_host_ports, host.ipAddress, host.openPorts.joinToString()),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                1 -> {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        listOf(
                            NetworkProtocol.SMB to R.string.net_smb_desc,
                            NetworkProtocol.SFTP to R.string.net_sftp_desc,
                            NetworkProtocol.FTP to R.string.net_ftp_desc,
                            NetworkProtocol.FTPS to R.string.net_ftps_desc,
                            NetworkProtocol.WEBDAV to R.string.net_webdav_desc
                        ).forEach { (proto, descRes) ->
                            val (icon, color) = protocolVisuals(proto)
                            ListItem(
                                headlineContent = { Text(stringResource(proto.labelRes)) },
                                supportingContent = { Text(stringResource(descRes)) },
                                leadingContent = { Icon(icon, null, tint = color) },
                                modifier = Modifier.clickable { onPickRemoteProtocol(proto, "") }
                            )
                        }
                    }
                }

                2 -> {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.net_cloud_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(onClick = onPickSafCloud, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Rounded.Cloud, null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.net_mount_cloud_saf))
                        }
                        OutlinedButton(onClick = { onPickRemoteProtocol(NetworkProtocol.WEBDAV, "") }, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.net_connect_nextcloud_webdav))
                        }
                    }
                }
            }
        }
    }
}

private fun protocolVisuals(protocol: NetworkProtocol): Pair<ImageVector, Color> = when (protocol) {
    NetworkProtocol.SMB -> Icons.Rounded.Lan to CatDocumentsColor
    NetworkProtocol.FTP -> Icons.Rounded.Dns to CatFolderColor
    NetworkProtocol.FTPS -> Icons.Rounded.Lock to CatArchivesColor
    NetworkProtocol.SFTP -> Icons.Rounded.Lock to CatAppsColor
    NetworkProtocol.WEBDAV -> Icons.Rounded.Cloud to CatImagesColor
    NetworkProtocol.SAF_CLOUD -> Icons.Rounded.Cloud to CatApksColor
}

/**
 * Material 3 Full-Screen Dialog matching CX File Explorer `dialog_server.xml` per protocol:
 * Uses a stable full-screen Scaffold + LazyColumn + imePadding() so typing in ANY field
 * (including Display name at the bottom) has ZERO AlertDialog relayout wobble/jitter!
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RemoteLocationFormDialog(
    existing: NetworkLocation?,
    initialHost: String,
    initialProtocol: NetworkProtocol,
    onSave: (NetworkLocation) -> Unit,
    onDismiss: () -> Unit
) {
    var protocol by remember { mutableStateOf(existing?.protocol ?: initialProtocol) }
    val initialHostDisplay = remember(existing, initialHost) {
        if (existing != null) {
            if (existing.protocol == NetworkProtocol.SMB && existing.basePath.trim('/').isNotEmpty() && !existing.host.contains('/')) {
                "${existing.host}/${existing.basePath.trim('/')}"
            } else {
                existing.host
            }
        } else {
            initialHost
        }
    }
    var host by remember { mutableStateOf(initialHostDisplay) }
    var portText by remember { mutableStateOf((existing?.port ?: initialProtocol.defaultPort).toString()) }
    var displayName by remember { mutableStateOf(existing?.name ?: "") }
    var domain by remember { mutableStateOf(existing?.domain ?: "") }
    var basePath by remember { mutableStateOf(existing?.basePath ?: "/") }
    var anonymous by remember { mutableStateOf(existing?.anonymous ?: false) }
    var username by remember { mutableStateOf(existing?.username ?: "") }
    var password by remember { mutableStateOf(existing?.password ?: "") }
    var showPassword by remember { mutableStateOf(false) }
    var privateKeyPath by remember { mutableStateOf(existing?.privateKeyPath ?: "") }
    var privateKeyPassphrase by remember { mutableStateOf(existing?.privateKeyPassphrase ?: "") }
    var useHttps by remember { mutableStateOf(existing?.useHttps ?: true) }
    var acceptSelfSigned by remember { mutableStateOf(existing?.acceptSelfSigned ?: false) }
    var ftpsImplicit by remember { mutableStateOf(existing?.ftpsImplicit ?: false) }
    var ftpPassive by remember { mutableStateOf(existing?.ftpPassive ?: true) }
    var encoding by remember { mutableStateOf(existing?.encoding ?: "UTF-8") }

    val selectable = remember {
        listOf(NetworkProtocol.SMB, NetworkProtocol.SFTP, NetworkProtocol.FTP, NetworkProtocol.FTPS, NetworkProtocol.WEBDAV)
    }

    val saveAction = {
        val parsed = RemoteFileRepository.parseHostInput(host, protocol)
        val resolvedUseHttps = parsed.useHttps ?: useHttps
        val parsedPort = parsed.port ?: portText.toIntOrNull()
        val resolvedPort = (parsedPort ?: when {
            protocol == NetworkProtocol.WEBDAV && !resolvedUseHttps -> 80
            protocol == NetworkProtocol.FTPS && ftpsImplicit -> 990
            else -> protocol.defaultPort
        }).coerceIn(1, 65535)
        val resolvedBasePath = when (protocol) {
            NetworkProtocol.SMB -> parsed.basePath
            NetworkProtocol.WEBDAV -> parsed.basePath
            else -> basePath.trim().ifBlank { parsed.basePath }.let { if (it.startsWith("/")) it else "/$it" }
        }
        onSave(
            NetworkLocation(
                id = existing?.id.orEmpty(),
                name = displayName.trim(),
                protocol = protocol,
                host = parsed.host,
                port = resolvedPort,
                domain = domain.trim(),
                shareName = parsed.shareName,
                username = username.trim(),
                password = password,
                privateKeyPath = privateKeyPath.trim(),
                privateKeyPassphrase = if (privateKeyPath.isBlank()) "" else privateKeyPassphrase,
                basePath = resolvedBasePath,
                useHttps = resolvedUseHttps,
                acceptSelfSigned = acceptSelfSigned,
                anonymous = anonymous && protocol != NetworkProtocol.SFTP,
                encoding = encoding,
                ftpsImplicit = ftpsImplicit,
                ftpPassive = ftpPassive
            )
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                TopAppBar(
                    title = {
                        val protocolLabel = stringResource(protocol.labelRes)
                        Text(
                            if (existing == null) stringResource(R.string.net_add_protocol, protocolLabel)
                            else stringResource(R.string.net_edit_protocol, protocolLabel)
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_cancel))
                        }
                    },
                    actions = {
                        FilledTonalButton(
                            onClick = saveAction,
                            enabled = host.trim().isNotEmpty(),
                            modifier = Modifier.padding(end = 12.dp)
                        ) {
                            Text(stringResource(R.string.action_save))
                        }
                    }
                )
            }
        ) { innerPadding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .imePadding()
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item(key = "protocol_picker") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        selectable.forEach { p ->
                            FilterChip(
                                selected = protocol == p,
                                onClick = {
                                    protocol = p
                                    portText = when {
                                        p == NetworkProtocol.WEBDAV && !useHttps -> "80"
                                        p == NetworkProtocol.FTPS && ftpsImplicit -> "990"
                                        else -> p.defaultPort.toString()
                                    }
                                },
                                label = { Text(p.name) }
                            )
                        }
                    }
                }

                if (protocol == NetworkProtocol.WEBDAV) {
                    item(key = "webdav_scheme") {
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            SegmentedButton(
                                selected = !useHttps,
                                onClick = { useHttps = false; if (portText == "443") portText = "80" },
                                shape = SegmentedButtonDefaults.itemShape(0, 2)
                            ) { Text("HTTP") }
                            SegmentedButton(
                                selected = useHttps,
                                onClick = { useHttps = true; if (portText == "80") portText = "443" },
                                shape = SegmentedButtonDefaults.itemShape(1, 2)
                            ) { Text("HTTPS") }
                        }
                    }
                }

                item(key = "host_field") {
                    val hostPlaceholder = stringResource(
                        when (protocol) {
                            NetworkProtocol.SMB -> R.string.net_host_hint_smb
                            NetworkProtocol.WEBDAV -> R.string.net_host_hint_webdav
                            else -> R.string.net_host_hint_generic
                        }
                    )
                    if (protocol == NetworkProtocol.SMB) {
                        OutlinedTextField(
                            value = host,
                            onValueChange = { host = it },
                            label = { Text(stringResource(R.string.net_host)) },
                            placeholder = { Text(hostPlaceholder) },
                            supportingText = { Text(stringResource(R.string.net_host_helper_smb)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = host,
                                onValueChange = { host = it },
                                label = { Text(stringResource(R.string.net_host)) },
                                placeholder = { Text(hostPlaceholder) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                modifier = Modifier.weight(2.2f)
                            )
                            OutlinedTextField(
                                value = portText,
                                onValueChange = { portText = it.filter(Char::isDigit).take(5) },
                                label = { Text(stringResource(R.string.net_port)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                if (protocol != NetworkProtocol.SFTP) {
                    item(key = "anonymous_toggle") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(stringResource(R.string.net_anonymous), style = MaterialTheme.typography.bodyLarge)
                            Switch(checked = anonymous, onCheckedChange = { anonymous = it })
                        }
                    }
                }

                if (!anonymous || protocol == NetworkProtocol.SFTP) {
                    item(key = "credentials") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedTextField(
                                value = username,
                                onValueChange = { username = it },
                                label = { Text(stringResource(R.string.net_username)) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = password,
                                onValueChange = { password = it },
                                label = { Text(stringResource(R.string.net_password)) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next),
                                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                                trailingIcon = {
                                    IconButton(onClick = { showPassword = !showPassword }) {
                                        Icon(
                                            imageVector = if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                            contentDescription = stringResource(
                                                if (showPassword) R.string.net_hide_password else R.string.net_show_password
                                            )
                                        )
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                if (protocol == NetworkProtocol.SMB) {
                    item(key = "smb_domain_port") {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = domain,
                                onValueChange = { domain = it },
                                label = { Text(stringResource(R.string.net_domain_optional)) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                modifier = Modifier.weight(2f)
                            )
                            OutlinedTextField(
                                value = portText,
                                onValueChange = { portText = it.filter(Char::isDigit).take(5) },
                                label = { Text(stringResource(R.string.net_port)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                if (protocol == NetworkProtocol.SFTP) {
                    item(key = "sftp_key") {
                        val context = LocalContext.current
                        var keyPickError by remember { mutableStateOf<String?>(null) }
                        val keyPickerLauncher = rememberLauncherForActivityResult(
                            contract = ActivityResultContracts.OpenDocument()
                        ) { uri ->
                            if (uri == null) return@rememberLauncherForActivityResult
                            keyPickError = null
                            runCatching {
                                val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
                                    val out = java.io.ByteArrayOutputStream()
                                    val buf = ByteArray(4096)
                                    var total = 0
                                    while (true) {
                                        val n = input.read(buf)
                                        if (n < 0) break
                                        total += n
                                        require(total <= 128 * 1024) { "Key file too large" }
                                        out.write(buf, 0, n)
                                    }
                                    out.toByteArray()
                                } ?: error("Could not read key file")
                                val rawName = uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':') ?: "id_key"
                                val safeName = IncomingContent.sanitizeFileName(rawName, fallback = "id_key")
                                val keysDir = File(context.filesDir, "sftp_keys").apply { mkdirs() }
                                val target = File(keysDir, "${UUID.randomUUID().toString().take(8)}_$safeName")
                                target.writeBytes(bytes)
                                target.setReadable(false, false)
                                target.setReadable(true, true)
                                privateKeyPath = target.absolutePath
                            }.onFailure { err ->
                                keyPickError = err.message ?: "Error"
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedTextField(
                                value = privateKeyPath,
                                onValueChange = { privateKeyPath = it; keyPickError = null },
                                label = { Text(stringResource(R.string.net_private_key_optional)) },
                                placeholder = { Text("/storage/emulated/0/id_ed25519") },
                                supportingText = keyPickError?.let { err -> { Text(err, color = MaterialTheme.colorScheme.error) } },
                                singleLine = true,
                                trailingIcon = {
                                    Row {
                                        if (privateKeyPath.isNotBlank()) {
                                            IconButton(onClick = { privateKeyPath = ""; privateKeyPassphrase = ""; keyPickError = null }) {
                                                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_cancel))
                                            }
                                        }
                                        IconButton(onClick = { keyPickerLauncher.launch(arrayOf("*/*")) }) {
                                            Icon(Icons.Rounded.FolderOpen, contentDescription = stringResource(R.string.action_choose_file))
                                        }
                                    }
                                },
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (privateKeyPath.isNotBlank()) {
                                OutlinedTextField(
                                    value = privateKeyPassphrase,
                                    onValueChange = { privateKeyPassphrase = it },
                                    label = { Text(stringResource(R.string.net_key_passphrase)) },
                                    singleLine = true,
                                    visualTransformation = PasswordVisualTransformation(),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }

                if (protocol == NetworkProtocol.FTPS) {
                    item(key = "ftps_security") {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(stringResource(R.string.net_security_mode), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                SegmentedButton(
                                    selected = !ftpsImplicit,
                                    onClick = { ftpsImplicit = false; if (portText == "990") portText = "21" },
                                    shape = SegmentedButtonDefaults.itemShape(0, 2)
                                ) { Text(stringResource(R.string.net_explicit)) }
                                SegmentedButton(
                                    selected = ftpsImplicit,
                                    onClick = { ftpsImplicit = true; if (portText == "21") portText = "990" },
                                    shape = SegmentedButtonDefaults.itemShape(1, 2)
                                ) { Text(stringResource(R.string.net_implicit)) }
                            }
                        }
                    }
                }

                if (protocol == NetworkProtocol.FTP || protocol == NetworkProtocol.FTPS) {
                    item(key = "ftp_mode_encoding") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(stringResource(R.string.net_transfer_mode), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                SegmentedButton(
                                    selected = ftpPassive,
                                    onClick = { ftpPassive = true },
                                    shape = SegmentedButtonDefaults.itemShape(0, 2)
                                ) { Text(stringResource(R.string.net_passive)) }
                                SegmentedButton(
                                    selected = !ftpPassive,
                                    onClick = { ftpPassive = false },
                                    shape = SegmentedButtonDefaults.itemShape(1, 2)
                                ) { Text(stringResource(R.string.net_active)) }
                            }
                            Text(stringResource(R.string.net_encoding), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("UTF-8", "ISO-8859-1", "Windows-1252").forEach { cs ->
                                    FilterChip(
                                        selected = encoding == cs,
                                        onClick = { encoding = cs },
                                        label = { Text(cs) }
                                    )
                                }
                            }
                        }
                    }
                }

                if (protocol == NetworkProtocol.FTP || protocol == NetworkProtocol.FTPS || protocol == NetworkProtocol.SFTP) {
                    item(key = "remote_base_path") {
                        OutlinedTextField(
                            value = basePath,
                            onValueChange = { basePath = it },
                            label = { Text(stringResource(R.string.net_remote_path_optional)) },
                            placeholder = { Text("/") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                if ((protocol == NetworkProtocol.WEBDAV && useHttps) || protocol == NetworkProtocol.FTPS) {
                    item(key = "self_signed") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(stringResource(R.string.net_accept_self_signed), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            Switch(checked = acceptSelfSigned, onCheckedChange = { acceptSelfSigned = it })
                        }
                    }
                }

                item(key = "display_name") {
                    OutlinedTextField(
                        value = displayName,
                        onValueChange = { displayName = it },
                        label = { Text(stringResource(R.string.net_display_name_optional)) },
                        placeholder = { Text(stringResource(R.string.action_optional)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                item(key = "bottom_spacer") {
                    Spacer(modifier = Modifier.height(24.dp))
                }
            }
        }
    }
}
