package app.akaread.ui.webview.compose

import android.content.ClipData
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.akaread.R
import app.akaread.di.appGraph
import app.akaread.network.cookie.CookieDomainValidator
import app.akaread.network.cookie.CookieSameSite
import app.akaread.network.cookie.CookieStoreManager
import app.akaread.network.cookie.JsonCookieCodec
import app.akaread.network.cookie.ManagedCookie
import app.akaread.network.cookie.NetscapeCookieCodec
import app.akaread.util.system.clipboardManager
import app.akaread.util.system.toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

@Composable
fun CookieInspectorDialog(
    title: String,
    targetUrls: List<HttpUrl>,
    requiredSourceUrl: HttpUrl?,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val cookieManager = remember(context) { context.appGraph.cookieStoreManager }
    val coroutineScope = rememberCoroutineScope()
    var cookies by remember { mutableStateOf<List<ManagedCookie>>(emptyList()) }
    var refreshTick by remember { mutableStateOf(0) }
    var revealedKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showImportDialog by remember { mutableStateOf(false) }
    var showAddEditCookie by remember { mutableStateOf<ManagedCookie?>(null) }
    var showAddNew by remember { mutableStateOf(false) }
    var pendingExportFormat by remember { mutableStateOf<ExportFormat?>(null) }
    var pendingFileExportPayload by remember { mutableStateOf<String?>(null) }

    val saveFileLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
            val payload = pendingFileExportPayload
            pendingFileExportPayload = null
            if (uri != null && payload != null) {
                coroutineScope.launch {
                    val saved =
                        withContext(Dispatchers.IO) {
                            try {
                                context.contentResolver.openOutputStream(uri)?.use { out ->
                                    out.write(payload.toByteArray(Charsets.UTF_8))
                                } != null
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                false
                            }
                        }
                    if (saved) {
                        context.toast(R.string.net_cookies_copied)
                    }
                }
            }
        }

    val openFileLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                coroutineScope.launch {
                    val report =
                        withContext(Dispatchers.IO) {
                            val text =
                                try {
                                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: Exception) {
                                    null
                                }
                            if (text.isNullOrBlank()) {
                                null
                            } else {
                                cookieManager.importCookies(text, requiredSourceUrl = requiredSourceUrl)
                            }
                        }
                    if (report != null) {
                        context.toast(context.getString(R.string.net_cookies_import_result, report.accepted.size, report.skippedCount))
                        refreshTick++
                    }
                }
            }
        }

    LaunchedEffect(targetUrls, refreshTick) {
        cookies =
            withContext(Dispatchers.IO) {
                cookieManager.getCookiesForUrls(targetUrls)
            }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = {
            Column {
                Text(text = title, style = MaterialTheme.typography.headlineSmall)
                requiredSourceUrl?.host?.let { host ->
                    Text(
                        text = host,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = { showAddNew = true },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.net_cookies_add), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = { showImportDialog = true },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.net_cookies_import), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (cookies.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TextButton(onClick = { pendingExportFormat = ExportFormat.NETSCAPE }) {
                            Text(stringResource(R.string.net_cookies_export_netscape))
                        }
                        TextButton(onClick = { pendingExportFormat = ExportFormat.JSON }) {
                            Text(stringResource(R.string.net_cookies_export_json))
                        }
                    }
                }
                HorizontalDivider()
                if (cookies.isEmpty()) {
                    Text(
                        text = stringResource(R.string.net_cookies_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 16.dp),
                    )
                } else {
                    LazyColumn(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(
                            items = cookies,
                            key = { "${it.normalizedDomain()}|${it.name}|${it.path}|${it.hostOnly}" },
                        ) { cookie ->
                            val itemKey = "${cookie.normalizedDomain()}|${cookie.name}|${cookie.path}"
                            val revealed = itemKey in revealedKeys
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color =
                                    if (cookie.name == "cf_clearance") {
                                        MaterialTheme.colorScheme.secondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerLowest
                                    },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier =
                                        Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                revealedKeys =
                                                    if (revealed) revealedKeys - itemKey else revealedKeys + itemKey
                                            }.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = cookie.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            modifier = Modifier.weight(1f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        TextButton(onClick = { showAddEditCookie = cookie }) {
                                            Text(stringResource(R.string.edit))
                                        }
                                        TextButton(
                                            onClick = {
                                                coroutineScope.launch {
                                                    withContext(Dispatchers.IO) {
                                                        cookieManager.deleteCookie(cookie)
                                                    }
                                                    refreshTick++
                                                }
                                            },
                                        ) {
                                            Text(stringResource(R.string.delete))
                                        }
                                    }
                                    Text(
                                        text = if (revealed) cookie.value else stringResource(R.string.net_cookies_reveal),
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                        maxLines = if (revealed) 3 else 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val flags =
                                        buildList {
                                            add("${cookie.normalizedDomain()}${cookie.path}")
                                            if (cookie.secure) add("Secure")
                                            if (cookie.httpOnly) add("HttpOnly")
                                            if (cookie.sameSite != CookieSameSite.UNSPECIFIED) add("SameSite=${cookie.sameSite.headerValue}")
                                        }.joinToString(" · ")
                                    Text(
                                        text = flags,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                if (cookies.isNotEmpty()) {
                    TextButton(
                        onClick = {
                            coroutineScope.launch {
                                withContext(Dispatchers.IO) {
                                    targetUrls.forEach { cookieManager.clearForUrl(it) }
                                }
                                refreshTick++
                            }
                        },
                    ) {
                        Text(stringResource(R.string.clear_cookies), color = MaterialTheme.colorScheme.error)
                    }
                } else {
                    Spacer(Modifier)
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.close))
                }
            }
        },
    )

    if (showImportDialog) {
        var rawInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            shape = RoundedCornerShape(24.dp),
            title = { Text(stringResource(R.string.net_cookies_import)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = rawInput,
                        onValueChange = { rawInput = it },
                        label = { Text(stringResource(R.string.net_cookies_import_hint)) },
                        minLines = 4,
                        maxLines = 8,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedButton(
                        onClick = {
                            showImportDialog = false
                            openFileLauncher.launch(arrayOf("text/*", "application/json", "*/*"))
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.net_cookies_import_file))
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val input = rawInput
                        showImportDialog = false
                        coroutineScope.launch {
                            val report =
                                withContext(Dispatchers.IO) {
                                    cookieManager.importCookies(input, requiredSourceUrl = requiredSourceUrl)
                                }
                            context.toast(context.getString(R.string.net_cookies_import_result, report.accepted.size, report.skippedCount))
                            refreshTick++
                        }
                    },
                ) {
                    Text(stringResource(android.R.string.ok))
                }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }

    val editingCookie = showAddEditCookie
    if (showAddNew || editingCookie != null) {
        val defaultDomain = editingCookie?.normalizedDomain() ?: requiredSourceUrl?.host.orEmpty()
        var name by remember(editingCookie) { mutableStateOf(editingCookie?.name.orEmpty()) }
        var value by remember(editingCookie) { mutableStateOf(editingCookie?.value.orEmpty()) }
        var domain by remember(editingCookie) { mutableStateOf(defaultDomain) }
        var path by remember(editingCookie) { mutableStateOf(editingCookie?.path ?: "/") }
        var secure by remember(editingCookie) { mutableStateOf(editingCookie?.secure ?: true) }
        var httpOnly by remember(editingCookie) { mutableStateOf(editingCookie?.httpOnly ?: false) }

        AlertDialog(
            onDismissRequest = {
                showAddNew = false
                showAddEditCookie = null
            },
            shape = RoundedCornerShape(24.dp),
            title = { Text(stringResource(R.string.net_cookies_add)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(stringResource(R.string.net_cookies_name)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = value,
                        onValueChange = { value = it },
                        label = { Text(stringResource(R.string.net_cookies_value)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = domain,
                        onValueChange = { domain = it },
                        label = { Text(stringResource(R.string.net_cookies_domain)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = path,
                        onValueChange = { path = it },
                        label = { Text(stringResource(R.string.net_cookies_path)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = secure, onCheckedChange = { secure = it })
                        Text(stringResource(R.string.net_cookies_secure))
                        Spacer(Modifier.weight(1f))
                        Checkbox(checked = httpOnly, onCheckedChange = { httpOnly = it })
                        Text(stringResource(R.string.net_cookies_httponly))
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val candidate =
                            ManagedCookie(
                                domain = domain.trim(),
                                name = name.trim(),
                                value = value.trim(),
                                path = path.trim().ifEmpty { "/" },
                                hostOnly = !domain.trim().startsWith("."),
                                secure = secure,
                                httpOnly = httpOnly,
                            )
                        val rejection = CookieDomainValidator.validate(candidate, requiredSourceUrl = requiredSourceUrl)
                        if (rejection != null) {
                            context.toast(R.string.net_cookies_invalid)
                        } else {
                            showAddNew = false
                            showAddEditCookie = null
                            coroutineScope.launch {
                                withContext(Dispatchers.IO) {
                                    cookieManager.setCookies(listOf(candidate))
                                }
                                refreshTick++
                            }
                        }
                    },
                ) {
                    Text(stringResource(android.R.string.ok))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showAddNew = false
                        showAddEditCookie = null
                    },
                ) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }

    val exportFormat = pendingExportFormat
    if (exportFormat != null) {
        AlertDialog(
            onDismissRequest = { pendingExportFormat = null },
            shape = RoundedCornerShape(24.dp),
            title = { Text(stringResource(R.string.net_cookies_export_warning_title)) },
            text = { Text(stringResource(R.string.net_cookies_export_warning_body)) },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = {
                            val payload =
                                when (exportFormat) {
                                    ExportFormat.NETSCAPE -> NetscapeCookieCodec.format(cookies)
                                    ExportFormat.JSON -> JsonCookieCodec.format(cookies)
                                }
                            context.clipboardManager.setPrimaryClip(ClipData.newPlainText("cookies", payload))
                            context.toast(R.string.net_cookies_copied)
                            pendingExportFormat = null
                        },
                    ) {
                        Text(stringResource(R.string.net_cookies_copy))
                    }
                    Button(
                        onClick = {
                            val payload =
                                when (exportFormat) {
                                    ExportFormat.NETSCAPE -> NetscapeCookieCodec.format(cookies)
                                    ExportFormat.JSON -> JsonCookieCodec.format(cookies)
                                }
                            pendingFileExportPayload = payload
                            val filename =
                                if (exportFormat == ExportFormat.NETSCAPE) {
                                    "cookies.txt"
                                } else {
                                    "cookies.json"
                                }
                            pendingExportFormat = null
                            saveFileLauncher.launch(filename)
                        },
                    ) {
                        Text(stringResource(R.string.save))
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingExportFormat = null }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }
}

private enum class ExportFormat {
    NETSCAPE,
    JSON,
}

fun candidateCookieUrls(
    baseUrl: String,
    homeUrl: String? = null,
    effectiveUrl: String? = null,
): List<HttpUrl> = CookieStoreManager.candidateUrlsForSource(baseUrl, homeUrl, effectiveUrl)

fun primaryCookieUrl(
    effectiveUrl: String?,
    baseUrl: String,
): HttpUrl? = effectiveUrl?.toHttpUrlOrNull() ?: baseUrl.toHttpUrlOrNull()
