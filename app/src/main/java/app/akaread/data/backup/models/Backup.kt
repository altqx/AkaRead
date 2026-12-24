package app.akaread.data.backup.models

import app.akaread.BuildConfig
import app.akaread.data.merged.BackupMergedEntry
import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoNumber
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Serializable
data class BackupExtensionItem(
    @ProtoNumber(1) val namespace: String,
    @ProtoNumber(2) val key: String,
    @ProtoNumber(3) val updatedAtMs: Long = 0L,
    @ProtoNumber(4) val payload: ByteArray = byteArrayOf(),
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BackupExtensionItem) return false
        return namespace == other.namespace &&
            key == other.key &&
            updatedAtMs == other.updatedAtMs &&
            payload.contentEquals(other.payload)
    }

    override fun hashCode(): Int {
        var result = namespace.hashCode()
        result = 31 * result + key.hashCode()
        result = 31 * result + updatedAtMs.hashCode()
        result = 31 * result + payload.contentHashCode()
        return result
    }

    companion object {
        const val NAMESPACE_NOTE = "akaread.note"
        const val NAMESPACE_PAGE_BOOKMARK = "akaread.page_bookmark"
        const val NAMESPACE_READING_LIST = "akaread.reading_list"
    }
}

@Serializable
data class Backup(
    @ProtoNumber(1) val backupManga: List<BackupManga> = emptyList(),
    @ProtoNumber(2) var backupCategories: List<BackupCategory> = emptyList(),
    @ProtoNumber(100) var backupBrokenSources: List<BrokenBackupSource> = emptyList(),
    @ProtoNumber(101) var backupSources: List<BackupSource> = emptyList(),
    @ProtoNumber(104) var backupPreferences: List<BackupPreference> = emptyList(),
    @ProtoNumber(105) var backupSourcePreferences: List<BackupSourcePreferences> = emptyList(),
    @ProtoNumber(106) var backupExtensionStores: List<BackupExtensionStore> = emptyList(),
    @ProtoNumber(107) var backupMergedSeries: List<BackupMergedEntry> = emptyList(),
    @ProtoNumber(11001) var items: List<BackupExtensionItem> = emptyList(),
) {
    companion object {
        val filenameRegex = """(${BuildConfig.APPLICATION_ID}|tachiyomi)?_\d+-\d+-\d+_\d+-\d+\.(akabk|tachibk|proto\.gz)""".toRegex()

        fun getBackupFilename(): String {
            val date = SimpleDateFormat("yyyy-MM-dd_HH-mm", Locale.getDefault()).format(Date())
            return "${BuildConfig.APPLICATION_ID}_$date.akabk"
        }
    }
}
