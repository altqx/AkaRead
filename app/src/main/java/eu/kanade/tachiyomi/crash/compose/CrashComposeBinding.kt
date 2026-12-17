package eu.kanade.tachiyomi.crash.compose

import android.view.View
import androidx.compose.ui.platform.ComposeView
import androidx.viewbinding.ViewBinding

class CrashComposeBinding(
    val composeView: ComposeView,
) : ViewBinding {
    override fun getRoot(): View = composeView
}
