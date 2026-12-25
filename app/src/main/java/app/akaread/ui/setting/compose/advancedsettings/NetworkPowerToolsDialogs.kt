package app.akaread.ui.setting.compose.advancedsettings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.akaread.R
import app.akaread.network.PREF_DOH_CUSTOM
import app.akaread.network.dns.CustomHostsParser
import app.akaread.network.parseCustomDohBootstrapIps
import app.akaread.network.parseCustomDohUrl
import app.akaread.network.proxy.ProxyCredentials
import app.akaread.network.proxy.ProxyEndpoint
import app.akaread.network.proxy.ProxyEndpointValidator
import app.akaread.network.proxy.ProxyType
import app.akaread.network.proxy.SourceProxyMode
import app.akaread.presentation.core.components.HostWindowBlurEffect
import eu.kanade.tachiyomi.source.online.HttpSource

@Composable
fun DohProviderWithCustomDialog(
    options: List<Pair<Int, String>>,
    selectedProvider: Int,
    initialCustomUrl: String,
    initialBootstrapIps: String,
    onDismiss: () -> Unit,
    onSave: (providerId: Int, customUrl: String, bootstrapIps: String) -> Unit,
) {
    var currentSelection by remember { mutableStateOf(selectedProvider) }
    var customUrl by remember { mutableStateOf(initialCustomUrl) }
    var bootstrapIps by remember { mutableStateOf(initialBootstrapIps) }

    val urlValid = currentSelection != PREF_DOH_CUSTOM || parseCustomDohUrl(customUrl) != null
    val ipsValid = currentSelection != PREF_DOH_CUSTOM || parseCustomDohBootstrapIps(bootstrapIps) != null

    HostWindowBlurEffect()
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text(text = stringResource(R.string.doh), style = MaterialTheme.typography.headlineSmallEmphasized) },
        text = {
            LazyColumn(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
            ) {
                items(options, key = { it.first }) { (id, label) ->
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    currentSelection = id
                                    if (id != PREF_DOH_CUSTOM) {
                                        onSave(id, customUrl, bootstrapIps)
                                        onDismiss()
                                    }
                                }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = currentSelection == id, onClick = null)
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.padding(start = 12.dp),
                        )
                    }
                    if (id == PREF_DOH_CUSTOM && currentSelection == PREF_DOH_CUSTOM) {
                        Column(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .padding(start = 16.dp, end = 8.dp, bottom = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = customUrl,
                                onValueChange = { customUrl = it },
                                label = { Text(stringResource(R.string.net_doh_custom_url)) },
                                placeholder = { Text(stringResource(R.string.net_doh_custom_url_hint)) },
                                isError = !urlValid,
                                supportingText =
                                    if (!urlValid) {
                                        { Text(stringResource(R.string.net_doh_custom_url_invalid)) }
                                    } else {
                                        null
                                    },
                                singleLine = true,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = bootstrapIps,
                                onValueChange = { bootstrapIps = it },
                                label = { Text(stringResource(R.string.net_doh_custom_bootstrap_ips)) },
                                placeholder = { Text(stringResource(R.string.net_doh_custom_bootstrap_ips_hint)) },
                                isError = !ipsValid,
                                supportingText =
                                    if (!ipsValid) {
                                        { Text(stringResource(R.string.net_doh_custom_bootstrap_ips_invalid)) }
                                    } else {
                                        null
                                    },
                                singleLine = true,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(android.R.string.cancel))
                }
                if (currentSelection == PREF_DOH_CUSTOM) {
                    Button(
                        enabled = urlValid && ipsValid,
                        onClick = {
                            onSave(PREF_DOH_CUSTOM, customUrl.trim(), bootstrapIps.trim())
                            onDismiss()
                        },
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Text(stringResource(android.R.string.ok))
                    }
                }
            }
        },
    )
}

