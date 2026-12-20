package eu.kanade.tachiyomi.ui.setting.debug.compose

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp

@Composable
fun WorkerInfoScreen(
    enqueued: String,
    finished: String,
    running: String,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding,
        ) {
            item(key = "enqueued_header") {
                DebugInfoHeader(text = "Enqueued")
            }
            item(key = "enqueued") {
                DebugInfoBody(text = enqueued)
            }
            item(key = "finished_header") {
                DebugInfoHeader(text = "Finished")
            }
            item(key = "finished") {
                DebugInfoBody(text = finished)
            }
            item(key = "running_header") {
                DebugInfoHeader(text = "Running")
            }
            item(key = "running") {
                DebugInfoBody(text = running)
            }
        }
    }
}

@Composable
private fun DebugInfoHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(8.dp),
    )
}

@Composable
private fun DebugInfoBody(text: String) {
    SelectionContainer {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(8.dp),
        )
    }
}
