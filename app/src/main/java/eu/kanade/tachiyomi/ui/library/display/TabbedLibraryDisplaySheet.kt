package eu.kanade.tachiyomi.ui.library.display

import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.bluelinelabs.conductor.Controller
import com.google.android.material.bottomsheet.BottomSheetBehavior
import eu.kanade.tachiyomi.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.ui.library.LibraryController
import eu.kanade.tachiyomi.ui.library.display.compose.LibraryDisplaySheetContent
import eu.kanade.tachiyomi.ui.setting.SettingsLibraryController
import eu.kanade.tachiyomi.util.view.expand
import eu.kanade.tachiyomi.util.view.withFadeTransaction
import eu.kanade.tachiyomi.widget.ComposeBottomSheetDialog
import uy.kohesive.injekt.injectLazy

open class TabbedLibraryDisplaySheet(
    val controller: Controller,
) : ComposeBottomSheetDialog(controller.activity!! as ComponentActivity) {
    private val preferences: PreferencesHelper by injectLazy()
    private val libraryController = controller as? LibraryController

    init {
        setContent {
            Box(modifier = Modifier.clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))) {
                LibraryDisplaySheetContent(
                    preferences = preferences,
                    libraryController = libraryController,
                    showSettingsButton = controller !is SettingsLibraryController,
                    onSettingsClick = {
                        controller.router.pushController(SettingsLibraryController().withFadeTransaction())
                        dismiss()
                    },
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
        libraryController?.displaySheet = null
    }

    private fun sheetBehavior(): BottomSheetBehavior<View>? {
        val sheet = findViewById<View>(com.google.android.material.R.id.design_bottom_sheet) ?: return null
        return BottomSheetBehavior.from(sheet)
    }
}
