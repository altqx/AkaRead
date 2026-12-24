package app.akaread.util.manga

import android.content.Context
import app.akaread.R
import app.akaread.data.database.models.Manga
import app.akaread.presentation.recents.UpcomingDateGroupUiState
import app.akaread.presentation.recents.UpcomingMangaUiState
import app.akaread.source.SourceManager
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.UpdateStrategy
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale

object ReleaseScheduleFormatter {
    private val headerDateFormatter = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault())
    private val shortDateFormatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)

    internal fun isUpcomingEligible(manga: Manga): Boolean =
        manga.id != null &&
            manga.favorite &&
            manga.next_update > 0L &&
            manga.update_strategy == UpdateStrategy.ALWAYS_UPDATE &&
            manga.status !in FetchInterval.NON_SCHEDULED_STATUSES

    fun selectDueSeriesIds(
        mangas: List<Manga>,
        today: LocalDate = LocalDate.now(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<Long> {
        val upperBound = FetchInterval.getWindow(today, zone).last
        return mangas
            .asSequence()
            .filter(::isUpcomingEligible)
            .filter { FetchInterval.isDueOrOverdue(it.next_update, upperBound) }
            .sortedBy { it.next_update }
            .mapNotNull { it.id }
            .toList()
    }

    fun formatNextUpdateBadge(
        context: Context,
        nextUpdate: Long,
        fetchInterval: Int,
        today: LocalDate = LocalDate.now(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): String? {
        if (nextUpdate <= 0L) {
            return if (fetchInterval < 0) {
                context.getString(R.string.release_schedule_manual_x_days, -fetchInterval)
            } else {
                null
            }
        }
        val expectedDay = Instant.ofEpochMilli(nextUpdate).atZone(zone).toLocalDate()
        val daysUntil = today.daysUntil(expectedDay)
        return when {
            daysUntil < 0 -> context.getString(R.string.release_schedule_overdue)
            daysUntil == 0 -> context.getString(R.string.release_schedule_expected_today)
            daysUntil == 1 -> context.getString(R.string.release_schedule_expected_tomorrow)
            else -> context.getString(R.string.release_schedule_expected_in_days, daysUntil)
        }
    }

    fun formatDateLabel(
        nextUpdate: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String? {
        if (nextUpdate <= 0L) return null
        return Instant
            .ofEpochMilli(nextUpdate)
            .atZone(zone)
            .toLocalDate()
            .format(shortDateFormatter)
    }

    fun formatPattern(
        context: Context,
        fetchInterval: Int,
        pattern: ReleasePattern?,
    ): String {
        if (fetchInterval < 0) {
            return context.getString(R.string.release_schedule_manual_x_days, -fetchInterval)
        }
        val locale = Locale.getDefault()
        return when (pattern) {
            is ReleasePattern.EveryDays ->
                when (pattern.days) {
                    1 -> context.getString(R.string.release_schedule_every_day)
                    else -> context.getString(R.string.release_schedule_every_x_days, pattern.days)
                }
            is ReleasePattern.Weekdays -> {
                val names =
                    pattern.days
                        .sortedBy { it.value }
                        .joinToString(", ") { it.getDisplayName(TextStyle.SHORT, locale) }
                names
            }
            is ReleasePattern.DaysOfMonth -> {
                val sorted = pattern.days.sorted()
                when (sorted.size) {
                    1 -> context.getString(R.string.release_schedule_monthly_day, sorted.first())
                    2 -> context.getString(R.string.release_schedule_twice_monthly, sorted[0], sorted[1])
                    else -> context.getString(R.string.release_schedule_every_x_days, fetchInterval.coerceAtLeast(1))
                }
            }
            is ReleasePattern.WeekdayOfMonth -> {
                val dayName = pattern.dayOfWeek.getDisplayName(TextStyle.FULL, locale)
                context.getString(R.string.release_schedule_weekday_of_month, dayName)
            }
            is ReleasePattern.Batches -> context.getString(R.string.release_schedule_batches, pattern.every)
            null ->
                if (fetchInterval > 0) {
                    if (fetchInterval == 1) {
                        context.getString(R.string.release_schedule_every_day)
                    } else {
                        context.getString(R.string.release_schedule_every_x_days, fetchInterval)
                    }
                } else {
                    context.getString(R.string.release_schedule_default)
                }
        }
    }

    fun buildUpcomingGroups(
        context: Context,
        mangas: List<Manga>,
        sourceManager: SourceManager,
        today: LocalDate = LocalDate.now(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<UpcomingDateGroupUiState> {
        val scheduled =
            mangas
                .asSequence()
                .filter(::isUpcomingEligible)
                .map { manga ->
                    val date = Instant.ofEpochMilli(manga.next_update).atZone(zone).toLocalDate()
                    manga to date
                }.sortedWith(compareBy({ it.second }, { it.first.title.lowercase(Locale.getDefault()) }))
                .toList()

        return scheduled
            .groupBy { (_, date) -> if (date < today) today.minusDays(1) else date }
            .entries
            .sortedBy { it.key }
            .map { (groupDate, entries) ->
                val isOverdueGroup = groupDate < today
                val daysUntil = today.daysUntil(groupDate)
                val headerText =
                    when {
                        isOverdueGroup -> context.getString(R.string.upcoming_overdue)
                        daysUntil == 0 -> context.getString(R.string.upcoming_today)
                        daysUntil == 1 -> context.getString(R.string.upcoming_tomorrow)
                        else -> groupDate.format(headerDateFormatter)
                    }
                val relativeText =
                    when {
                        isOverdueGroup -> null
                        daysUntil in 0..1 -> groupDate.format(headerDateFormatter)
                        else -> context.getString(R.string.release_schedule_expected_in_days, daysUntil)
                    }
                UpcomingDateGroupUiState(
                    dateKey = if (isOverdueGroup) "overdue" else groupDate.toString(),
                    headerText = headerText,
                    relativeText = relativeText,
                    items =
                        entries.map { (manga, date) ->
                            val sourceName = sourceManager.getOrStub(manga.source).name
                            val intervalText =
                                when {
                                    manga.fetch_interval < 0 ->
                                        context.getString(R.string.release_schedule_manual_x_days, -manga.fetch_interval)
                                    manga.fetch_interval == 1 ->
                                        context.getString(R.string.release_schedule_every_day)
                                    manga.fetch_interval > 1 ->
                                        context.getString(R.string.release_schedule_every_x_days, manga.fetch_interval)
                                    else ->
                                        context.getString(R.string.release_schedule_default)
                                }
                            UpcomingMangaUiState(
                                mangaId = manga.id!!,
                                title = manga.title,
                                coverModel = manga,
                                subtitleText = "$sourceName • $intervalText",
                                expectedDateText =
                                    if (date < today) {
                                        context.getString(R.string.upcoming_overdue)
                                    } else {
                                        date.format(headerDateFormatter)
                                    },
                                isOverdue = date < today,
                                expectedDate = date,
                            )
                        },
                )
            }
    }
}
