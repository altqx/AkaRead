package app.akaread.ui.library.search

import app.akaread.data.database.models.LibraryManga
import app.akaread.data.database.models.MangaImpl
import app.akaread.ui.library.MangaSearchCache
import app.akaread.ui.library.resolveMangaLanguage
import eu.kanade.tachiyomi.source.model.SManga
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

class LibrarySearchTest {
    @Test
    fun comparesScoresAndUnreadCountsWithGroupedExclusions() {
        val query = QueryNode.from("""unread>0 score>=8 -(tag:Action || title:"Volume One")""")
        val excluded =
            OrNode(
                listOf(
                    FieldQueryNode(MangaField.GENRE, "Action", false),
                    FieldQueryNode(MangaField.TITLE, "Volume One", false),
                ),
            )
        assertEquals(
            AndNode(
                listOf(
                    ComparisonQueryNode(ComparisonField.UNREAD, "0", Comparator.GT, false),
                    ComparisonQueryNode(ComparisonField.SCORE, "8", Comparator.GTE, false),
                    NotNode(excluded),
                ),
            ),
            query,
        )
    }

    @Test
    fun handlesEmptyValuesAndNormalizesApostrophes() {
        assertEquals(FieldQueryNode(MangaField.AUTHOR, "", false), QueryNode.from("author:''"))
        assertEquals(GeneralQueryNode("King's", false), QueryNode.from("King’s"))
        assertEquals(GeneralQueryNode("abc:def", false), QueryNode.from("abc:def"))
    }

