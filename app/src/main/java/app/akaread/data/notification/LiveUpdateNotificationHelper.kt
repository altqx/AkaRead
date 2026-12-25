package app.akaread.data.notification

import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

data class LiveUpdateProgressSpec(
    val current: Int,
    val total: Int,
    val indeterminate: Boolean,
    val shortCriticalText: String?,
    val segmentLength: Int,
)

object LiveUpdateNotificationHelper {
    const val MAX_SHORT_CRITICAL_TEXT_LENGTH = 7

    fun formatShortCriticalText(
        current: Int,
        total: Int,
        indeterminate: Boolean,
    ): String? {
        if (indeterminate || total <= 0) return null
        val clamped = current.coerceIn(0, total)
        val fractionText = "$clamped/$total"
        if (fractionText.length <= MAX_SHORT_CRITICAL_TEXT_LENGTH) {
            return fractionText
        }
        val percent = ((clamped.toLong() * 100L) / total.toLong()).toInt().coerceIn(0, 100)
        return "$percent%"
    }

    fun buildProgressSpec(
        current: Int,
        total: Int,
        indeterminate: Boolean,
    ): LiveUpdateProgressSpec {
        val safeTotal = total.coerceAtLeast(0)
        val safeCurrent = if (safeTotal > 0) current.coerceIn(0, safeTotal) else 0
        val effectiveIndeterminate = indeterminate || safeTotal <= 0
        return LiveUpdateProgressSpec(
            current = safeCurrent,
            total = safeTotal,
            indeterminate = effectiveIndeterminate,
            shortCriticalText = formatShortCriticalText(safeCurrent, safeTotal, effectiveIndeterminate),
            segmentLength = safeTotal.coerceAtLeast(1),
        )
    }

    fun supportsLiveUpdates(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA

    fun canPostLiveUpdates(context: Context): Boolean =
        if (supportsLiveUpdates()) {
            NotificationManagerCompat.from(context).canPostPromotedNotifications()
        } else {
            false
        }

    fun buildPromotionSettingsIntent(context: Context): Intent {
        val action =
            if (supportsLiveUpdates()) {
                Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS
            } else {
                Settings.ACTION_APP_NOTIFICATION_SETTINGS
            }
        return Intent(action).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        }
    }

    fun applyLiveUpdateProgress(
        builder: NotificationCompat.Builder,
        enabled: Boolean,
        current: Int,
        total: Int,
        indeterminate: Boolean,
        accentColor: Int,
        displayCount: Int = current,
    ): NotificationCompat.Builder {
        val spec = buildProgressSpec(current = current, total = total, indeterminate = indeterminate)
        if (!enabled || !supportsLiveUpdates()) {
            builder.setRequestPromotedOngoing(false)
            builder.setShortCriticalText(null)
            builder.setStyle(null)
            builder.setProgress(spec.total, spec.current, spec.indeterminate)
            return builder
        }

        val chipText =
            formatShortCriticalText(
                current = displayCount,
                total = spec.total,
                indeterminate = spec.indeterminate,
            )
        // Android 16 disqualifies colorized notifications from Live Update promotion.
        builder.setOngoing(true)
        builder.setColorized(false)
        builder.setRequestPromotedOngoing(true)
        builder.setShortCriticalText(chipText)

        val progressStyle = NotificationCompat.ProgressStyle()
        if (spec.indeterminate) {
            progressStyle.setProgressIndeterminate(true)
        } else {
            progressStyle.setProgressIndeterminate(false)
            progressStyle.setStyledByProgress(true)
            progressStyle.addProgressSegment(
                NotificationCompat.ProgressStyle.Segment(spec.segmentLength).setColor(accentColor),
            )
            progressStyle.setProgress(spec.current)
        }
        builder.setStyle(progressStyle)
        return builder
    }
}