@Composable
fun GlobalProxyConfigDialog(
    initialEndpoint: ProxyEndpoint,
    initialCredentials: ProxyCredentials?,
    initialBypassHosts: String,
    onDismiss: () -> Unit,
    onSave: (endpoint: ProxyEndpoint, credentials: ProxyCredentials?, bypassHosts: String) -> Boolean,
) {
    var selectedType by remember { mutableStateOf(initialEndpoint.type) }
    var host by remember { mutableStateOf(initialEndpoint.host) }
    var portText by remember { mutableStateOf(if (initialEndpoint.port > 0) initialEndpoint.port.toString() else "") }
    var username by remember { mutableStateOf(initialCredentials?.username.orEmpty()) }
    var password by remember { mutableStateOf(initialCredentials?.password.orEmpty()) }
    var bypassHosts by remember { mutableStateOf(initialBypassHosts) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    HostWindowBlurEffect()
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text(stringResource(R.string.net_proxy_title), style = MaterialTheme.typography.headlineSmallEmphasized) },
        text = {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val typeOptions =
                    listOf(
                        ProxyType.DIRECT to stringResource(R.string.net_proxy_type_direct),
                        ProxyType.HTTP to stringResource(R.string.net_proxy_type_http),
                        ProxyType.SOCKS5 to stringResource(R.string.net_proxy_type_socks5),
                    )
                typeOptions.forEach { (type, label) ->
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selectedType = type
                                    errorMessage = null
                                }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = selectedType == type, onClick = null)
                        Text(text = label, modifier = Modifier.padding(start = 8.dp))
                    }
                }
                if (selectedType != ProxyType.DIRECT) {
                    OutlinedTextField(
                        value = host,
                        onValueChange = {
                            host = it
                            errorMessage = null
                        },
                        label = { Text(stringResource(R.string.net_proxy_host)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = portText,
                        onValueChange = {
                            portText = it.filter(Char::isDigit)
                            errorMessage = null
                        },
                        label = { Text(stringResource(R.string.net_proxy_port)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text(stringResource(R.string.net_proxy_username)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text(stringResource(R.string.net_proxy_password)) },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                OutlinedTextField(
                    value = bypassHosts,
                    onValueChange = { bypassHosts = it },
                    label = { Text(stringResource(R.string.net_proxy_bypass)) },
                    placeholder = { Text(stringResource(R.string.net_proxy_bypass_hint)) },
                    singleLine = false,
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
                errorMessage?.let { err ->
                    Text(
                        text = err,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            val invalidMsg = stringResource(R.string.net_proxy_invalid)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(android.R.string.cancel))
                }
                Button(
                    onClick = {
                        val endpoint =
                            if (selectedType == ProxyType.DIRECT) {
                                ProxyEndpoint(ProxyType.DIRECT)
                            } else {
                                val parsedPort = portText.toIntOrNull() ?: 0
                                ProxyEndpointValidator.validate(selectedType, host, parsedPort)
                            }
                        if (endpoint == null) {
                            errorMessage = invalidMsg
                        } else {
                            val creds =
                                if (selectedType != ProxyType.DIRECT && (username.isNotEmpty() || password.isNotEmpty())) {
                                    ProxyCredentials(username, password)
                                } else {
                                    null
                                }
                            if (onSave(endpoint, creds, bypassHosts.trim())) {
                                onDismiss()
                            }
                        }
                    },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(stringResource(android.R.string.ok))
                }
            }
        },
    )
}

@Composable
fun SourceProxyConfigDialog(
    sourceName: String,
    initialMode: SourceProxyMode,
    initialEndpoint: ProxyEndpoint?,
    initialCredentials: ProxyCredentials?,
    onDismiss: () -> Unit,
    onSave: (mode: SourceProxyMode, endpoint: ProxyEndpoint?, credentials: ProxyCredentials?) -> Boolean,
) {
    var mode by remember { mutableStateOf(initialMode) }
    var proxyType by remember {
        mutableStateOf(
            initialEndpoint?.type?.takeIf { it != ProxyType.DIRECT } ?: ProxyType.SOCKS5,
        )
    }
    var host by remember { mutableStateOf(initialEndpoint?.host.orEmpty()) }
    var portText by remember { mutableStateOf(initialEndpoint?.port?.takeIf { it > 0 }?.toString().orEmpty()) }
    var username by remember { mutableStateOf(initialCredentials?.username.orEmpty()) }
    var password by remember { mutableStateOf(initialCredentials?.password.orEmpty()) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    HostWindowBlurEffect()
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = {
            Column {
                Text(stringResource(R.string.net_source_proxy_title), style = MaterialTheme.typography.headlineSmallEmphasized)
                Text(
                    text = sourceName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        text = {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val choices =
                    listOf(
                        Triple(SourceProxyMode.INHERIT_GLOBAL, ProxyType.DIRECT, stringResource(R.string.net_proxy_type_inherit)),
                        Triple(SourceProxyMode.DIRECT, ProxyType.DIRECT, stringResource(R.string.net_proxy_type_direct)),
                        Triple(SourceProxyMode.CUSTOM, ProxyType.HTTP, stringResource(R.string.net_proxy_type_http)),
                        Triple(SourceProxyMode.CUSTOM, ProxyType.SOCKS5, stringResource(R.string.net_proxy_type_socks5)),
                    )
                choices.forEach { (choiceMode, choiceType, label) ->
                    val selected = mode == choiceMode && (choiceMode != SourceProxyMode.CUSTOM || proxyType == choiceType)
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    mode = choiceMode
                                    if (choiceMode == SourceProxyMode.CUSTOM) proxyType = choiceType
                                    errorMessage = null
                                }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = selected, onClick = null)
                        Text(text = label, modifier = Modifier.padding(start = 8.dp))
                    }
                }
                if (mode == SourceProxyMode.CUSTOM) {
                    OutlinedTextField(
                        value = host,
                        onValueChange = {
                            host = it
                            errorMessage = null
                        },
                        label = { Text(stringResource(R.string.net_proxy_host)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = portText,
                        onValueChange = {
                            portText = it.filter(Char::isDigit)
                            errorMessage = null
                        },
                        label = { Text(stringResource(R.string.net_proxy_port)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text(stringResource(R.string.net_proxy_username)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text(stringResource(R.string.net_proxy_password)) },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                errorMessage?.let { err ->
                    Text(text = err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            val invalidMsg = stringResource(R.string.net_proxy_invalid)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(android.R.string.cancel))
                }
                Button(
                    onClick = {
                        val endpoint =
                            if (mode == SourceProxyMode.CUSTOM) {
                                val parsedPort = portText.toIntOrNull() ?: 0
                                ProxyEndpointValidator.validate(proxyType, host, parsedPort)
                            } else {
                                null
                            }
                        if (mode == SourceProxyMode.CUSTOM && endpoint == null) {
                            errorMessage = invalidMsg
                        } else {
                            val creds =
                                if (mode == SourceProxyMode.CUSTOM && (username.isNotEmpty() || password.isNotEmpty())) {
                                    ProxyCredentials(username, password)
                                } else {
                                    null
                                }
                            if (onSave(mode, endpoint, creds)) {
                                onDismiss()
                            }
                        }
                    },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(stringResource(android.R.string.ok))
                }
            }
        },
    )
}

@Composable
fun CustomHostsEditorDialog(
    initialValue: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var text by remember { mutableStateOf(initialValue) }
    val parseResult = remember(text) { CustomHostsParser.parse(text) }
    val firstError = parseResult.errors.firstOrNull()

    HostWindowBlurEffect()
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text(stringResource(R.string.net_custom_hosts_title), style = MaterialTheme.typography.headlineSmallEmphasized) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.net_custom_hosts_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    minLines = 5,
                    maxLines = 10,
                    isError = firstError != null,
                    supportingText =
                        firstError?.let { err ->
                            { Text(stringResource(R.string.net_custom_hosts_invalid, err.lineNumber, err.message)) }
                        },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    onClick = {
                        onSave("")
                        onDismiss()
                    },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(stringResource(R.string.reset))
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(android.R.string.cancel))
                }
                Button(
                    enabled = firstError == null,
                    onClick = {
                        onSave(text.trim())
                        onDismiss()
                    },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(stringResource(android.R.string.ok))
                }
            }
        },
    )
}

@Composable
fun CookieSourcePickerDialog(
    sources: List<HttpSource>,
    onSelectSource: (HttpSource) -> Unit,
    onDismiss: () -> Unit,
) {
    HostWindowBlurEffect()
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text(stringResource(R.string.net_cookies_select_source), style = MaterialTheme.typography.headlineSmallEmphasized) },
        text = {
            if (sources.isEmpty()) {
                Text(stringResource(R.string.net_cookies_empty))
            } else {
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                    items(sources, key = { it.id }) { source ->
                        Column(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelectSource(source) }
                                    .padding(vertical = 10.dp),
                        ) {
                            Text(text = source.toString(), style = MaterialTheme.typography.bodyLarge)
                            Text(
                                text = source.baseUrl,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(R.string.close))
            }
        },
    )
}
