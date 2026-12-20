package app.akaread.ui.navigation

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class AkaNavKeyTest {
    private val json = Json { encodeDefaults = false }

    @Test
    fun `polymorphic serialization roundtrips typed params and id lists`() {
        val keys: List<AkaNavKey> =
            listOf(
                AkaNavKey.Library,
                AkaNavKey.Recents(viewType = 2),
                AkaNavKey.Browse,
                AkaNavKey.GlobalSearch(query = "akira"),
                AkaNavKey.SourceBrowse(sourceId = 42L, query = null, useLatest = true),
                AkaNavKey.MangaDetails(mangaId = 1001L, fromCatalogue = true),
                AkaNavKey.FilteredLibrary(
                    title = "Tracked Ongoing",
                    queryText = "dragon",
                    filterStatus = listOf(1L, 2L),
                    filterSources = listOf(10L, 20L),
                    filterMangaType = listOf(3L),
                    filterLanguages = listOf("en", "ja"),
                    filterCategories = listOf(4L, 5L),
                    filterTags = listOf("Action", "Sci-Fi"),
                    filterTracked = true,
                    filterTrackingScore = 8,
                    filterStartYear = 2024,
                ),
                AkaNavKey.FilteredLibrary(title = "Defaults"),
                AkaNavKey.ExtensionDetails(sourceId = 7L, pkgName = "eu.kanade.tachiyomi.extension.en.sample"),
                AkaNavKey.Repo(repoUrl = "https://example.com/repo.json"),
                AkaNavKey.PreMigration(mangaIds = listOf(1L, 2L, 3L)),
                AkaNavKey.MigrationList(mangaIds = emptyList(), extraSearchParams = "lang:en"),
                AkaNavKey.MigrationMangaSearch(mangaId = 99L, sourceIds = listOf(100L, 200L)),
                AkaNavKey.Onboarding,
            )

        keys.forEach { original ->
            val encoded = json.encodeToString<AkaNavKey>(original)
            val decoded = json.decodeFromString<AkaNavKey>(encoded)
            assertEquals(original, decoded)
        }
    }
}
