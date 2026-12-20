package eu.kanade.tachiyomi.ui.reader.viewer

internal fun shouldRotateWidePage(
    width: Int,
    height: Int,
    isAnimated: Boolean,
    rotateToFit: Boolean,
): Boolean = rotateToFit && !isAnimated && width > 0 && height > 0 && width > height

internal fun widePageRotationDegrees(
    width: Int,
    height: Int,
    isAnimated: Boolean,
    rotateToFit: Boolean,
    invert: Boolean,
): Float =
    if (shouldRotateWidePage(width, height, isAnimated, rotateToFit)) {
        if (invert) -90f else 90f
    } else {
        0f
    }
