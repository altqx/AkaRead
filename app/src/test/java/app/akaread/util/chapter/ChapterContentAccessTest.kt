package app.akaread.util.chapter

import app.akaread.data.database.models.ChapterImpl
import app.akaread.data.database.models.Manga
import app.akaread.data.database.models.MangaImpl
import eu.kanade.tachiyomi.source.model.SChapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset
import java.util.Locale
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class ChapterContentAccessTest {
    private val fixedNow = Instant.fromEpochSeconds(1_750_000_000L)

    private fun chapter(
        id: Long,
        url: String,
        access: SChapter.ContentAccess,
        read: Boolean = false,
        bookmark: Boolean = false,
    ) = ChapterImpl().apply {
        this.id = id
        this.url = url
        this.name = url
        this.chapter_number = id.toFloat()
        this.read = read
        this.bookmark = bookmark
        this.contentAccess = access
    }

    @Test
    fun `isRestricted and isAccessible handle every ContentAccess state including scheduled boundaries`() {
        val futureScheduled = SChapter.ContentAccess.Scheduled(fixedNow + 30.minutes)
        val exactNowScheduled = SChapter.ContentAccess.Scheduled(fixedNow)
        val pastScheduled = SChapter.ContentAccess.Scheduled(fixedNow - 1.seconds)

        assertFalse(SChapter.ContentAccess.Open.isRestricted(fixedNow))
        assertTrue(SChapter.ContentAccess.Open.isAccessible(fixedNow))

        assertFalse(SChapter.ContentAccess.Unlocked.isRestricted(fixedNow))
        assertTrue(SChapter.ContentAccess.Unlocked.isAccessible(fixedNow))

        assertTrue(SChapter.ContentAccess.Locked.isRestricted(fixedNow))
        assertFalse(SChapter.ContentAccess.Locked.isAccessible(fixedNow))

        assertTrue(futureScheduled.isRestricted(fixedNow))
        assertFalse(futureScheduled.isAccessible(fixedNow))

        assertFalse(exactNowScheduled.isRestricted(fixedNow))
        assertTrue(exactNowScheduled.isAccessible(fixedNow))

        assertFalse(pastScheduled.isRestricted(fixedNow))
        assertTrue(pastScheduled.isAccessible(fixedNow))

        val lockedChapter = chapter(1L, "/ch/1", SChapter.ContentAccess.Locked)
        val unlockedChapter = chapter(2L, "/ch/2", SChapter.ContentAccess.Unlocked)
        assertTrue(lockedChapter.isRestricted(fixedNow))
        assertFalse(lockedChapter.isAccessible(fixedNow))
        assertFalse(unlockedChapter.isRestricted(fixedNow))
        assertTrue(unlockedChapter.isAccessible(fixedNow))
    }

    @Test
    fun `accessFilter bitmask is isolated and merged cleanly in chapter_flags`() {
        val otherMasks =
            Manga.CHAPTER_SORT_MASK or
                Manga.CHAPTER_SORT_LOCAL_MASK or
                Manga.CHAPTER_FILTER_LOCAL_MASK or
                Manga.CHAPTER_READ_MASK or
                Manga.CHAPTER_DOWNLOADED_MASK or
                Manga.CHAPTER_BOOKMARKED_MASK or
                Manga.CHAPTER_SORTING_MASK or
                Manga.CHAPTER_DISPLAY_MASK or
                Manga.CHAPTER_THUMBNAIL_MASK
        assertEquals(0, Manga.CHAPTER_ACCESS_MASK and otherMasks)
        assertEquals(Manga.CHAPTER_SHOW_LOCKED, Manga.CHAPTER_SHOW_LOCKED and Manga.CHAPTER_ACCESS_MASK)
        assertEquals(Manga.CHAPTER_SHOW_ACCESSIBLE, Manga.CHAPTER_SHOW_ACCESSIBLE and Manga.CHAPTER_ACCESS_MASK)

        val baselineFlags =
            Manga.CHAPTER_SORT_ASC or
                Manga.CHAPTER_SORT_LOCAL or
                Manga.CHAPTER_FILTER_LOCAL or
                Manga.CHAPTER_SHOW_UNREAD or
                Manga.CHAPTER_SHOW_DOWNLOADED or
                Manga.CHAPTER_SHOW_BOOKMARKED or
                Manga.CHAPTER_SORTING_UPLOAD_DATE or
                Manga.CHAPTER_DISPLAY_NUMBER or
                Manga.CHAPTER_THUMBNAIL_SHOW

        val manga =
            MangaImpl().apply {
                url = "/manga/1"
                title = "Test"
                chapter_flags = baselineFlags
            }

        manga.accessFilter = Manga.CHAPTER_SHOW_LOCKED
        assertEquals(Manga.CHAPTER_SHOW_LOCKED, manga.accessFilter)
        assertEquals(baselineFlags or Manga.CHAPTER_SHOW_LOCKED, manga.chapter_flags)
        assertEquals(Manga.CHAPTER_SHOW_UNREAD, manga.readFilter)
        assertEquals(Manga.CHAPTER_SHOW_DOWNLOADED, manga.downloadedFilter)
        assertEquals(Manga.CHAPTER_SHOW_BOOKMARKED, manga.bookmarkedFilter)
        assertEquals(Manga.CHAPTER_SORTING_UPLOAD_DATE, manga.sorting)
        assertEquals(Manga.CHAPTER_DISPLAY_NUMBER, manga.displayMode)
        assertTrue(manga.showChapterThumbnails)
        assertTrue(manga.usesLocalSort)
        assertTrue(manga.usesLocalFilter)

        manga.accessFilter = Manga.CHAPTER_SHOW_ACCESSIBLE
        assertEquals(Manga.CHAPTER_SHOW_ACCESSIBLE, manga.accessFilter)
        assertEquals(baselineFlags or Manga.CHAPTER_SHOW_ACCESSIBLE, manga.chapter_flags)

        val mergedWithAccessible =
            MangaImpl().apply {
                chapter_flags =
                    Manga.mergeChapterFilterFlags(
                        existingFlags = manga.chapter_flags,
                        readFilter = Manga.CHAPTER_SHOW_READ,
                        downloadedFilter = Manga.SHOW_ALL,
                        bookmarkedFilter = Manga.CHAPTER_SHOW_NOT_BOOKMARKED,
                        hideTitles = false,
                        accessFilter = Manga.CHAPTER_SHOW_LOCKED,
                    )
            }
        assertEquals(Manga.CHAPTER_SHOW_LOCKED, mergedWithAccessible.accessFilter)
        assertEquals(Manga.CHAPTER_SHOW_READ, mergedWithAccessible.readFilter)
        assertEquals(Manga.SHOW_ALL, mergedWithAccessible.downloadedFilter)
        assertEquals(Manga.CHAPTER_SHOW_NOT_BOOKMARKED, mergedWithAccessible.bookmarkedFilter)
        assertEquals(Manga.CHAPTER_DISPLAY_NAME, mergedWithAccessible.displayMode)
        assertFalse(mergedWithAccessible.usesLocalFilter)
        assertTrue(mergedWithAccessible.usesLocalSort)
        assertTrue(mergedWithAccessible.showChapterThumbnails)

        val mergedDefaultClearsAccess =
            MangaImpl().apply {
                chapter_flags =
                    Manga.mergeChapterFilterFlags(
                        existingFlags = mergedWithAccessible.chapter_flags,
                        readFilter = Manga.SHOW_ALL,
                        downloadedFilter = Manga.SHOW_ALL,
                        bookmarkedFilter = Manga.SHOW_ALL,
                        hideTitles = false,
                    )
            }
        assertEquals(Manga.SHOW_ALL, mergedDefaultClearsAccess.accessFilter)
    }

    @Test
    fun `chapter access filter and reader filter gate restricted chapters accurately`() {
        val manga =
            MangaImpl().apply {
                url = "/manga/1"
                title = "Test"
            }
        val open = chapter(1L, "open", SChapter.ContentAccess.Open)
        val unlocked = chapter(2L, "unlocked", SChapter.ContentAccess.Unlocked)
        val locked = chapter(3L, "locked", SChapter.ContentAccess.Locked)
        val future = chapter(4L, "future", SChapter.ContentAccess.Scheduled(fixedNow + 2.hours))
        val expired = chapter(5L, "expired", SChapter.ContentAccess.Scheduled(fixedNow - 1.minutes))
        val all = listOf(open, unlocked, locked, future, expired)

        assertEquals(
            listOf("open", "unlocked", "locked", "future", "expired"),
            filterChaptersByFlags(all, manga, accessFilter = Manga.SHOW_ALL, now = fixedNow).map { it.url },
        )
        assertEquals(
            listOf("locked", "future"),
            filterChaptersByFlags(all, manga, accessFilter = Manga.CHAPTER_SHOW_LOCKED, now = fixedNow).map { it.url },
        )
        assertEquals(
            listOf("open", "unlocked", "expired"),
            filterChaptersByFlags(all, manga, accessFilter = Manga.CHAPTER_SHOW_ACCESSIBLE, now = fixedNow).map { it.url },
        )

        assertEquals(
            listOf("open", "unlocked", "expired"),
            filterChaptersForReaderInternal(all, manga, now = fixedNow).map { it.url },
        )
        assertEquals(
            listOf("open", "unlocked", "expired", "locked"),
            filterChaptersForReaderInternal(all, manga, selectedChapter = locked, now = fixedNow).map { it.url },
        )
    }

    @Test
    fun `resolveScheduledUnlockWindow formats sub-minute, minutes, hours, days, and short dates`() {
        val utc = ZoneOffset.UTC
        val us = Locale.US

        assertEquals(
            ScheduledUnlockWindow.Unlocked,
            resolveScheduledUnlockWindow(fixedNow, fixedNow, utc, us),
        )
        assertEquals(
            ScheduledUnlockWindow.Unlocked,
            resolveScheduledUnlockWindow(fixedNow - 5.minutes, fixedNow, utc, us),
        )
        assertEquals(
            ScheduledUnlockWindow.Minutes(1L),
            resolveScheduledUnlockWindow(fixedNow + 25.seconds, fixedNow, utc, us),
        )
        assertEquals(
            ScheduledUnlockWindow.Minutes(45L),
            resolveScheduledUnlockWindow(fixedNow + 45.minutes, fixedNow, utc, us),
        )
        assertEquals(
            ScheduledUnlockWindow.Minutes(59L),
            resolveScheduledUnlockWindow(fixedNow + 59.minutes + 59.seconds, fixedNow, utc, us),
        )
        assertEquals(
            ScheduledUnlockWindow.Hours(1L),
            resolveScheduledUnlockWindow(fixedNow + 1.hours, fixedNow, utc, us),
        )
        assertEquals(
            ScheduledUnlockWindow.Hours(3L),
            resolveScheduledUnlockWindow(fixedNow + 3.hours + 30.minutes, fixedNow, utc, us),
        )
        assertEquals(
            ScheduledUnlockWindow.Hours(23L),
            resolveScheduledUnlockWindow(fixedNow + 23.hours + 59.minutes, fixedNow, utc, us),
        )
        assertEquals(
            ScheduledUnlockWindow.Days(1L),
            resolveScheduledUnlockWindow(fixedNow + 1.days, fixedNow, utc, us),
        )
        assertEquals(
            ScheduledUnlockWindow.Days(14L),
            resolveScheduledUnlockWindow(fixedNow + 14.days, fixedNow, utc, us),
        )

        val beyondTwoWeeks =
            resolveScheduledUnlockWindow(
                unlockAt = fixedNow + 14.days + 1.seconds,
                now = fixedNow,
                zone = utc,
                locale = us,
            )
        assertEquals(ScheduledUnlockWindow.ShortDate("Jun 29, 2025"), beyondTwoWeeks)
    }
}
