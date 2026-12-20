package eu.kanade.tachiyomi.source.online

import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.SMangaUpdate
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HttpSourceTest {
    @Test
    fun overridesGetMangaUpdateDetectsOnlyRealOverrides() {
        val plainSource =
            object : HttpSource() {
                override val name: String = "Plain"
                override val lang: String = "en"
                override val baseUrl: String = "https://example.com"
                override val supportsLatest: Boolean = false
            }
        val overridingSource =
            object : HttpSource() {
                override val name: String = "Override"
                override val lang: String = "en"
                override val baseUrl: String = "https://example.com"
                override val supportsLatest: Boolean = false

                override suspend fun getMangaUpdate(
                    manga: SManga,
                    chapters: List<SChapter>,
                    fetchDetails: Boolean,
                    fetchChapters: Boolean,
                ): SMangaUpdate = SMangaUpdate(manga, chapters)
            }

        assertFalse(plainSource.overridesGetMangaUpdate)
        assertTrue(overridingSource.overridesGetMangaUpdate)
    }
}
