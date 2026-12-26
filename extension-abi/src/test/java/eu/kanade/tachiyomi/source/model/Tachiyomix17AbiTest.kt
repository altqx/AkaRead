package eu.kanade.tachiyomi.source.model

import eu.kanade.tachiyomi.source.ResolvableSource
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.SourceMigrator
import eu.kanade.tachiyomi.source.SourceMigrators
import eu.kanade.tachiyomi.source.online.HttpSource
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.Headers
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import kotlin.time.Instant

class Tachiyomix17AbiTest {
    @Test
    fun sourceLanguageNormalizesLegacyValues() {
        assertEquals("mul", sourceWithLang("all").language)
        assertEquals("und", sourceWithLang("").language)
        assertEquals("und", sourceWithLang("other").language)
        assertEquals("en", sourceWithLang("en").language)
        assertEquals("pt-BR", sourceWithLang("pt-BR").language)
    }

    @Test
    fun pageSupportsLegacyAnd17Constructors() {
        val legacy = Page(3, url = "/p/3", imageUrl = "https://cdn/3.png")
        assertEquals(3, legacy.index)
        assertEquals(4, legacy.number)
        assertEquals("/p/3", legacy.url)
        assertEquals("https://cdn/3.png", legacy.imageUrl)
        assertNull(legacy.musicKey)

        val modern = Page(url = "/p/1", imageUrl = "https://cdn/1.png", musicKey = "https://cdn/1.mp3")
        assertEquals(0, modern.index)
        assertEquals(1, modern.number)
        assertEquals("/p/1", modern.url)
        assertEquals("https://cdn/1.png", modern.imageUrl)
        assertEquals("https://cdn/1.mp3", modern.musicKey)

        val empty = Page()
        assertEquals(0, empty.index)
        assertEquals("", empty.url)
        assertNull(empty.imageUrl)
        assertNull(empty.musicKey)
    }

    @Test
    fun chapterBacksLegacyFieldsWith17PropertiesAndCopiesAllFields() {
        val chapter = SChapter.create()
        chapter.url = "/ch/1"
        chapter.name = "Chapter 1"

        chapter.chapter_number = 12f
        assertEquals("12", chapter.number)
        assertEquals(12f, chapter.chapter_number, 0f)

        chapter.number = "12.5"
        assertEquals("12.5", chapter.number)
        assertEquals(12.5f, chapter.chapter_number, 0f)

        chapter.number = "Extra 1"
        assertEquals("Extra 1", chapter.number)
        assertEquals(-1f, chapter.chapter_number, 0f)

        chapter.chapter_number = -2f
        assertNull(chapter.number)
        assertEquals(-2f, chapter.chapter_number, 0f)

        chapter.scanlator = "Alpha,  Beta , "
        assertEquals(listOf("Alpha", "Beta"), chapter.scanlators)
        assertEquals("Alpha, Beta", chapter.scanlator)

        chapter.scanlators = listOf("Gamma", "Delta")
        assertEquals("Gamma, Delta", chapter.scanlator)

        val scheduledAt = Instant.fromEpochSeconds(1_700_000_000L)
        chapter.thumbnail = SChapter.Thumbnail("https://cdn/thumb.jpg", aspectRatio = 1.6)
        assertEquals("https://cdn/thumb.jpg", chapter.thumbnail_url)
        chapter.volume = "Vol. 2"
        chapter.number = "14.0"
        chapter.language = "en"
        chapter.contentAccess = SChapter.ContentAccess.Scheduled(scheduledAt)
        chapter.note = "Release note"
        chapter.stats = SChapter.Stats(views = 1000L, likes = 42L)
        chapter.hasMusic = true
        chapter.memo = JsonObject(mapOf("k" to JsonPrimitive("v")))

        val copy = SChapter.create()
        copy.copyFrom(chapter)
        assertEquals(SChapter.Thumbnail("https://cdn/thumb.jpg", aspectRatio = 1.6), copy.thumbnail)
        assertEquals("Vol. 2", copy.volume)
        assertEquals("14.0", copy.number)
        assertEquals(14f, copy.chapter_number, 0f)
        assertEquals(listOf("Gamma", "Delta"), copy.scanlators)
        assertEquals("en", copy.language)
        assertEquals(SChapter.ContentAccess.Scheduled(scheduledAt), copy.contentAccess)
        assertEquals("Release note", copy.note)
        assertEquals(SChapter.Stats(views = 1000L, likes = 42L), copy.stats)
        assertTrue(copy.hasMusic)
        assertEquals(chapter.memo, copy.memo)

        val legacySource =
            object : SChapter {
                override var url: String = "/legacy"
                override var name: String = "Legacy"
                override var date_upload: Long = 10L
                override var chapter_number: Float = -2f
                override var scanlator: String? = "Solo"
            }
        val fromLegacy = SChapter.create()
        fromLegacy.copyFrom(legacySource)
        assertEquals(-2f, fromLegacy.chapter_number, 0f)
        assertNull(fromLegacy.number)
        assertEquals(listOf("Solo"), fromLegacy.scanlators)
        assertFalse(fromLegacy.hasMusic)
        assertEquals(JsonObject(emptyMap()), legacySource.memo)

        val legacyManga =
            object : SManga {
                override var url: String = "/legacy-manga"
                override var title: String = "Legacy Manga"
                override var artist: String? = null
                override var author: String? = null
                override var description: String? = null
                override var genre: String? = null
                override var status: Int = SManga.UNKNOWN
                override var thumbnail_url: String? = null
                override var initialized: Boolean = false
            }
        assertEquals(UpdateStrategy.ALWAYS_UPDATE, legacyManga.update_strategy)
        assertEquals(JsonObject(emptyMap()), legacyManga.memo)
    }

