package app.akaread.ui.more

import android.app.Dialog
import android.content.DialogInterface
import android.view.View
import androidx.compose.ui.unit.dp
import app.akaread.R
import app.akaread.data.preference.PreferencesHelper
import app.akaread.databinding.TachiOverflowLayoutBinding
import app.akaread.di.fromAppGraph
import app.akaread.ui.main.MainActivity
import app.akaread.ui.more.compose.OverflowDialogContent
import app.akaread.util.system.openInBrowser
import app.akaread.widget.ComposeAnchoredDialog

class OverflowDialog(
    private val activity: MainActivity,
) : Dialog(activity, R.style.OverflowDialogTheme) {
    val preferences: PreferencesHelper by fromAppGraph { it.preferencesHelper }

    // MainActivity still updates binding.overflowCardView margins on insets changes; the anchored dialog positions itself.
    val binding = TachiOverflowLayoutBinding.inflate(activity.layoutInflater, null, false)

    private val anchorView: View =
        activity.currentToolbar
            ?: if (activity.isBindingInitialized) {
                activity.binding.toolbar
            } else {
                View(activity)
            }

    private val anchoredDialog =
        ComposeAnchoredDialog(
            activity = activity,
            anchor = anchorView,
            widthFraction = 0.66f,
            minWidth = 252.dp,
            maxWidth = 272.dp,
            cornerRadius = 16.dp,
        )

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
