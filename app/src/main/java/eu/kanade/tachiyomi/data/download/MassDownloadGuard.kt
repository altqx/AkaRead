package eu.kanade.tachiyomi.data.download

object MassDownloadGuard {
    const val DEFAULT_THRESHOLD = 25

    fun shouldWarn(
        chapterCount: Int,
        threshold: Int = DEFAULT_THRESHOLD,
        confirmEnabled: Boolean = true,
    ): Boolean = confirmEnabled && threshold > 0 && chapterCount >= threshold
}