    @Test
    fun matchesNotesInScopedAndUnscopedQueries() {
        assertEquals(FieldQueryNode(MangaField.NOTES, "hiatus", false), QueryNode.from("notes:hiatus"))
        assertEquals(FieldQueryNode(MangaField.NOTES, "check next", false), QueryNode.from("""note:"check next""""))
        assertEquals(FieldQueryNode(MangaField.NOTES, "", false), QueryNode.from("notes:''"))
        assertFalse(MangaField.NOTES.fieldOnly)

        val mangaWithNotes =
            MangaImpl().apply {
                favorite = false
                title = "Silver Spoon"
                notes = "On hiatus — author’s note: check next spring"
            }
        val mangaWithoutNotes =
            MangaImpl().apply {
                favorite = false
                title = "Plain Title"
                notes = ""
            }

        assertTrue((QueryNode.from("notes:hiatus") as FieldQueryNode).matchesText(mangaWithNotes.notes))
        assertTrue((QueryNode.from("note:author's") as FieldQueryNode).matchesText(mangaWithNotes.notes))
        assertFalse((QueryNode.from("notes:completed") as FieldQueryNode).matchesText(mangaWithNotes.notes))
        assertTrue((QueryNode.from("notes:''") as FieldQueryNode).matchesText(mangaWithoutNotes.notes))
        assertFalse((QueryNode.from("notes:''") as FieldQueryNode).matchesText(mangaWithNotes.notes))
        assertTrue((QueryNode.from("hiatus") as GeneralQueryNode).matchesGeneralField(MangaField.NOTES, mangaWithNotes))
        assertFalse((QueryNode.from("hiatus") as GeneralQueryNode).matchesGeneralField(MangaField.NOTES, mangaWithoutNotes))
    }

    @Test
    fun matchesAltTitlesInGeneralTitleAndAltQueries() {
        assertEquals(FieldQueryNode(MangaField.ALT_TITLE, "frieren", false), QueryNode.from("alt:frieren"))
        assertEquals(FieldQueryNode(MangaField.ALT_TITLE, "sousou", false), QueryNode.from("alttitle:sousou"))
        assertEquals(FieldQueryNode(MangaField.ALT_TITLE, "frieren", true), QueryNode.from("-alt:frieren"))
        assertEquals(FieldQueryNode(MangaField.ALT_TITLE, "", false), QueryNode.from("alt:''"))
        assertTrue(MangaField.ALT_TITLE.fieldOnly)

        val mangaWithAlts =
            MangaImpl().apply {
                favorite = false
                title = "Frieren: Beyond Journey's End"
                altTitles = listOf("Sousou no Frieren", "Frieren’s Farewell", "葬送のフリーレン")
            }
        val mangaWithoutAlts =
            MangaImpl().apply {
                favorite = false
                title = "Solo Title"
                altTitles = emptyList()
            }

        assertTrue((QueryNode.from("sousou") as GeneralQueryNode).matchesGeneralField(MangaField.TITLE, mangaWithAlts))
        assertTrue((QueryNode.from("\"Frieren's Farewell\"") as GeneralQueryNode).matchesGeneralField(MangaField.TITLE, mangaWithAlts))
        assertTrue((QueryNode.from("フリーレン") as GeneralQueryNode).matchesGeneralField(MangaField.TITLE, mangaWithAlts))
        assertFalse((QueryNode.from("sousou") as GeneralQueryNode).matchesGeneralField(MangaField.TITLE, mangaWithoutAlts))

        assertTrue((QueryNode.from("title:sousou") as FieldQueryNode).matchesTitle(mangaWithAlts))
        assertTrue((QueryNode.from("title:beyond") as FieldQueryNode).matchesTitle(mangaWithAlts))
        assertFalse((QueryNode.from("-title:sousou") as FieldQueryNode).matchesTitle(mangaWithAlts))
        assertTrue((QueryNode.from("-title:other") as FieldQueryNode).matchesTitle(mangaWithAlts))
        assertFalse((QueryNode.from("title:''") as FieldQueryNode).matchesTitle(mangaWithAlts))

        assertTrue((QueryNode.from("alt:sousou") as FieldQueryNode).matchesAltTitle(mangaWithAlts))
        assertTrue((QueryNode.from("alttitle:Frieren's") as FieldQueryNode).matchesAltTitle(mangaWithAlts))
        assertFalse((QueryNode.from("alt:beyond") as FieldQueryNode).matchesAltTitle(mangaWithAlts))
        assertFalse((QueryNode.from("-alt:sousou") as FieldQueryNode).matchesAltTitle(mangaWithAlts))
        assertTrue((QueryNode.from("-alt:missing") as FieldQueryNode).matchesAltTitle(mangaWithAlts))
        assertTrue((QueryNode.from("alt:''") as FieldQueryNode).matchesAltTitle(mangaWithoutAlts))
        assertFalse((QueryNode.from("alt:''") as FieldQueryNode).matchesAltTitle(mangaWithAlts))
        assertTrue((QueryNode.from("-alt:''") as FieldQueryNode).matchesAltTitle(mangaWithAlts))
        assertFalse((QueryNode.from("-alt:''") as FieldQueryNode).matchesAltTitle(mangaWithoutAlts))
    }

    @Test
    fun matchesLanguageAndOriginalLanguageByTagDisplayNameAndFallback() {
        val translatedManga =
            libraryManga(title = "Solo Leveling").apply {
                language = "en"
                originalLanguage = "ko"
            }
        val regionalManga =
            libraryManga(title = "Bocchi").apply {
                language = "pt-BR"
                originalLanguage = "ja"
            }
        val fallbackOnlyManga = libraryManga(title = "Classic")

        assertTrue(QueryNode.from("lang:en").matches(translatedManga))
        assertTrue(QueryNode.from("lang:english").matches(translatedManga))
        assertTrue(QueryNode.from("language:ko").matches(translatedManga))
        assertTrue(QueryNode.from("lang:korean").matches(translatedManga))
        assertTrue(QueryNode.from("lang:한국어").matches(translatedManga))
        assertFalse(QueryNode.from("lang:ja").matches(translatedManga))
        assertTrue(QueryNode.from("-lang:ja").matches(translatedManga))
        assertFalse(QueryNode.from("-lang:ko").matches(translatedManga))

        assertTrue(QueryNode.from("lang:pt-br").matches(regionalManga, fallbackLanguage = { "en" }))
        assertTrue(QueryNode.from("lang:portuguese").matches(regionalManga, fallbackLanguage = { "en" }))
        assertTrue(QueryNode.from("lang:ja").matches(regionalManga, fallbackLanguage = { "en" }))
        assertTrue(QueryNode.from("lang:japanese").matches(regionalManga, fallbackLanguage = { "en" }))
        assertTrue(QueryNode.from("lang:日本語").matches(regionalManga, fallbackLanguage = { "en" }))
        assertFalse(QueryNode.from("lang:en").matches(regionalManga, fallbackLanguage = { "en" }))

        assertTrue(QueryNode.from("lang:en").matches(fallbackOnlyManga, fallbackLanguage = { "en" }))
        assertTrue(QueryNode.from("lang:english").matches(fallbackOnlyManga, fallbackLanguage = { "en" }))
        assertTrue(QueryNode.from("lang:all").matches(fallbackOnlyManga, fallbackLanguage = { "all" }))
        assertFalse(QueryNode.from("lang:allar").matches(fallbackOnlyManga, fallbackLanguage = { "all" }))
        assertTrue(QueryNode.from("lang:''").matches(fallbackOnlyManga))
        assertFalse(QueryNode.from("lang:''").matches(translatedManga))

        assertTrue(QueryNode.from("origlang:ko").matches(translatedManga))
        assertTrue(QueryNode.from("original_language:korean").matches(translatedManga))
        assertFalse(QueryNode.from("origlang:en").matches(translatedManga))
        assertTrue(QueryNode.from("origlang:''").matches(fallbackOnlyManga))
        assertFalse(QueryNode.from("origlang:''").matches(translatedManga))

        assertTrue(QueryNode.from("ko").matches(translatedManga))
        assertTrue(QueryNode.from("korean").matches(translatedManga))
        assertTrue(QueryNode.from("ja").matches(regionalManga))
        assertTrue(QueryNode.from("japanese").matches(regionalManga))
        assertFalse(QueryNode.from("an").matches(translatedManga))
        assertFalse(QueryNode.from("a").matches(regionalManga))

        var fallbackCalled = false
        assertEquals(
            "ja",
            resolveMangaLanguage(" ja ") {
                fallbackCalled = true
                "en"
            },
        )
        assertFalse(fallbackCalled)
        assertEquals("en", resolveMangaLanguage(null) { "en" })
        assertEquals("en", resolveMangaLanguage("   ") { "en" })
        assertNull(resolveMangaLanguage("") { null })
    }

    @Test
    fun matchesContentRatingAcrossLevelsNsfwAndNegation() {
        val safe = libraryManga(title = "Yotsuba").apply { contentRating = SManga.ContentRating.SAFE }
        val suggestive = libraryManga(title = "Dress Up").apply { contentRating = SManga.ContentRating.SUGGESTIVE }
        val erotica = libraryManga(title = "Velvet").apply { contentRating = SManga.ContentRating.EROTICA }
        val pornographic = libraryManga(title = "Midnight").apply { contentRating = SManga.ContentRating.PORNOGRAPHIC }
        val unrated = libraryManga(title = "Mystery")

        assertTrue(QueryNode.from("safe").matches(safe))
        assertFalse(QueryNode.from("safe").matches(suggestive))
        assertFalse(QueryNode.from("sa").matches(safe))

        assertTrue(QueryNode.from("suggestive").matches(suggestive))
        assertFalse(QueryNode.from("nsfw").matches(safe))
        assertFalse(QueryNode.from("nsfw").matches(suggestive))
        assertTrue(QueryNode.from("nsfw").matches(erotica))
        assertTrue(QueryNode.from("nsfw").matches(pornographic))
        assertFalse(QueryNode.from("nsfw").matches(unrated))

        assertTrue(QueryNode.from("erotica").matches(erotica))
        assertTrue(QueryNode.from("pornographic").matches(pornographic))
        assertTrue(QueryNode.from("-nsfw").matches(safe))
        assertTrue(QueryNode.from("-nsfw").matches(suggestive))
        assertFalse(QueryNode.from("-nsfw").matches(erotica))
        assertFalse(QueryNode.from("-nsfw").matches(pornographic))

        assertTrue(QueryNode.from("rating:sugg").matches(suggestive))
        assertTrue(QueryNode.from("content_rating:porn").matches(pornographic))
        assertTrue(QueryNode.from("contentrating:nsfw").matches(erotica))
        assertFalse(QueryNode.from("-rating:nsfw").matches(pornographic))
        assertTrue(QueryNode.from("rating:''").matches(unrated))
        assertFalse(QueryNode.from("rating:''").matches(safe))
    }

    @Test
    fun matchesExtraInfoByKeyValuePrefixAndCombinedBooleanQueries() {
        val manga =
            libraryManga(title = "Chainsaw Man").apply {
                language = "en"
                originalLanguage = "ja"
                contentRating = SManga.ContentRating.SUGGESTIVE
                extraInfo =
                    listOf(
                        SManga.ExtraInfo("Publisher", "Shueisha"),
                        SManga.ExtraInfo("Magazine", "Weekly Shonen Jump’s Plus"),
                    )
            }
        val other = libraryManga(title = "Unrelated")

        assertTrue(QueryNode.from("Shueisha").matches(manga))
        assertTrue(QueryNode.from("Magazine").matches(manga))
        assertTrue(QueryNode.from("Shonen Jump's").matches(manga))
        assertTrue(QueryNode.from("Publisher:Shueisha").matches(manga))
        assertTrue(QueryNode.from("""Magazine:"Weekly Shonen Jump's"""").matches(manga))
        assertTrue(QueryNode.from("info:Shueisha").matches(manga))
        assertFalse(QueryNode.from("Publisher:Kodansha").matches(manga))
        assertFalse(QueryNode.from("-Shueisha").matches(manga))
        assertTrue(QueryNode.from("-Shueisha").matches(other))
        assertTrue(QueryNode.from("info:''").matches(other))
        assertFalse(QueryNode.from("info:''").matches(manga))

        assertTrue(QueryNode.from("""lang:ja Shueisha -nsfw""").matches(manga))
        assertFalse(QueryNode.from("""lang:ko Shueisha -nsfw""").matches(manga))
        assertTrue(QueryNode.from("""(lang:ko || lang:ja) && rating:suggestive && Publisher:Shueisha""").matches(manga))
    }

    @Test
    fun comparesDateAddedAndNextUpdateAcrossDayBoundariesAndTimezoneChanges() {
        val originalTz = TimeZone.getDefault()
        try {
            val utc = TimeZone.getTimeZone("UTC")
            TimeZone.setDefault(utc)
            val zone = ZoneId.of("UTC")
            val day = LocalDate.of(2026, 6, 15)
            val startOfDay = day.atStartOfDay(zone).toInstant().toEpochMilli()
            val endOfDay = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1L
            val prevDayEnd = startOfDay - 1L
            val nextDayStart = endOfDay + 1L

            val beforeDay = libraryManga("Before").apply { date_added = prevDayEnd }
            val atStart = libraryManga("Start").apply { date_added = startOfDay }
            val atEnd = libraryManga("End").apply { date_added = endOfDay }
            val afterDay = libraryManga("After").apply { date_added = nextDayStart }

            val eqQuery = QueryNode.from("added=2026-06-15")
            assertFalse(eqQuery.matches(beforeDay))
            assertTrue(eqQuery.matches(atStart))
            assertTrue(eqQuery.matches(atEnd))
            assertFalse(eqQuery.matches(afterDay))

            val gteQuery = QueryNode.from("added>=2026-06-15")
            assertFalse(gteQuery.matches(beforeDay))
            assertTrue(gteQuery.matches(atStart))
            assertTrue(gteQuery.matches(afterDay))

            val gtQuery = QueryNode.from("added>2026-06-15")
            assertFalse(gtQuery.matches(atEnd))
            assertTrue(gtQuery.matches(afterDay))

            val lteQuery = QueryNode.from("added<=2026-06-15")
            assertTrue(lteQuery.matches(beforeDay))
            assertTrue(lteQuery.matches(atEnd))
            assertFalse(lteQuery.matches(afterDay))

            val ltQuery = QueryNode.from("added<2026-06-15")
            assertTrue(ltQuery.matches(beforeDay))
            assertFalse(ltQuery.matches(atStart))

            assertFalse(QueryNode.from("added>=not-a-date").matches(atStart))
            assertTrue(QueryNode.from("-added>=2026-06-15").matches(beforeDay))

            val dueIn3 = libraryManga("Due3").apply { next_update = startOfDay + TimeUnit.DAYS.toMillis(3) }
            val dueIn7End = libraryManga("Due7End").apply { next_update = day.plusDays(8).atStartOfDay(zone).toInstant().toEpochMilli() - 1L }
            val dueIn8 = libraryManga("Due8").apply { next_update = day.plusDays(8).atStartOfDay(zone).toInstant().toEpochMilli() }
            val noNext = libraryManga("None").apply { next_update = 0L }

            val smartDroppingSoon = QueryNode.from("nu<=7")
            assertTrue(smartDroppingSoon.matches(dueIn3, nowMillis = startOfDay))
            assertTrue(smartDroppingSoon.matches(dueIn7End, nowMillis = startOfDay))
            assertFalse(smartDroppingSoon.matches(dueIn8, nowMillis = startOfDay))
            assertFalse(smartDroppingSoon.matches(noNext, nowMillis = startOfDay))
            assertTrue(QueryNode.from("nu>=2026-06-18").matches(dueIn3, nowMillis = startOfDay))

            TimeZone.setDefault(TimeZone.getTimeZone("America/Los_Angeles"))
            assertFalse(eqQuery.matches(atStart))
            assertTrue(ltQuery.matches(atStart))
        } finally {
            TimeZone.setDefault(originalTz)
        }
    }

    @Test
    fun languageSearchTermsReflectLocaleChangesWithoutStaleCache() {
        val originalLocale = Locale.getDefault()
        try {
            Locale.setDefault(Locale.ENGLISH)
            val englishTerms = languageSearchTerms("ja")
            assertTrue(englishTerms.any { it.equals("Japanese", ignoreCase = true) })

            val manga = libraryManga("Vagabond").apply { originalLanguage = "ja" }
            assertTrue(QueryNode.from("lang:Japanese").matches(manga))

            Locale.setDefault(Locale.FRENCH)
            val frenchTerms = languageSearchTerms("ja")
            assertTrue(frenchTerms.any { it.equals("japonais", ignoreCase = true) })
            assertTrue(QueryNode.from("lang:japonais").matches(manga))
            assertTrue(QueryNode.from("japonais").matches(manga))
        } finally {
            Locale.setDefault(originalLocale)
        }
    }

    @Test
    fun searchCacheMatchesAllQueryTypesAndInvalidatesOnFieldOrLocaleMutation() {
        val originalLocale = Locale.getDefault()
        try {
            Locale.setDefault(Locale.ENGLISH)
            val manga =
                libraryManga("Frieren’s Journey").apply {
                    author = "Kanehito Yamada"
                    artist = "Tsukasa Abe"
                    notes = "Author’s hiatus note"
                    genre = "Adventure, Fantasy, Drama"
                    altTitles = listOf("Sousou no Frieren")
                    language = "en"
                    originalLanguage = "ja"
                    contentRating = SManga.ContentRating.SAFE
                    extraInfo = listOf(SManga.ExtraInfo("Publisher", "Shogakukan"))
                    unread = 5
                    score = 9.2f
                }
            var seriesTypeCalls = 0
            val cache =
                MangaSearchCache { rawGenre, locale ->
                    seriesTypeCalls++
                    val base = if (rawGenre?.contains("Manhwa", ignoreCase = true) == true) "manhwa" else "manga"
                    "$base-${locale.language}"
                }

            val queries =
                listOf(
                    "frieren's",
                    "sousou",
                    "yamada",
                    "hiatus",
                    "fantasy",
                    "type:manga-en",
                    "lang:japanese",
                    "origlang:ja",
                    "safe",
                    "Publisher:Shogakukan",
                    "unread>=5 score>=9",
                    "nonexistent_token_xyz",
                )
            for (raw in queries) {
                val node = QueryNode.from(raw)
                val cachedResult = node.matchesWithCache(manga, cache, normalizedSourceName = "MangaDex", fallbackLanguage = "en")
                val expected = raw != "nonexistent_token_xyz"
                assertEquals("Query '$raw'", expected, cachedResult)
            }
            assertEquals(1, seriesTypeCalls)

            QueryNode.from("fantasy").matchesWithCache(manga, cache, normalizedSourceName = "MangaDex")
            assertEquals(1, seriesTypeCalls)

            manga.genre = "Action, Manhwa"
            assertTrue(QueryNode.from("tag:action").matchesWithCache(manga, cache))
            assertFalse(QueryNode.from("tag:fantasy").matchesWithCache(manga, cache))
            assertTrue(QueryNode.from("type:manhwa-en").matchesWithCache(manga, cache))
            assertEquals(2, seriesTypeCalls)

            manga.title = "Updated Title"
            assertTrue(QueryNode.from("Updated Title").matchesWithCache(manga, cache))
            assertFalse(QueryNode.from("Frieren's").matchesWithCache(manga, cache))

            Locale.setDefault(Locale.FRENCH)
            assertTrue(QueryNode.from("type:manhwa-fr").matchesWithCache(manga, cache))
            assertTrue(QueryNode.from("japonais").matchesWithCache(manga, cache))
            assertEquals(3, seriesTypeCalls)
        } finally {
            Locale.setDefault(originalLocale)
        }
    }

    private fun libraryManga(title: String): LibraryManga =
        LibraryManga().apply {
            favorite = false
            this.title = title
        }
}
