package eu.kanade.tachiyomi.ui.recents.options

import android.view.View
import androidx.activity.ComponentActivity
import androidx.annotation.IntRange
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.google.android.material.bottomsheet.BottomSheetBehavior
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.recents.RecentsController
import eu.kanade.tachiyomi.ui.recents.options.compose.RecentsOptionsSheetContent
import eu.kanade.tachiyomi.util.system.materialAlertDialog
import eu.kanade.tachiyomi.util.view.expand
import eu.kanade.tachiyomi.widget.ComposeBottomSheetDialog

class TabbedRecentsOptionsSheet(
    val controller: RecentsController,
    @IntRange(from = 0, to = 2) startingTab: Int,
) : ComposeBottomSheetDialog(controller.activity!! as ComponentActivity) {
    init {
        setContent {
            Box(modifier = Modifier.clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))) {
                RecentsOptionsSheetContent(
                    preferences = controller.presenter.preferences,
                    presenter = controller.presenter,
                    startingTabIndex = startingTab,
                    onClearHistoryClick = ::showClearHistoryDialog,
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        sheetBehavior()?.let { behavior ->
            behavior.skipCollapsed = true
            behavior.expand()
        }
    }

    override fun dismiss() {
        super.dismiss()
        controller.displaySheet = null
    }

    private fun showClearHistoryDialog() {
        context
            .materialAlertDialog()
            ?.setMessage(R.string.clear_history_confirmation)
            ?.setPositiveButton(R.string.clear) { _, _ ->
                controller.presenter.deleteAllHistory()
            }?.setNegativeButton(android.R.string.cancel, null)
            ?.show()
    }

    private fun sheetBehavior(): BottomSheetBehavior<View>? {
        val sheet = findViewById<View>(com.google.android.material.R.id.design_bottom_sheet) ?: return null
        return BottomSheetBehavior.from(sheet)
    }
}
