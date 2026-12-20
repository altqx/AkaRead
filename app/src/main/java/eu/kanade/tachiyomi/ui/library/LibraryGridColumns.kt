package eu.kanade.tachiyomi.ui.library

object LibraryGridColumns {
    const val AUTO = 0
    const val MIN_COLUMNS = 1
    const val MAX_COLUMNS = 10
    const val LOCAL_BADGE_SENTINEL = -2

    fun resolve(
        isLandscape: Boolean,
        portraitColumns: Int,
        landscapeColumns: Int,
        autoColumns: Int,
    ): Int {
        val override = if (isLandscape) landscapeColumns else portraitColumns
        return if (override > AUTO) {
            override.coerceIn(MIN_COLUMNS, MAX_COLUMNS)
        } else {
            autoColumns.coerceAtLeast(MIN_COLUMNS)
        }
    }

    fun resolveDownloadBadgeCount(
        isLocal: Boolean,
        downloadCount: Int,
        showDownloadBadge: Boolean,
        showLocalBadge: Boolean,
    ): Int? =
        when {
            isLocal -> if (showLocalBadge) LOCAL_BADGE_SENTINEL else null
            !showDownloadBadge -> null
            downloadCount >= 0 -> downloadCount
            else -> null
        }

    fun shouldShowLocalBadge(
        downloadCount: Int?,
        showLocalBadge: Boolean,
    ): Boolean = showLocalBadge && downloadCount == LOCAL_BADGE_SENTINEL
}