    @Test
    fun mangaBacksGenreWithGenresAndPreserves17FieldsOnCopyAndSerialization() {
        val manga = SManga.create()
        manga.url = "/m/1"
        manga.title = "Title"
        manga.genre = "Action, Adventure, "
        assertEquals(listOf("Action", "Adventure"), manga.genres)
        assertEquals("Action, Adventure", manga.genre)

        manga.genres = listOf("Sci-Fi", "Slice of Life, Drama")
        assertEquals(listOf("Sci-Fi", "Slice of Life, Drama"), manga.genres)

        manga.altTitles = listOf("Alt 1", "Alt 2")
        manga.banner = "https://cdn/banner.jpg"
        manga.language = "en"
        manga.originalLanguage = "ja"
        manga.contentRating = SManga.ContentRating.Teen
        manga.rating = SManga.Rating(score = 90, votes = 250)
        manga.externalLinks = listOf(SManga.ExternalLink("Official", "https://example.com", language = "ja"))
        manga.extraInfo = listOf(SManga.ExtraInfo("Demographic", "Seinen"))
        manga.trackers = mapOf(SManga.Tracker.AniList to "12345", SManga.Tracker.MyAnimeList to "67890")
        assertEquals(
            listOf(
                "AniList",
                "Bangumi",
                "Comick",
                "Hikka",
                "Kitsu",
                "MangaBaka",
                "MangaUpdates",
                "MyAnimeList",
                "Shikimori",
                "AnimePlanet",
                "NovelUpdates",
            ),
            SManga.Tracker.entries.map { it.name },
        )
        manga.stats = SManga.Stats(followers = 500L, views = 10_000L, likes = 300L)
        manga.readingMode = SManga.ReadingMode.LongStrip
        manga.update_strategy = UpdateStrategy.ONLY_FETCH_ONCE
        manga.initialized = true

        val copied = manga.copy()
        assertEquals(manga.genres, copied.genres)
        assertEquals(manga.altTitles, copied.altTitles)
        assertEquals(manga.banner, copied.banner)
        assertEquals(manga.language, copied.language)
        assertEquals(manga.originalLanguage, copied.originalLanguage)
        assertEquals(manga.contentRating, copied.contentRating)
        assertEquals(manga.rating, copied.rating)
        assertEquals(manga.externalLinks, copied.externalLinks)
        assertEquals(manga.extraInfo, copied.extraInfo)
        assertEquals(manga.trackers, copied.trackers)
        assertEquals(manga.stats, copied.stats)
        assertEquals(manga.readingMode, copied.readingMode)
        assertEquals(UpdateStrategy.ONLY_FETCH_ONCE, copied.update_strategy)

        val copyFromTarget = SManga.create()
        copyFromTarget.url = "/m/1"
        copyFromTarget.title = "Title"
        copyFromTarget.copyFrom(manga)
        assertEquals(manga.genres, copyFromTarget.genres)
        assertEquals(manga.rating, copyFromTarget.rating)
        assertEquals(manga.trackers, copyFromTarget.trackers)
        assertEquals(manga.readingMode, copyFromTarget.readingMode)

        val restoredRating = roundtripSerialize(manga.rating)
        val restoredLinks = roundtripSerialize(manga.externalLinks)
        val restoredExtra = roundtripSerialize(manga.extraInfo)
        val restoredTrackers = roundtripSerialize(manga.trackers)
        val restoredStats = roundtripSerialize(manga.stats)
        assertEquals(manga.rating, restoredRating)
        assertEquals(manga.externalLinks, restoredLinks)
        assertEquals(manga.extraInfo, restoredExtra)
        assertEquals(manga.trackers, restoredTrackers)
        assertEquals(manga.stats, restoredStats)
    }

    @Test
    fun chapterWith17TypesRoundtripsJavaSerialization() {
        val thumbnail = SChapter.Thumbnail("https://cdn/t.png", 1.25)
        val access = SChapter.ContentAccess.Scheduled(Instant.fromEpochSeconds(1_800_000_000L))
        val stats = SChapter.Stats(views = 12L, likes = 3L)
        assertEquals(thumbnail, roundtripSerialize(thumbnail))
        assertEquals(access, roundtripSerialize(access))
        assertEquals(stats, roundtripSerialize(stats))
        assertEquals(SChapter.ContentAccess.Open, roundtripSerialize(SChapter.ContentAccess.Open))
        assertEquals(SChapter.ContentAccess.Locked, roundtripSerialize(SChapter.ContentAccess.Locked))
        assertEquals(SChapter.ContentAccess.Unlocked, roundtripSerialize(SChapter.ContentAccess.Unlocked))
    }

