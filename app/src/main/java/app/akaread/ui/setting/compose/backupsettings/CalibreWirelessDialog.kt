package app.akaread.ui.setting.compose.backupsettings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.akaread.R
import app.akaread.data.calibre.CalibreDiscoveredServer
import app.akaread.data.calibre.CalibreDiscoveryClient
import app.akaread.data.calibre.CalibreSyncService
import app.akaread.data.calibre.CalibreSyncState
import app.akaread.data.calibre.CalibreWireCodec
import app.akaread.di.AppGraph
import kotlinx.coroutines.launch

@Composable
fun CalibreWirelessDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val preferences = remember { AppGraph.get().preferencesHelper }
    val discoveryClient = remember { AppGraph.get().calibreDiscoveryClient }
    val syncState by CalibreSyncService.state.collectAsState()
    val scope = rememberCoroutineScope()

    var host by remember { mutableStateOf(preferences.calibreLastHost().get()) }
    var portText by remember {
        mutableStateOf(
            preferences.calibreLastPort().get().takeIf { it in 1..65535 }?.toString()
                ?: CalibreWireCodec.DEFAULT_WIRELESS_PORT.toString(),
        )
    }
    var password by remember { mutableStateOf(preferences.calibreWirelessPassword().get()) }
    var allowRemoteDelete by remember { mutableStateOf(preferences.calibreAllowRemoteDelete().get()) }
    var isScanning by remember { mutableStateOf(false) }
    var discovered by remember { mutableStateOf<List<CalibreDiscoveredServer>>(emptyList()) }

    val isActive = syncState is CalibreSyncState.Connecting || syncState is CalibreSyncState.Connected

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.couch_calibre_wireless_title)) },
        text = {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(R.string.couch_calibre_wireless_lan_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                val statusText =
                    when (val current = syncState) {
                        CalibreSyncState.Disconnected -> stringResource(R.string.couch_calibre_status_disconnected)
                        is CalibreSyncState.Connecting ->
                            stringResource(R.string.couch_calibre_connecting_to, "${current.host}:${current.port}")
                        is CalibreSyncState.Connected ->
                            stringResource(
                                R.string.couch_calibre_received_count,
                                current.booksReceived,
                                current.libraryName,
                            )
                        is CalibreSyncState.Error -> current.message
                    }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color =
                        if (syncState is CalibreSyncState.Error) {
                            MaterialTheme.colorScheme.errorContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHighest
                        },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(12.dp),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(
                        onClick = {
                            if (isScanning) return@OutlinedButton
                            isScanning = true
                            scope.launch {
                                discovered = discoveryClient.discover()
                                discovered.firstOrNull()?.let { first ->
                                    host = first.host
                                    portText = first.wirelessPort.toString()
                                }
                                isScanning = false
                            }
                        },
                        enabled = !isScanning && !isActive,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (isScanning) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text(text = stringResource(R.string.couch_calibre_scan_lan))
                    }
                }

                if (discovered.isNotEmpty()) {
                    discovered.forEach { server ->
                        OutlinedButton(
                            onClick = {
                                host = server.host
                                portText = server.wirelessPort.toString()
                            },
                            enabled = !isActive,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(text = "${server.displayName} (${server.host}:${server.wirelessPort})")
                        }
                    }
                }

                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    label = { Text(stringResource(R.string.couch_calibre_host_label)) },
                    singleLine = true,
                    enabled = !isActive,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = portText,
                    onValueChange = { portText = it.filter(Char::isDigit).take(5) },
                    label = { Text(stringResource(R.string.couch_calibre_port_label)) },
                    singleLine = true,
                    enabled = !isActive,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(R.string.couch_calibre_password_label)) },
                    singleLine = true,
                    enabled = !isActive,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.couch_calibre_allow_remote_delete),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                    )
                    Switch(
                        checked = allowRemoteDelete,
                        enabled = !isActive,
                        onCheckedChange = { checked ->
                            allowRemoteDelete = checked
                            preferences.calibreAllowRemoteDelete().set(checked)
                        },
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
            }
        },
        confirmButton = {
            if (isActive) {
                Button(onClick = { CalibreSyncService.disconnect(context) }) {
                    Text(stringResource(R.string.couch_calibre_disconnect))
                }
            } else {
                Button(
                    onClick = {
                        val trimmedHost = host.trim()
                        val port = portText.toIntOrNull() ?: CalibreWireCodec.DEFAULT_WIRELESS_PORT
                        preferences.calibreLastHost().set(trimmedHost)
                        preferences.calibreLastPort().set(port)
                        preferences.calibreWirelessPassword().set(password)
                        preferences.calibreAllowRemoteDelete().set(allowRemoteDelete)
                        CalibreSyncService.connect(context, trimmedHost, port)
                    },
                    enabled = host.isNotBlank() && (portText.toIntOrNull() in 1..65535),
                ) {
                    Text(stringResource(R.string.couch_calibre_connect))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}
