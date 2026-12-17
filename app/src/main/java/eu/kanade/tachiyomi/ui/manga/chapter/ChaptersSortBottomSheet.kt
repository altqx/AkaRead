package eu.kanade.tachiyomi.ui.manga.chapter

import android.view.View
import androidx.activity.ComponentActivity
import androidx.appcompat.app.AlertDialog
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.google.android.material.bottomsheet.BottomSheetBehavior
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.main.MainActivity
import eu.kanade.tachiyomi.ui.manga.MangaDetailsController
import eu.kanade.tachiyomi.ui.manga.chapter.compose.ChaptersSortSheetContent
import eu.kanade.tachiyomi.util.chapter.ChapterUtil
import eu.kanade.tachiyomi.util.system.dpToPx
import eu.kanade.tachiyomi.util.system.materialAlertDialog
import eu.kanade.tachiyomi.util.system.setNegativeStateItems
import eu.kanade.tachiyomi.widget.ComposeBottomSheetDialog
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
            Box(modifier = Modifier.clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))) {
                ChaptersSortSheetContent(
                    presenter = presenter,
                    pillAlpha = pillAlpha,
                    onFilterGroupsClick = ::showFilterGroupsDialog,
                )
            }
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

    private fun showFilterGroupsDialog() {
        val scanlators = presenter.allChapterScanlators.toList()
        val filteredScanlators =
            (
                presenter.manga.filtered_scanlators
                    ?.let { ChapterUtil.getScanlators(it) }
                    ?.filter { it in scanlators }
                    ?.toMutableSet()
                    ?: mutableSetOf()
            )
        val preselected = scanlators.map { it in filteredScanlators }.toBooleanArray()
        var alertDialog: AlertDialog? = null
        activity
            .materialAlertDialog()
            .setTitle(R.string.filter_groups)
            .setNegativeStateItems(scanlators, preselected) { _, pos, checked ->
                if (checked) {
                    filteredScanlators.add(scanlators[pos])
                } else {
                    filteredScanlators.remove(scanlators[pos])
                }
                alertDialog?.getButton(BUTTON_POSITIVE)?.isEnabled =
                    scanlators.size != filteredScanlators.size
            }.setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.filter) { _, _ ->
                presenter.setScanlatorFilter(filteredScanlators)
            }.setNeutralButton(R.string.reset) { _, _ ->
                presenter.setScanlatorFilter(emptySet())
            }.show()
            .apply {
                alertDialog = this
                getButton(BUTTON_POSITIVE)?.isEnabled = scanlators.size != filteredScanlators.size
                setOnCancelListener { alertDialog = null }
                setOnDismissListener { alertDialog = null }
            }
    }

    private fun sheetBehavior(): BottomSheetBehavior<View>? {
        val sheet = findViewById<View>(com.google.android.material.R.id.design_bottom_sheet) ?: return null
        return BottomSheetBehavior.from(sheet)
    }
}
