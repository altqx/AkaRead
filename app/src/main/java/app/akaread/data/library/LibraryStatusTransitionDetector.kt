package app.akaread.data.library

import eu.kanade.tachiyomi.source.model.SManga
import java.util.concurrent.TimeUnit

sealed interface LibraryStatusAlert {
    data class HiatusReturn(
        val newChaptersCount: Int,
        val dormantDays: Long?,
        val wasOnHiatus: Boolean,
    ) : LibraryStatusAlert

    data class SeriesCompleted(
        val previousStatus: Int,
    ) : LibraryStatusAlert

    data class SeriesCancelled(
        val previousStatus: Int,
    ) : LibraryStatusAlert
}

object LibraryStatusTransitionDetector {
    const val DEFAULT_DORMANCY_THRESHOLD_DAYS: Long = 60L

    private val NON_COMPLETED_STATUSES =
        setOf(
            SManga.UNKNOWN,
            SManga.ONGOING,
            SManga.LICENSED,
            SManga.PUBLISHING_FINISHED,
            SManga.ON_HIATUS,
            SManga.UPCOMING,
        )

    private val DORMANCY_ELIGIBLE_STATUSES =
        setOf(
            SManga.UNKNOWN,
            SManga.ONGOING,
            SManga.LICENSED,
            SManga.PUBLISHING_FINISHED,
            SManga.ON_HIATUS,
            SManga.UPCOMING,
        )

    fun detect(
        previousStatus: Int,
        newStatus: Int,
        newChaptersCount: Int,
        previousLatestUploadMs: Long?,
        nowMs: Long,
        dormancyThresholdDays: Long = DEFAULT_DORMANCY_THRESHOLD_DAYS,
    ): List<LibraryStatusAlert> {
        val alerts = mutableListOf<LibraryStatusAlert>()
        val elapsedMs =
            if (previousLatestUploadMs != null && previousLatestUploadMs > 0L && nowMs > previousLatestUploadMs) {
                nowMs - previousLatestUploadMs
            } else {
                null
            }
        val dormantDays = elapsedMs?.let(TimeUnit.MILLISECONDS::toDays)
        val thresholdMs = TimeUnit.DAYS.toMillis(dormancyThresholdDays.coerceAtLeast(1L))
        val wasOnHiatus = previousStatus == SManga.ON_HIATUS
        val wasDormant =
            previousStatus in DORMANCY_ELIGIBLE_STATUSES &&
                elapsedMs != null &&
                elapsedMs > thresholdMs

        if (newChaptersCount > 0 && (wasOnHiatus || wasDormant)) {
            alerts +=
                LibraryStatusAlert.HiatusReturn(
                    newChaptersCount = newChaptersCount,
                    dormantDays = dormantDays,
                    wasOnHiatus = wasOnHiatus,
                )
        }

        if (newStatus == SManga.COMPLETED && previousStatus in NON_COMPLETED_STATUSES) {
            alerts += LibraryStatusAlert.SeriesCompleted(previousStatus = previousStatus)
        } else if (newStatus == SManga.CANCELLED && previousStatus != SManga.CANCELLED) {
            alerts += LibraryStatusAlert.SeriesCancelled(previousStatus = previousStatus)
        }

        return alerts
    }
}
