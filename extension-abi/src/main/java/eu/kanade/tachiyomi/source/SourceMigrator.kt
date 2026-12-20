package eu.kanade.tachiyomi.source

import eu.kanade.tachiyomi.source.model.SManga

interface SourceMigrator {
    val version: Int
    val sourceId: Long
    val fromSourceIds: Set<Long>
        get() = emptySet()

    suspend fun migrate(entries: List<Entry>): List<SManga?>

    class Entry(
        val sourceId: Long,
        val manga: SManga,
    )
}
