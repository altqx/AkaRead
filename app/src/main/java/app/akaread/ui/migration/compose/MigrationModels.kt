package app.akaread.ui.migration.compose

import app.akaread.ui.migration.MangaItem
import app.akaread.ui.migration.SourceItem

data class MigrationUiState(
    val isSourceList: Boolean = true,
    val sources: List<SourceItem> = emptyList(),
    val mangas: List<MangaItem> = emptyList(),
)
