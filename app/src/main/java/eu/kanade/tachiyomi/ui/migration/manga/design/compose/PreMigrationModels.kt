package eu.kanade.tachiyomi.ui.migration.manga.design.compose

import eu.kanade.tachiyomi.source.online.HttpSource

data class PreMigrationSourceUi(
    val source: HttpSource,
    val enabled: Boolean,
    val displayName: String,
)

data class PreMigrationUiState(
    val sources: List<PreMigrationSourceUi> = emptyList(),
)