    @Test
    fun mangaUpdateSupportsEagerAndLazySuspendConstructors() =
        runBlocking {
            val manga = SManga.create().apply {
                url = "/m/1"
                title = "One"
            }
            val chapter = SChapter.create().apply {
                url = "/c/1"
                name = "Ch 1"
            }

            val eager = SMangaUpdate(manga, listOf(chapter))
            assertEquals(manga, eager.manga)
            assertEquals(listOf(chapter), eager.chapters)
            assertEquals(manga, eager.getManga())
            assertEquals(listOf(chapter), eager.getChapters())
            assertNull(eager.related)

            var mangaCalls = 0
            var chapterCalls = 0
            val lazy =
                SMangaUpdate(
                    fetchManga = {
                        mangaCalls++
                        manga
                    },
                    fetchChapters = {
                        chapterCalls++
                        listOf(chapter)
                    },
                    related = { listOf(manga) },
                )
            assertEquals(manga, lazy.getManga())
            assertEquals(manga, lazy.getManga())
            assertEquals(listOf(chapter), lazy.getChapters())
            assertEquals(listOf(chapter), lazy.getChapters())
            assertEquals(1, mangaCalls)
            assertEquals(1, chapterCalls)
            assertEquals(listOf(manga), lazy.related?.invoke())

            val mixed = SMangaUpdate(manga, chapters = suspend { listOf(chapter) })
            assertEquals(manga, mixed.mangaProvider().invoke())
            assertEquals(listOf(chapter), mixed.chaptersProvider().invoke())
            assertEquals(listOf(manga), SMangaUpdate(manga, listOf(chapter), listOf(manga)).related?.invoke())

            val resource: ResolvableSource.Resource = ResolvableSource.Resource.Manga(manga, chapter)
            assertTrue(resource is ResolvableSource.Resource.Manga)
        }

    @Test
    fun httpSourceGetMusicDispatchesMusicRequest() =
        runBlocking {
            var requestedUrl: String? = null
            val testClient =
                OkHttpClient
                    .Builder()
                    .addInterceptor { chain ->
                        val request = chain.request()
                        requestedUrl = request.url.toString()
                        Response
                            .Builder()
                            .request(request)
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body("audio-bytes".toResponseBody("audio/mpeg".toMediaType()))
                            .build()
                    }.build()

            val source =
                object : HttpSource() {
                    override val name: String = "MusicTest"
                    override val baseUrl: String = "https://example.com"
                    override val lang: String = "en"
                    override val supportsLatest: Boolean = false
                    override val client: OkHttpClient = testClient

                    override fun headersBuilder(): Headers.Builder = Headers.Builder()
                }

            val page = Page(url = "/p/1", imageUrl = "https://example.com/1.png", musicKey = "https://cdn.example.com/bgm.mp3")
            source.getMusic(page).use { response ->
                assertEquals(200, response.code)
                assertEquals("audio-bytes", response.body.string())
            }
            assertEquals("https://cdn.example.com/bgm.mp3", requestedUrl)
        }

    @Test
    fun sourceMigratorAndFactoryExposeAbiContract() =
        runBlocking {
            val defaultMigrator =
                object : SourceMigrator {
                    override val version: Int = 2
                    override val sourceId: Long = 200L

                    override suspend fun migrate(entries: List<SourceMigrator.Entry>): List<SManga?> =
                        entries.map { entry ->
                            entry.manga.copy().apply { url = "/v2${entry.manga.url}" }
                        }
                }
            val factory =
                object : SourceMigrators {
                    override fun invoke(): List<SourceMigrator> = listOf(defaultMigrator)
                }

            assertEquals(emptySet<Long>(), defaultMigrator.fromSourceIds)
            val migrators = factory()
            assertEquals(1, migrators.size)
            val input = SManga.create().apply {
                url = "/old"
                title = "Old"
            }
            val result = migrators.single().migrate(listOf(SourceMigrator.Entry(100L, input)))
            assertEquals(1, result.size)
            assertEquals("/v2/old", result.single()?.url)
            assertEquals("Old", result.single()?.title)
        }

    private fun sourceWithLang(lang: String): Source =
        object : Source {
            override val id: Long = 1L
            override val name: String = "Test"
            override val lang: String = lang
        }

    @Suppress("UNCHECKED_CAST")
    private fun <T> roundtripSerialize(value: T): T {
        val bytes =
            ByteArrayOutputStream().use { baos ->
                ObjectOutputStream(baos).use { it.writeObject(value) }
                baos.toByteArray()
            }
        return ObjectInputStream(ByteArrayInputStream(bytes)).use { it.readObject() as T }
    }
}
