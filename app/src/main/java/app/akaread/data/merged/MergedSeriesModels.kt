package app.akaread.data.merged

import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoNumber

@Serializable
enum class MergedDedupeMode {
    NONE,
    PRIORITY,
    SCANLATOR_PRIORITY,
    ;

    companion object {
        fun fromOrdinal(ordinal: Int): MergedDedupeMode = entries.getOrElse(ordinal) { PRIORITY }
    }
}

@Serializable
data class MergeSettings(
    val dedupeMode: MergedDedupeMode = MergedDedupeMode.PRIORITY,
    val sourcePriorityOrder: List<Long> = emptyList(),
    val downloadFallbackEnabled: Boolean = true,
    val syncReadAcrossMerged: Boolean = true,
) {
    fun priorityIndexOf(
        sourceId: Long,
        fallbackIndex: Int = Int.MAX_VALUE,
    ): Int {
        val index = sourcePriorityOrder.indexOf(sourceId)
        return if (index >= 0) index else fallbackIndex
    }
}

@Serializable
data class MergedSeriesKey(
    val url: String,
    val sourceId: Long,
)

@Serializable
data class MergedSeriesReference(
    val url: String,
    val sourceId: Long,
    val title: String = "",
    val priority: Int = 0,
    val enabled: Boolean = true,
    val getChapterUpdates: Boolean = true,
) {
    val key: MergedSeriesKey
        get() = MergedSeriesKey(url = url, sourceId = sourceId)
}

@Serializable
data class MergedSeriesConfig(
    val primaryUrl: String,
    val primarySourceId: Long,
    val references: List<MergedSeriesReference> = emptyList(),
    val settings: MergeSettings = MergeSettings(),
) {
    val primaryKey: MergedSeriesKey
        get() = MergedSeriesKey(url = primaryUrl, sourceId = primarySourceId)

    fun orderedEnabledReferences(): List<MergedSeriesReference> {
        val enabled = references.filter { it.enabled }
        return enabled
            .withIndex()
            .sortedWith(
                compareBy<IndexedValue<MergedSeriesReference>>(
                    { settings.priorityIndexOf(it.value.sourceId, Int.MAX_VALUE) },
                    { it.value.priority },
                    { it.index },
                ),
            ).map { it.value }
    }
}

@Serializable
data class BackupMergedReference(
    @ProtoNumber(1) val url: String,
    @ProtoNumber(2) val sourceId: Long,
    @ProtoNumber(3) val title: String = "",
    @ProtoNumber(4) val priority: Int = 0,
    @ProtoNumber(5) val enabled: Boolean = true,
    @ProtoNumber(6) val getChapterUpdates: Boolean = true,
) {
    fun toReference(): MergedSeriesReference =
        MergedSeriesReference(
            url = url,
            sourceId = sourceId,
            title = title,
            priority = priority,
            enabled = enabled,
            getChapterUpdates = getChapterUpdates,
        )

    companion object {
        fun fromReference(reference: MergedSeriesReference): BackupMergedReference =
            BackupMergedReference(
                url = reference.url,
                sourceId = reference.sourceId,
                title = reference.title,
                priority = reference.priority,
                enabled = reference.enabled,
                getChapterUpdates = reference.getChapterUpdates,
            )
    }
}

@Serializable
data class BackupMergedEntry(
    @ProtoNumber(1) val primaryUrl: String,
    @ProtoNumber(2) val primarySourceId: Long,
    @ProtoNumber(3) val references: List<BackupMergedReference> = emptyList(),
    @ProtoNumber(4) val dedupeMode: Int = MergedDedupeMode.PRIORITY.ordinal,
    @ProtoNumber(5) val sourcePriorityOrder: List<Long> = emptyList(),
    @ProtoNumber(6) val downloadFallbackEnabled: Boolean = true,
    @ProtoNumber(7) val syncReadAcrossMerged: Boolean = true,
) {
    fun toConfig(): MergedSeriesConfig =
        MergedSeriesConfig(
            primaryUrl = primaryUrl,
            primarySourceId = primarySourceId,
            references = references.map { it.toReference() },
            settings =
                MergeSettings(
                    dedupeMode = MergedDedupeMode.fromOrdinal(dedupeMode),
                    sourcePriorityOrder = sourcePriorityOrder,
                    downloadFallbackEnabled = downloadFallbackEnabled,
                    syncReadAcrossMerged = syncReadAcrossMerged,
                ),
        )

    companion object {
        fun fromConfig(config: MergedSeriesConfig): BackupMergedEntry =
            BackupMergedEntry(
                primaryUrl = config.primaryUrl,
                primarySourceId = config.primarySourceId,
                references = config.references.map { BackupMergedReference.fromReference(it) },
                dedupeMode = config.settings.dedupeMode.ordinal,
                sourcePriorityOrder = config.settings.sourcePriorityOrder,
                downloadFallbackEnabled = config.settings.downloadFallbackEnabled,
                syncReadAcrossMerged = config.settings.syncReadAcrossMerged,
            )
    }
}
