package eu.kanade.tachiyomi.ui.migration.manga.process.compose

import eu.kanade.tachiyomi.data.database.models.Manga
import eu.kanade.tachiyomi.ui.migration.manga.process.MigratingManga

enum class MigrationProcessAction {
    SEARCH_MANUALLY,
    SKIP,
    MIGRATE_NOW,
    COPY_NOW,
}

data class MigrationProcessUiState(
    val items: List<MigratingManga> = emptyList(),
    val rows: Map<Long, MigrationProcessRowUi> = emptyMap(),
    val reloadToken: Int = 0,
    val doneCount: Int = 0,
    val totalCount: Int = 0,
    val allDone: Boolean = false,
    val skippedCount: Int = 0,
)

data class MigrationProcessCardUi(
    val manga: Manga,
    val sourceName: String,
    val latestText: String,
    val chapterCount: Int,
)

data class MigrationProcessRowUi(
    val mangaId: Long,
    val status: Int,
    val from: MigrationProcessCardUi? = null,
    val to: MigrationProcessCardUi? = null,
    val hasResult: Boolean = false,
)
