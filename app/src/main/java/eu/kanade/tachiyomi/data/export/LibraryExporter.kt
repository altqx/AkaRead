package eu.kanade.tachiyomi.data.export

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object LibraryExporter {
    data class ExportEntry(
        val title: String,
        val author: String? = null,
        val artist: String? = null,
        val source: String? = null,
        val url: String? = null,
    )

    data class ExportOptions(
        val includeTitle: Boolean = true,
        val includeAuthor: Boolean = true,
        val includeArtist: Boolean = true,
        val includeSource: Boolean = true,
        val includeUrl: Boolean = false,
        val includeHeader: Boolean = true,
    ) {
        val hasSelectedColumn: Boolean
            get() = includeTitle || includeAuthor || includeArtist || includeSource || includeUrl
    }

    fun getExportFilename(date: Date = Date()): String {
        val timestamp = SimpleDateFormat("yyyy-MM-dd_HH-mm", Locale.getDefault()).format(date)
        return "akaread_library_$timestamp.csv"
    }

    suspend fun exportToCsv(
        context: Context,
        uri: Uri,
        entries: List<ExportEntry>,
        options: ExportOptions,
    ): Unit =
        withContext(Dispatchers.IO) {
            val stream =
                context.contentResolver.openOutputStream(uri)
                    ?: throw IOException("Unable to open output stream for $uri")
            stream.use { outputStream ->
                val csvData = generateCsvData(entries, options)
                outputStream.write(csvData.toByteArray(Charsets.UTF_8))
            }
        }

    fun generateCsvData(
        entries: List<ExportEntry>,
        options: ExportOptions,
    ): String {
        if (!options.hasSelectedColumn) return ""

        val headerRow =
            if (options.includeHeader) {
                buildList<String> {
                    if (options.includeTitle) add("Title")
                    if (options.includeAuthor) add("Author")
                    if (options.includeArtist) add("Artist")
                    if (options.includeSource) add("Source")
                    if (options.includeUrl) add("URL")
                }
            } else {
                null
            }

        val rows =
            buildList<List<String?>>(entries.size + if (headerRow != null) 1 else 0) {
                if (headerRow != null) add(headerRow)
                entries.forEach { entry ->
                    add(
                        buildList<String?> {
                            if (options.includeTitle) add(entry.title)
                            if (options.includeAuthor) add(entry.author)
                            if (options.includeArtist) add(entry.artist)
                            if (options.includeSource) add(entry.source)
                            if (options.includeUrl) add(entry.url)
                        },
                    )
                }
            }

        return rows.joinToString(CRLF) { columns ->
            columns.joinToString(",") { column -> escapeCsvField(column) }
        }
    }

    private fun escapeCsvField(value: String?): String {
        if (value.isNullOrBlank()) return ""
        return if (ESCAPE_REQUIRED.any { value.contains(it) }) {
            "\"${value.replace("\"", "\"\"")}\""
        } else {
            value
        }
    }

    private const val CRLF = "\r\n"
    private val ESCAPE_REQUIRED = listOf("\r", "\n", "\"", ",")
}
