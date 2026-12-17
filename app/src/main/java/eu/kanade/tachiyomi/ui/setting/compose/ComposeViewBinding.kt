package eu.kanade.tachiyomi.ui.setting.compose

import androidx.compose.ui.platform.ComposeView
import androidx.viewbinding.ViewBinding

class ComposeViewBinding(
    val composeView: ComposeView,
) : ViewBinding {
    override fun getRoot(): android.view.View = composeView
}
