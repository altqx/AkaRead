package app.akaread.ui.migration.manga.process.compose

import app.akaread.data.database.models.Manga
import app.akaread.ui.migration.manga.process.MigratingManga

enum class MigrationProcessAction {
    SEARCH_MANUALLY,
    SKIP,
    MIGRATE_NOW,
    COPY_NOW,
}

data class BatchMigrationUiState(
    val completed: Int = 0,
    val total: Int = 0,
    val currentTitle: String = "",
    val isCopy: Boolean = false,
)

data class MigrationProcessUiState(
    val items: List<MigratingManga> = emptyList(),
    val rows: Map<Long, MigrationProcessRowUi> = emptyMap(),
    val reloadToken: Int = 0,
    val doneCount: Int = 0,
    val totalCount: Int = 0,
    val allDone: Boolean = false,
    val batchMigration: BatchMigrationUiState? = null,
)

data class MigrationProcessCardUi(
    val manga: Manga,
    val sourceName: String,
    val latestText: String,
)

data class MigrationProcessRowUi(
    val mangaId: Long,
    val from: MigrationProcessCardUi? = null,
    val to: MigrationProcessCardUi? = null,
    val hasResult: Boolean = false,
)
