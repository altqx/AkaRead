package eu.kanade.tachiyomi.ui.setting.debug.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import eu.kanade.tachiyomi.ui.setting.compose.CategoryHeader
import eu.kanade.tachiyomi.ui.setting.compose.ClickPreferenceRow
import eu.kanade.tachiyomi.ui.setting.compose.TextPreferenceRow
import eu.kanade.tachiyomi.ui.setting.compose.rememberScrollToKeyEffect
import eu.kanade.tachiyomi.ui.setting.debug.BackupSchemaController
import eu.kanade.tachiyomi.ui.setting.debug.WorkerInfoController

@Composable
fun DebugScreen(
    versionSummary: String,
    buildTimeSummary: String,
    webViewVersionSummary: String,
    deviceModelSummary: String,
    oneUiVersionSummary: String?,
    miuiVersionSummary: String?,
    androidVersionSummary: String,
    onWorkerInfoClick: () -> Unit,
    onBackupSchemaClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    val listState = rememberLazyListState()
    val keyToIndex =
        remember(oneUiVersionSummary, miuiVersionSummary) {
            buildMap {
                var index = 0
                put("pref_worker_info", index++)
                put("pref_backup_schema", index++)
                put("app_info_header", index++)
                put("pref_version", index++)
                put("pref_build_time", index++)
                put("pref_webview_version", index++)
                put("device_info_header", index++)
                put("pref_device_model", index++)
                if (oneUiVersionSummary != null) {
                    put("pref_oneui_version", index++)
                } else if (miuiVersionSummary != null) {
                    put("pref_miui_version", index++)
                }
                put("pref_android_version", index++)
            }
        }
    val highlightedKey = rememberScrollToKeyEffect(listState, keyToIndex)
    val highlightedBackground = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {
        item(key = "pref_worker_info") {
            ClickPreferenceRow(
                modifier = if (highlightedKey == "pref_worker_info") Modifier.background(highlightedBackground) else Modifier,
                title = WorkerInfoController.title,
                onClick = onWorkerInfoClick,
            )
        }
        item(key = "pref_backup_schema") {
            ClickPreferenceRow(
                modifier = if (highlightedKey == "pref_backup_schema") Modifier.background(highlightedBackground) else Modifier,
                title = BackupSchemaController.title,
                onClick = onBackupSchemaClick,
            )
        }
        item(key = "app_info_header") {
            CategoryHeader(
                modifier = if (highlightedKey == "app_info_header") Modifier.background(highlightedBackground) else Modifier,
                title = "App Info",
            )
        }
        item(key = "pref_version") {
            TextPreferenceRow(
                modifier = if (highlightedKey == "pref_version") Modifier.background(highlightedBackground) else Modifier,
                title = "Version",
                value = versionSummary,
            )
        }
        item(key = "pref_build_time") {
            TextPreferenceRow(
                modifier = if (highlightedKey == "pref_build_time") Modifier.background(highlightedBackground) else Modifier,
                title = "Build Time",
                value = buildTimeSummary,
            )
        }
        item(key = "pref_webview_version") {
            TextPreferenceRow(
                modifier = if (highlightedKey == "pref_webview_version") Modifier.background(highlightedBackground) else Modifier,
                title = "WebView version",
                value = webViewVersionSummary,
            )
        }
        item(key = "device_info_header") {
            CategoryHeader(
                modifier = if (highlightedKey == "device_info_header") Modifier.background(highlightedBackground) else Modifier,
                title = "Device info",
            )
        }
        item(key = "pref_device_model") {
            TextPreferenceRow(
                modifier = if (highlightedKey == "pref_device_model") Modifier.background(highlightedBackground) else Modifier,
                title = "Model",
                value = deviceModelSummary,
            )
        }
        if (oneUiVersionSummary != null) {
            item(key = "pref_oneui_version") {
                TextPreferenceRow(
                    modifier = if (highlightedKey == "pref_oneui_version") Modifier.background(highlightedBackground) else Modifier,
                    title = "OneUI version",
                    value = oneUiVersionSummary,
                )
            }
        } else if (miuiVersionSummary != null) {
            item(key = "pref_miui_version") {
                TextPreferenceRow(
                    modifier = if (highlightedKey == "pref_miui_version") Modifier.background(highlightedBackground) else Modifier,
                    title = "MIUI version",
                    value = miuiVersionSummary,
                )
            }
        }
        item(key = "pref_android_version") {
            TextPreferenceRow(
                modifier = if (highlightedKey == "pref_android_version") Modifier.background(highlightedBackground) else Modifier,
                title = "Android version",
                value = androidVersionSummary,
            )
        }
    }
}
