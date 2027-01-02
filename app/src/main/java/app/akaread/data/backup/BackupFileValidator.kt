package app.akaread.data.backup

import android.content.Context
import android.net.Uri
import android.os.Looper
import app.akaread.R
import app.akaread.data.backup.models.Backup
import app.akaread.data.backup.models.BackupProtoBuf
import app.akaread.data.backup.models.BackupTracking
import app.akaread.data.track.TrackManager
import app.akaread.di.AppGraph
import app.akaread.source.SourceManager
import app.akaread.util.BackupUtil
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoNumber
import okio.buffer
import okio.source
import java.io.IOException
import kotlin.time.Duration.Companion.seconds

class BackupFileValidator(
    private val sourceManager: SourceManager = AppGraph.get().sourceManager,
    private val trackManager: TrackManager = AppGraph.get().trackManager,
) {
    /**
     * Checks for critical backup file data.
     *
     * @throws Exception if manga cannot be found.
     * @return List of missing sources or missing trackers.
     */
    fun validate(
        context: Context,
        uri: Uri,
        passphrase: CharArray? = null,
    ): Results {
        var hasManga = false
        val trackerIds = mutableSetOf<Int>()
        val backup =
            try {
                val inputStream =
                    context.contentResolver.openInputStream(uri)
                        ?: throw IOException("Unable to open backup file")
                inputStream.use { stream ->
                    stream
                        .source()
                        .buffer()
                        .use { rawSource ->
                            BackupUtil
                                .openBackupSource(rawSource, passphrase) {
                                    context.getString(R.string.invalid_backup_file_json)
                                }.use { source ->
                                    val reader = BackupReader(source, BackupProtoBuf)
                                    while (reader.nextEntry()) {
                                        hasManga = true
                                        val manga = reader.readEntry(TrackedManga.serializer())
                                        manga.tracking.mapTo(trackerIds) { it.syncId }
                                    }
                                    reader.readMetadata()
                                }
                        }
                }
            } catch (e: Exception) {
                throw IllegalStateException(e)
            }

        if (!hasRestorableContent(backup, hasManga)) {
            throw IllegalStateException(context.getString(R.string.backup_has_no_manga))
        }

        awaitSourcesLoaded()

        val sources = backup.backupSources.associate { it.sourceId to it.name }
        val missingSources =
            sources
                .filter { sourceManager.get(it.key) == null }
                .map { (id, name) ->
                    if (name.isBlank() || name.toLongOrNull() != null) {
                        sourceManager.getOrStub(id).name
                    } else {
                        name
                    }
                }.distinct()
                .sorted()

        val missingTrackers =
            trackerIds
                .mapNotNull { trackManager.getService(it) }
                .filter { !it.isLogged }
                .map { context.getString(it.nameRes()) }
                .sorted()

        return Results(missingSources, missingTrackers)
    }

    private fun awaitSourcesLoaded() {
        val isMainThread = runCatching { Looper.myLooper() == Looper.getMainLooper() }.getOrDefault(false)
        runBlocking {
            if (isMainThread) {
                withTimeoutOrNull(2.seconds) { sourceManager.awaitLoaded() }
            } else {
                sourceManager.awaitLoaded()
            }
        }
    }

    data class Results(
        val missingSources: List<String>,
        val missingTrackers: List<String>,
    )

    // Only the field validation reads, so decoding skips the rest of each entry.
    @Serializable
    internal class TrackedManga(
        @ProtoNumber(18) val tracking: List<BackupTracking> = emptyList(),
    )

    companion object {
        fun hasRestorableContent(
            backup: Backup,
            hasManga: Boolean = backup.backupManga.isNotEmpty(),
        ): Boolean =
            hasManga ||
                backup.backupCategories.isNotEmpty() ||
                backup.backupPreferences.isNotEmpty() ||
                backup.backupSourcePreferences.any { it.prefs.isNotEmpty() } ||
                backup.backupExtensionStores.isNotEmpty() ||
                backup.items.isNotEmpty() ||
                backup.backupMergedSeries.isNotEmpty()
    }
}
