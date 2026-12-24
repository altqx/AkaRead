package app.akaread.util.manga

import app.akaread.data.database.models.Chapter
import app.akaread.data.database.models.Manga
import app.akaread.data.preference.MANGA_OUTSIDE_RELEASE_PERIOD
import app.akaread.util.chapter.ChapterFilter.Companion.filterChaptersByScanlators
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.UpdateStrategy
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class FetchIntervalResult(
    val fetchInterval: Int,
    val nextUpdate: Long,
    val pattern: ReleasePattern? = null,
    val isOnBreak: Boolean = false,
)

object FetchInterval {
    const val MAX_INTERVAL = 28
    const val DEFAULT_INTERVAL = ReleaseSchedule.DEFAULT_INTERVAL
    private const val GRACE_PERIOD_DAYS = 1L
    private const val MAX_LATE_GRACE_DAYS = 3

    val NON_SCHEDULED_STATUSES =
        setOf(
            SManga.COMPLETED,
            SManga.CANCELLED,
            SManga.PUBLISHING_FINISHED,
            SManga.DROPPED,
        )

    fun computeLateGraceDays(intervalDays: Int): Long =
        (intervalDays / 2).coerceIn(1, MAX_LATE_GRACE_DAYS).toLong()

    fun shouldReconcileSchedule(manga: Manga): Boolean =
        shouldReconcileSchedule(
            id = manga.id,
            favorite = manga.favorite,
            status = manga.status,
            updateStrategy = manga.update_strategy,
            nextUpdate = manga.next_update,
            lastUpdate = manga.last_update,
        )

    fun shouldReconcileSchedule(
        id: Long?,
        favorite: Boolean,
        status: Int,
        updateStrategy: UpdateStrategy,
        nextUpdate: Long,
        lastUpdate: Long,
    ): Boolean {
        if (id == null || !favorite) return false
        if (updateStrategy != UpdateStrategy.ALWAYS_UPDATE) return false
        if (status in NON_SCHEDULED_STATUSES) return false
        if (nextUpdate <= 0L) return true
        return lastUpdate > 0L && lastUpdate >= nextUpdate
    }

    fun calculate(
        manga: Manga,
        chapters: List<Chapter>,
        today: LocalDate = LocalDate.now(),
        zone: ZoneId = ZoneId.systemDefault(),
        window: LongRange? = null,
        foundRelease: Boolean = false,
    ): FetchIntervalResult {
        val filtered = chapters.filterChaptersByScanlators(manga)
        return calculateForDates(
            currentFetchInterval = manga.fetch_interval,
            currentNextUpdate = manga.next_update,
            lastUpdate = manga.last_update,
            chapters = filtered.map { ChapterReleaseDate(it.date_upload, it.date_fetch) },
            today = today,
            zone = zone,
            window = window,
            foundRelease = foundRelease,
        )
    }

    fun calculateForDates(
        currentFetchInterval: Int,
        currentNextUpdate: Long,
        lastUpdate: Long,
        chapters: List<ChapterReleaseDate>,
        today: LocalDate = LocalDate.now(),
        zone: ZoneId = ZoneId.systemDefault(),
        window: LongRange? = null,
        foundRelease: Boolean = false,
    ): FetchIntervalResult {
        val currentWindow = window ?: getWindow(today, zone)
        val schedule =
            if (currentFetchInterval < 0) {
                val anchorDate =
                    if (foundRelease || lastUpdate <= 0L) {
                        today
                    } else {
                        Instant.ofEpochMilli(lastUpdate).atZone(zone).toLocalDate()
                    }
                ReleaseSchedule.fixed(-currentFetchInterval, anchorDate)
            } else {
                ReleaseSchedule.estimate(chapters, zone, today)
            }

        val expected = currentNextUpdate.takeIf { it > 0L }
        val expectedDay = expected?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
        val lateGraceStart =
            today
                .minusDays(computeLateGraceDays(schedule.interval))
                .atStartOfDay(zone)
                .toInstant()
                .toEpochMilli()
        val awaitingLowerBound = minOf(currentWindow.first, lateGraceStart)
        val isAwaitingRelease =
            expected != null &&
                expectedDay != null &&
                expected in awaitingLowerBound..currentWindow.last + 1L &&
                (schedule.lastRelease == null || schedule.lastRelease < expectedDay)

        val nextUpdate =
            when {
                foundRelease ->
                    schedule
                        .nextCheckAfterRelease(today)
                        .atStartOfDay(zone)
                        .toInstant()
                        .toEpochMilli()
                isAwaitingRelease -> expected
                else ->
                    schedule
                        .nextCheck(today)
                        .atStartOfDay(zone)
                        .toInstant()
                        .toEpochMilli()
            }

        return FetchIntervalResult(
            fetchInterval = if (currentFetchInterval < 0) currentFetchInterval else schedule.interval,
            nextUpdate = nextUpdate,
            pattern = schedule.pattern,
            isOnBreak = schedule.isOnBreak(today),
        )
    }

    fun calculateWithManualInterval(
        manga: Manga,
        chapters: List<Chapter>,
        intervalDays: Int,
        today: LocalDate = LocalDate.now(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): FetchIntervalResult {
        val filtered = chapters.filterChaptersByScanlators(manga)
        val normalizedInterval = if (intervalDays <= 0) 0 else -intervalDays.coerceAtMost(MAX_INTERVAL)
        return calculateForDates(
            currentFetchInterval = normalizedInterval,
            currentNextUpdate = 0L,
            lastUpdate = manga.last_update,
            chapters = filtered.map { ChapterReleaseDate(it.date_upload, it.date_fetch) },
            today = today,
            zone = zone,
            window = getWindow(today, zone),
            foundRelease = false,
        )
    }

    fun estimateSchedule(
        manga: Manga,
        chapters: List<Chapter>,
        today: LocalDate = LocalDate.now(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): ReleaseSchedule {
        if (manga.fetch_interval < 0) {
            val anchorDate =
                if (manga.last_update <= 0L) {
                    today
                } else {
                    Instant.ofEpochMilli(manga.last_update).atZone(zone).toLocalDate()
                }
            return ReleaseSchedule.fixed(-manga.fetch_interval, anchorDate)
        }
        return ReleaseSchedule.estimateFromChapters(chapters.filterChaptersByScanlators(manga), zone, today)
    }

    fun getWindow(
        today: LocalDate = LocalDate.now(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): LongRange {
        val start =
            today
                .minusDays(GRACE_PERIOD_DAYS)
                .atStartOfDay(zone)
                .toInstant()
                .toEpochMilli()
        val end =
            today
                .plusDays(GRACE_PERIOD_DAYS)
                .atStartOfDay(zone)
                .toInstant()
                .toEpochMilli()
        return start..end
    }

    fun isOutsideReleasePeriod(
        nextUpdate: Long,
        fetchWindowUpperBound: Long,
    ): Boolean = nextUpdate > 0L && nextUpdate > fetchWindowUpperBound

    fun isDueOrOverdue(
        nextUpdate: Long,
        fetchWindowUpperBound: Long,
    ): Boolean = nextUpdate in 1L..fetchWindowUpperBound

    fun shouldSkipForReleasePeriod(
        restrictions: Set<String>,
        nextUpdate: Long,
        fetchWindowUpperBound: Long,
    ): Boolean = MANGA_OUTSIDE_RELEASE_PERIOD in restrictions && isOutsideReleasePeriod(nextUpdate, fetchWindowUpperBound)
}
