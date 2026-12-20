package eu.kanade.tachiyomi.ui.setting

import android.app.ActivityManager
import android.os.Bundle
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.getSystemService
import com.bluelinelabs.conductor.Controller
import com.bluelinelabs.conductor.RouterTransaction
import com.bluelinelabs.conductor.changehandler.SimpleSwapChangeHandler
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.main.FloatingSearchInterface
import eu.kanade.tachiyomi.ui.more.AboutController
import eu.kanade.tachiyomi.ui.setting.compose.ComposeSettingsController
import eu.kanade.tachiyomi.ui.setting.compose.SettingsMainEntry
import eu.kanade.tachiyomi.ui.setting.compose.SettingsMainScreen
import eu.kanade.tachiyomi.ui.setting.search.SettingsSearchController
import eu.kanade.tachiyomi.util.view.activityBinding
import eu.kanade.tachiyomi.util.view.fadeTransactionHandler
import eu.kanade.tachiyomi.util.view.openInBrowser
import eu.kanade.tachiyomi.util.view.withFadeTransaction
import kotlin.reflect.KClass

class SettingsMainController :
    ComposeSettingsController(),
    FloatingSearchInterface {
    override val settingsTitleRes: Int = R.string.settings

    private data class CategorySpec(
        @StringRes val titleRes: Int,
        @DrawableRes val iconRes: Int,
        val controllerClass: KClass<out ComposeSettingsController>,
        val factory: () -> ComposeSettingsController,
    )

    private val categories: List<CategorySpec> =
        listOf(
            CategorySpec(R.string.general, R.drawable.ic_tune_24dp, SettingsGeneralController::class) {
                SettingsGeneralController()
            },
            CategorySpec(R.string.appearance, R.drawable.ic_appearance_outline_24dp, SettingsAppearanceController::class) {
                SettingsAppearanceController()
            },
            CategorySpec(R.string.library, R.drawable.ic_library_outline_24dp, SettingsLibraryController::class) {
                SettingsLibraryController()
            },
            CategorySpec(R.string.reader, R.drawable.ic_read_outline_24dp, SettingsReaderController::class) {
                SettingsReaderController()
            },
            CategorySpec(R.string.downloads, R.drawable.ic_file_download_24dp, SettingsDownloadController::class) {
                SettingsDownloadController()
            },
            CategorySpec(R.string.browse, R.drawable.ic_browse_outline_24dp, SettingsBrowseController::class) {
                SettingsBrowseController()
            },
            CategorySpec(R.string.tracking, R.drawable.ic_sync_24dp, SettingsTrackingController::class) {
                SettingsTrackingController()
            },
            CategorySpec(R.string.backup_and_restore, R.drawable.ic_backup_restore_24dp, SettingsBackupController::class) {
                SettingsBackupController()
            },
            CategorySpec(R.string.security, R.drawable.ic_security_24dp, SettingsSecurityController::class) {
                SettingsSecurityController()
            },
            CategorySpec(R.string.advanced, R.drawable.ic_code_24dp, SettingsAdvancedController::class) {
                SettingsAdvancedController()
            },
            CategorySpec(R.string.about, R.drawable.ic_info_outline_24dp, AboutController::class) {
                AboutController()
            },
        )

    private var selectedCategoryTitleRes by mutableIntStateOf(categories.first().titleRes)
    private var pendingPreferenceKey by mutableStateOf<String?>(null)

    init {
        setHasOptionsMenu(true)
    }

    @Composable
    override fun ComposeContent() {
        val screenWidthDp = LocalConfiguration.current.screenWidthDp
        val useTwoPane = SettingsLayoutPolicy.useTwoPane(screenWidthDp)
        val selectedCategory =
            categories.firstOrNull { it.titleRes == selectedCategoryTitleRes } ?: categories.first()

        SettingsMainScreen(
            entries =
                categories.map { category ->
                    SettingsMainEntry(
                        titleRes = category.titleRes,
                        iconRes = category.iconRes,
                        onClick = {
                            if (useTwoPane) {
                                if (selectedCategoryTitleRes != category.titleRes) {
                                    pendingPreferenceKey = null
                                    selectedCategoryTitleRes = category.titleRes
                                }
                            } else {
                                navigateTo(category.factory())
                            }
                        },
                    )
                },
            contentPadding = contentPaddingValues(),
            twoPane = useTwoPane,
            selectedTitleRes = selectedCategory.titleRes,
            listPaneWidth = SettingsLayoutPolicy.listPaneWidthDp(screenWidthDp).dp,
            detailTitle = stringResource(selectedCategory.titleRes),
            detailContent =
                if (useTwoPane) {
                    {
                        val keyToScroll = pendingPreferenceKey
                        AndroidView(
                            factory = { context ->
                                FrameLayout(context).apply {
                                    id = R.id.settings_detail_container
                                    layoutParams =
                                        ViewGroup.LayoutParams(
                                            ViewGroup.LayoutParams.MATCH_PARENT,
                                            ViewGroup.LayoutParams.MATCH_PARENT,
                                        )
                                }
                            },
                            update = { container ->
                                val childRouter = getChildRouter(container, DETAIL_ROUTER_TAG)
                                val current = childRouter.backstack.lastOrNull()?.controller as? ComposeSettingsController
                                if (current == null || current::class != selectedCategory.controllerClass) {
                                    val next =
                                        selectedCategory.factory().apply {
                                            preferenceKey = keyToScroll
                                        }
                                    pendingPreferenceKey = null
                                    childRouter.setRoot(
                                        RouterTransaction
                                            .with(next)
                                            .pushChangeHandler(SimpleSwapChangeHandler())
                                            .popChangeHandler(SimpleSwapChangeHandler()),
                                    )
                                } else if (keyToScroll != null) {
                                    current.requestScrollToKey(keyToScroll)
                                    pendingPreferenceKey = null
                                }
                            },
                        )
                    }
                } else {
                    null
                },
        )
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_SELECTED_CATEGORY, selectedCategoryTitleRes)
    }

    override fun onRestoreInstanceState(savedInstanceState: Bundle) {
        super.onRestoreInstanceState(savedInstanceState)
        val restored = savedInstanceState.getInt(STATE_SELECTED_CATEGORY, categories.first().titleRes)
        if (categories.any { it.titleRes == restored }) {
            selectedCategoryTitleRes = restored
        }
    }

    fun openFromSearch(controller: SettingsController): Boolean {
        val screenWidthDp = resources?.configuration?.screenWidthDp ?: return false
        if (!SettingsLayoutPolicy.useTwoPane(screenWidthDp)) return false
        val category = categories.firstOrNull { it.controllerClass == controller::class } ?: return false
        pendingPreferenceKey = controller.preferenceKey
        selectedCategoryTitleRes = category.titleRes
        return true
    }

    override fun onCreateOptionsMenu(
        menu: Menu,
        inflater: MenuInflater,
    ) {
        inflater.inflate(R.menu.settings_main, menu)
        activityBinding?.searchToolbar?.searchQueryHint = applicationContext?.getString(R.string.search_settings)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_help -> openInBrowser(URL_HELP)
        }
        return super.onOptionsItemSelected(item)
    }

    override fun onActionViewExpand(item: MenuItem?) {
        val isLowRam = activity?.getSystemService<ActivityManager>()?.isLowRamDevice == true
        router.pushController(
            RouterTransaction
                .with(SettingsSearchController())
                .pushChangeHandler(SimpleSwapChangeHandler(removesFromViewOnPush = isLowRam))
                .popChangeHandler(fadeTransactionHandler()),
        )
    }

    private fun navigateTo(controller: Controller) {
        router.pushController(controller.withFadeTransaction())
    }

    private companion object {
        private const val URL_HELP = "https://mihon.app/docs/guides/troubleshooting/"
        private const val DETAIL_ROUTER_TAG = "settings_detail_router"
        private const val STATE_SELECTED_CATEGORY = "selected_category_title_res"
    }
}
