package app.akaread.ui.library.display

import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import app.akaread.di.fromAppGraph
import com.bluelinelabs.conductor.Controller
import com.google.android.material.bottomsheet.BottomSheetBehavior
import app.akaread.data.preference.PreferencesHelper
import app.akaread.ui.library.LibraryController
import app.akaread.ui.library.display.compose.LibraryDisplaySheetContent
import app.akaread.ui.setting.SettingsLibraryController
import app.akaread.util.view.expand
import app.akaread.util.view.withFadeTransaction
import app.akaread.widget.ComposeBottomSheetDialog

open class TabbedLibraryDisplaySheet(
    val controller: Controller,
) : ComposeBottomSheetDialog(controller.activity!! as ComponentActivity) {
    private val preferences: PreferencesHelper by fromAppGraph { it.preferencesHelper }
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
