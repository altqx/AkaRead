package eu.kanade.tachiyomi.ui.more

import android.app.Dialog
import android.content.DialogInterface
import android.view.View
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.databinding.TachiOverflowLayoutBinding
import eu.kanade.tachiyomi.ui.main.MainActivity
import eu.kanade.tachiyomi.ui.more.compose.OverflowDialogContent
import eu.kanade.tachiyomi.util.system.openInBrowser
import eu.kanade.tachiyomi.widget.ComposeAnchoredDialog
import uy.kohesive.injekt.injectLazy

class OverflowDialog(
    private val activity: MainActivity,
) : Dialog(activity, R.style.OverflowDialogTheme) {
    val preferences: PreferencesHelper by injectLazy()

    // MainActivity still updates binding.overflowCardView margins on insets changes; the anchored dialog positions itself.
    val binding = TachiOverflowLayoutBinding.inflate(activity.layoutInflater, null, false)

    private val anchorView: View =
        activity.currentToolbar
            ?: if (activity.isBindingInitialized) {
                activity.binding.toolbar
            } else {
                View(activity)
            }

    private val anchoredDialog = ComposeAnchoredDialog(activity, anchorView)

    init {
        anchoredDialog.setContent {
            OverflowDialogContent(
                preferences = preferences,
                onSettingsClick = {
                    activity.showSettings()
                    dismiss()
                },
                onStatsClick = {
                    activity.showStats()
                    dismiss()
                },
                onAboutClick = {
                    activity.showAbout()
                    dismiss()
                },
                onHelpClick = {
                    activity.openInBrowser(URL_HELP)
                    dismiss()
                },
            )
        }
    }

    override fun show() {
        anchoredDialog.show()
    }

    override fun dismiss() {
        anchoredDialog.dismiss()
    }

    override fun cancel() {
        anchoredDialog.cancel()
    }

    override fun isShowing(): Boolean = anchoredDialog.isShowing

    override fun setOnShowListener(listener: DialogInterface.OnShowListener?) {
        anchoredDialog.setOnShowListener(listener)
    }

    override fun setOnDismissListener(listener: DialogInterface.OnDismissListener?) {
        anchoredDialog.setOnDismissListener(listener)
    }

    override fun setOnCancelListener(listener: DialogInterface.OnCancelListener?) {
        anchoredDialog.setOnCancelListener(listener)
    }

    private companion object {
        private const val URL_HELP = "https://mihon.app/docs/guides/troubleshooting/"
    }
}
