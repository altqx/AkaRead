package app.akaread.util.system

import androidx.annotation.StringRes
import app.akaread.R

enum class SideNavMode(
    val prefValue: Int,
    @StringRes val stringRes: Int,
) {
    DEFAULT(0, R.string.default_behavior),
    NEVER(1, R.string.never),
    ALWAYS(2, R.string.always),
}
