package eu.kanade.tachiyomi.ui.setting.debug.compose

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import eu.kanade.tachiyomi.ui.setting.compose.CategoryHeader
import eu.kanade.tachiyomi.ui.setting.compose.ClickPreferenceRow
import eu.kanade.tachiyomi.ui.setting.compose.TextPreferenceRow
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
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {
        item(key = "pref_worker_info") {
            ClickPreferenceRow(
                title = WorkerInfoController.title,
                onClick = onWorkerInfoClick,
            )
        }
        item(key = "pref_backup_schema") {
            ClickPreferenceRow(
                title = BackupSchemaController.title,
                onClick = onBackupSchemaClick,
            )
        }
        item(key = "app_info_header") {
            CategoryHeader(title = "App Info")
        }
        item(key = "pref_version") {
            TextPreferenceRow(
                title = "Version",
                value = versionSummary,
            )
        }
        item(key = "pref_build_time") {
            TextPreferenceRow(
                title = "Build Time",
                value = buildTimeSummary,
            )
        }
        item(key = "pref_webview_version") {
            TextPreferenceRow(
                title = "WebView version",
                value = webViewVersionSummary,
            )
        }
        item(key = "device_info_header") {
            CategoryHeader(title = "Device info")
        }
        item(key = "pref_device_model") {
            TextPreferenceRow(
                title = "Model",
                value = deviceModelSummary,
            )
        }
        if (oneUiVersionSummary != null) {
            item(key = "pref_oneui_version") {
                TextPreferenceRow(
                    title = "OneUI version",
                    value = oneUiVersionSummary,
                )
            }
        } else if (miuiVersionSummary != null) {
            item(key = "pref_miui_version") {
                TextPreferenceRow(
                    title = "MIUI version",
                    value = miuiVersionSummary,
                )
            }
        }
        item(key = "pref_android_version") {
            TextPreferenceRow(
                title = "Android version",
                value = androidVersionSummary,
            )
        }
    }
}
