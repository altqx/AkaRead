package eu.kanade.tachiyomi.ui.migration.compose

import eu.kanade.tachiyomi.ui.migration.MangaItem
import eu.kanade.tachiyomi.ui.migration.SourceItem

data class MigrationUiState(
    val isSourceList: Boolean = true,
    val sources: List<SourceItem> = emptyList(),
    val mangas: List<MangaItem> = emptyList(),
)
