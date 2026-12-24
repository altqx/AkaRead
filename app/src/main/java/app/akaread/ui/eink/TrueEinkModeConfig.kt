package app.akaread.ui.eink

data class TrueEinkUiPolicy(
    val enabled: Boolean = false,
    val blurEnabled: Boolean = !enabled,
    val tonalElevationDp: Float = if (enabled) 0f else 3f,
    val ripplesEnabled: Boolean = !enabled,
    val animationsEnabled: Boolean = !enabled,
    val windowTransitionsEnabled: Boolean = !enabled,
    val dialogDimAmount: Float = if (enabled) 0f else 0.32f,
    val backgroundArgb: Long = if (enabled) PURE_WHITE_ARGB else 0L,
    val inkArgb: Long = if (enabled) PURE_BLACK_ARGB else 0L,
    val borderWidthDp: Float = if (enabled) DEFAULT_BORDER_DP else 0f,
    val minFontSizeSp: Float = if (enabled) MIN_TYPOGRAPHY_SP else 0f,
    val boldTypography: Boolean = false,
) {
    fun resolveFontSizeSp(requestedSp: Float): Float =
        if (enabled && requestedSp < minFontSizeSp) {
            minFontSizeSp
        } else {
            requestedSp
        }

    companion object {
        const val PURE_WHITE_ARGB: Long = 0xFFFFFFFFL
        const val PURE_BLACK_ARGB: Long = 0xFF000000L
        const val DEFAULT_BORDER_DP: Float = 1.5f
        const val MIN_TYPOGRAPHY_SP: Float = 14f

        val DISABLED = TrueEinkUiPolicy(enabled = false)

        fun create(
            enabled: Boolean,
            boldTypography: Boolean = false,
        ): TrueEinkUiPolicy =
            if (!enabled) {
                DISABLED
            } else {
                TrueEinkUiPolicy(
                    enabled = true,
                    blurEnabled = false,
                    tonalElevationDp = 0f,
                    ripplesEnabled = false,
                    animationsEnabled = false,
                    windowTransitionsEnabled = false,
                    dialogDimAmount = 0f,
                    backgroundArgb = PURE_WHITE_ARGB,
                    inkArgb = PURE_BLACK_ARGB,
                    borderWidthDp = DEFAULT_BORDER_DP,
                    minFontSizeSp = MIN_TYPOGRAPHY_SP,
                    boldTypography = boldTypography,
                )
            }
    }
}
