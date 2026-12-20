package app.akaread.ui.manga.chapter

import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import com.google.android.material.bottomsheet.BottomSheetBehavior
import app.akaread.ui.main.MainActivity
import app.akaread.ui.manga.MangaDetailsController
import app.akaread.ui.manga.chapter.compose.ChaptersSortSheetContent
import app.akaread.util.system.dpToPx
import app.akaread.widget.ComposeBottomSheetDialog
import kotlin.math.max

class ChaptersSortBottomSheet(
    controller: MangaDetailsController,
) : ComposeBottomSheetDialog(controller.activity!! as ComponentActivity) {
    val activity = controller.activity!!

    private val presenter = controller.presenter
    private var pillAlpha by mutableFloatStateOf(0.25f)
    private var callbackRegistered = false

    init {
        setContent {
            ChaptersSortSheetContent(
                presenter = presenter,
                pillAlpha = pillAlpha,
            )
        }
    }

    override fun onStart() {
        super.onStart()
        val behavior = sheetBehavior() ?: return
        val height = (activity as? MainActivity)?.cachedSystemInsets?.bottom ?: 0
        behavior.peekHeight = 470.dpToPx + height
        behavior.skipCollapsed = true
        if (!callbackRegistered) {
            callbackRegistered = true
            behavior.addBottomSheetCallback(
                object : BottomSheetBehavior.BottomSheetCallback() {
                    override fun onSlide(
                        bottomSheet: View,
                        progress: Float,
                    ) {
                        pillAlpha =
                            if (progress.isNaN()) {
                                0f
                            } else {
                                (1 - max(0f, progress)) * 0.25f
                            }
                    }

                    override fun onStateChanged(
                        p0: View,
                        state: Int,
                    ) {
                        if (state == BottomSheetBehavior.STATE_EXPANDED) {
                            behavior.skipCollapsed = true
                        }
                    }
                },
            )
        }
    }

    private fun sheetBehavior(): BottomSheetBehavior<View>? {
        val sheet = findViewById<View>(com.google.android.material.R.id.design_bottom_sheet) ?: return null
        return BottomSheetBehavior.from(sheet)
    }
}
