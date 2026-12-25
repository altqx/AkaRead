package app.akaread.ui.reader.settings

import androidx.annotation.StringRes
import app.akaread.R

enum class AutoWebtoonMode(
    val prefValue: Int,
    @StringRes val stringRes: Int,
) {
    OFF(0, R.string.posture_auto_webtoon_off),
    CHAPTER_ONLY(1, R.string.posture_auto_webtoon_chapter_only),
    PERSIST_SERIES(2, R.string.posture_auto_webtoon_persist_series),
    ;

    companion object {
        fun fromPreference(value: Int): AutoWebtoonMode = entries.firstOrNull { it.prefValue == value } ?: OFF
    }
}

object ViewerFlagsExt {
    const val AUTO_WEBTOON_DECLINED_MASK = 1 shl 16

    fun isAutoWebtoonDeclined(viewerFlags: Int): Boolean =
        viewerFlags != -1 && (viewerFlags and AUTO_WEBTOON_DECLINED_MASK) != 0

    fun withAutoWebtoonDeclined(
        viewerFlags: Int,
        declined: Boolean,
    ): Int {
        val base = if (viewerFlags == -1) 0 else viewerFlags
        return if (declined) {
            base or AUTO_WEBTOON_DECLINED_MASK
        } else {
            base and AUTO_WEBTOON_DECLINED_MASK.inv()
        }
    }
}

data class PageDimensions(
    val pageIndex: Int,
    val width: Int,
    val height: Int,
) {
    val aspectRatio: Float
        get() = if (width > 0 && height > 0) height.toFloat() / width.toFloat() else 0f
}

sealed interface WebtoonDetectionResult {
    data object Undecided : WebtoonDetectionResult

    data class WebtoonDetected(
        val medianAspectRatio: Float,
        val sampledCount: Int,
    ) : WebtoonDetectionResult

    data class StandardPaged(
        val medianAspectRatio: Float,
        val sampledCount: Int,
    ) : WebtoonDetectionResult
}

object WebtoonAspectDetector {
    const val DEFAULT_THRESHOLD = 2.0f
    const val MIN_THRESHOLD = 1.8f
    const val MAX_THRESHOLD = 3.0f
    const val MIN_VALID_WIDTH_PX = 200
    const val MAX_SAMPLE_PAGES = 5
    private const val EXTREME_MULTIPLIER = 1.5f

    fun clampThreshold(value: Float): Float =
        if (value.isFinite()) value.coerceIn(MIN_THRESHOLD, MAX_THRESHOLD) else DEFAULT_THRESHOLD

    fun shouldAttemptDetection(
        mode: AutoWebtoonMode,
        effectiveReadingModeFlag: Int,
        explicitSeriesReadingModeFlag: Int,
        sourceReadingModePresent: Boolean,
        overrideSourceHint: Boolean,
        seriesDeclined: Boolean,
    ): Boolean {
        if (mode == AutoWebtoonMode.OFF) return false
        if (ReadingModeType.isWebtoonType(effectiveReadingModeFlag)) return false
        if (explicitSeriesReadingModeFlag != 0) return false
        if (seriesDeclined) return false
        if (sourceReadingModePresent && !overrideSourceHint) return false
        return true
    }

    fun evaluate(
        samples: List<PageDimensions>,
        totalChapterPages: Int,
        threshold: Float = DEFAULT_THRESHOLD,
    ): WebtoonDetectionResult {
        val effectiveThreshold = clampThreshold(threshold)
        val valid =
            samples
                .filter { it.width >= MIN_VALID_WIDTH_PX && it.height > 0 }
                .distinctBy { it.pageIndex }
                .sortedBy { it.pageIndex }
                .take(MAX_SAMPLE_PAGES)

        if (valid.isEmpty()) {
            return WebtoonDetectionResult.Undecided
        }

        val extremeThreshold = effectiveThreshold * EXTREME_MULTIPLIER
        val extremeSample = valid.firstOrNull { it.aspectRatio >= extremeThreshold }
        if (extremeSample != null) {
            return WebtoonDetectionResult.WebtoonDetected(
                medianAspectRatio = medianAspectRatio(valid),
                sampledCount = valid.size,
            )
        }

        val effectiveSamples =
            if (valid.size >= 3 &&
                valid.first().pageIndex == 0 &&
                valid.first().aspectRatio < effectiveThreshold &&
                valid.drop(1).all { it.aspectRatio >= effectiveThreshold }
            ) {
                valid.drop(1)
            } else {
                valid
            }

        val tallCount = effectiveSamples.count { it.aspectRatio >= effectiveThreshold }
        val nonTallCount = effectiveSamples.size - tallCount
        val targetSampleCount = minOf(MAX_SAMPLE_PAGES, totalChapterPages.coerceAtLeast(1))

        if (totalChapterPages <= 1 && effectiveSamples.size == 1) {
            val median = medianAspectRatio(effectiveSamples)
            return if (tallCount == 1) {
                WebtoonDetectionResult.WebtoonDetected(median, 1)
            } else {
                WebtoonDetectionResult.StandardPaged(median, 1)
            }
        }

        if (tallCount >= 2 && tallCount * 2 >= effectiveSamples.size) {
            return WebtoonDetectionResult.WebtoonDetected(
                medianAspectRatio = medianAspectRatio(effectiveSamples),
                sampledCount = effectiveSamples.size,
            )
        }

        if (nonTallCount >= 3 || valid.size >= targetSampleCount) {
            return WebtoonDetectionResult.StandardPaged(
                medianAspectRatio = medianAspectRatio(effectiveSamples),
                sampledCount = effectiveSamples.size,
            )
        }

        return WebtoonDetectionResult.Undecided
    }

    private fun medianAspectRatio(samples: List<PageDimensions>): Float {
        val sorted = samples.map { it.aspectRatio }.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) {
            sorted[mid]
        } else {
            (sorted[mid - 1] + sorted[mid]) / 2f
        }
    }
}
