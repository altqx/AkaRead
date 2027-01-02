package app.akaread.ui.migration.manga.design

import android.os.Parcelable
import app.akaread.source.SourceManager
import eu.kanade.tachiyomi.source.online.HttpSource
import kotlinx.parcelize.Parcelize

class MigrationSourceItem(
    val source: HttpSource,
    var sourceEnabled: Boolean,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other is MigrationSourceItem) {
            return source.id == other.source.id
        }
        return false
    }

    override fun hashCode(): Int = source.id.hashCode()

    @Parcelize
    data class ParcelableSI(
        val sourceId: Long,
        val sourceEnabled: Boolean,
    ) : Parcelable

    fun asParcelable(): ParcelableSI = ParcelableSI(source.id, sourceEnabled)

    companion object {
        fun fromParcelable(
            sourceManager: SourceManager,
            si: ParcelableSI,
        ): MigrationSourceItem? {
            val source = sourceManager.get(si.sourceId) as? HttpSource ?: return null

            return MigrationSourceItem(
                source,
                si.sourceEnabled,
            )
        }
    }
}
