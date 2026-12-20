package eu.kanade.tachiyomi.data.backup

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.backup.models.Backup
import eu.kanade.tachiyomi.data.backup.models.BackupTracking
import eu.kanade.tachiyomi.data.track.TrackManager
import eu.kanade.tachiyomi.source.SourceManager
import eu.kanade.tachiyomi.util.BackupUtil
import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoBuf
import kotlinx.serialization.protobuf.ProtoNumber
import okio.buffer
import okio.source
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class BackupFileValidator(
    private val sourceManager: SourceManager = Injekt.get(),
    private val trackManager: TrackManager = Injekt.get(),
) {
    /**
     * Checks for critical backup file data.
     *
     * @throws Exception if manga cannot be found.
     * @return List of missing sources or missing trackers.
     */
    @SuppressLint("Recycle")
    fun validate(
        context: Context,
        uri: Uri,
    ): Results {
        var hasManga = false
        val trackerIds = mutableSetOf<Int>()
        val backup =
            try {
                val rawSource =
                    context.contentResolver
                        .openInputStream(uri)!!
                        .source()
                        .buffer()
                BackupUtil
                    .openBackupSource(rawSource) {
                        context.getString(R.string.invalid_backup_file_json)
                    }.use { source ->
                        val reader = BackupReader(source, ProtoBuf)
                        while (reader.nextEntry()) {
                            hasManga = true
                            val manga = reader.readEntry(TrackedManga.serializer())
                            manga.tracking.mapTo(trackerIds) { it.syncId }
                        }
                        reader.readMetadata()
                    }
            } catch (e: Exception) {
                throw IllegalStateException(e)
            }

        if (!hasRestorableContent(backup, hasManga)) {
            throw IllegalStateException(context.getString(R.string.backup_has_no_manga))
        }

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
                backup.backupExtensionStores.isNotEmpty()
    }
}
