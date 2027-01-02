package app.akaread.ui.setting

import android.app.ActivityManager
import android.os.Bundle
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.material3.adaptive.collectFoldingFeaturesAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.getSystemService
import androidx.window.layout.FoldingFeature
import com.bluelinelabs.conductor.Controller
import com.bluelinelabs.conductor.RouterTransaction
import com.bluelinelabs.conductor.changehandler.SimpleSwapChangeHandler
import app.akaread.BuildConfig
import app.akaread.R
import app.akaread.data.updater.GITHUB_URL
import app.akaread.ui.main.FloatingSearchInterface
import app.akaread.ui.more.AboutController
import app.akaread.ui.navigation.AdaptivePanePolicy
import app.akaread.ui.setting.compose.ComposeSettingsController
import app.akaread.ui.setting.compose.SettingsBadgeTone
import app.akaread.ui.setting.compose.SettingsHubGroup
import app.akaread.ui.setting.compose.SettingsMainEntry
import app.akaread.ui.setting.compose.SettingsMainScreen
import app.akaread.ui.setting.compose.collectAsState
import app.akaread.ui.setting.search.SettingsSearchController
import app.akaread.util.view.activityBinding
import app.akaread.util.view.fadeTransactionHandler
import app.akaread.util.view.openInBrowser
import app.akaread.util.view.withFadeTransaction
import kotlin.reflect.KClass

class SettingsMainController :
    ComposeSettingsController(),
    FloatingSearchInterface {
    override val settingsTitleRes: Int = R.string.settings

    private data class CategorySpec(
        @StringRes val titleRes: Int,
        @DrawableRes val iconRes: Int,
        val group: SettingsHubGroup,
        val badgeTone: SettingsBadgeTone,
        val controllerClass: KClass<out ComposeSettingsController>,
        val factory: () -> ComposeSettingsController,
    )

    private val categories: List<CategorySpec> =
        listOf(
            CategorySpec(
                R.string.general,
                R.drawable.ic_tune_24dp,
                SettingsHubGroup.PERSONALIZATION,
                SettingsBadgeTone.PRIMARY,
                SettingsGeneralController::class,
            ) { SettingsGeneralController() },
            CategorySpec(
                R.string.appearance,
                R.drawable.ic_appearance_outline_24dp,
                SettingsHubGroup.PERSONALIZATION,
                SettingsBadgeTone.PRIMARY,
                SettingsAppearanceController::class,
            ) { SettingsAppearanceController() },
            CategorySpec(
                R.string.reader,
                R.drawable.ic_read_outline_24dp,
                SettingsHubGroup.PERSONALIZATION,
                SettingsBadgeTone.PRIMARY,
                SettingsReaderController::class,
            ) { SettingsReaderController() },
            CategorySpec(
                R.string.library,
                R.drawable.ic_library_outline_24dp,
                SettingsHubGroup.COLLECTION,
                SettingsBadgeTone.SECONDARY,
                SettingsLibraryController::class,
            ) { SettingsLibraryController() },
            CategorySpec(
                R.string.browse,
                R.drawable.ic_browse_outline_24dp,
                SettingsHubGroup.COLLECTION,
                SettingsBadgeTone.SECONDARY,
                SettingsBrowseController::class,
            ) { SettingsBrowseController() },
            CategorySpec(
                R.string.tracking,
                R.drawable.ic_sync_24dp,
                SettingsHubGroup.COLLECTION,
                SettingsBadgeTone.SECONDARY,
                SettingsTrackingController::class,
            ) { SettingsTrackingController() },
            CategorySpec(
                R.string.downloads,
                R.drawable.ic_file_download_24dp,
                SettingsHubGroup.STORAGE,
                SettingsBadgeTone.TERTIARY,
                SettingsDownloadController::class,
            ) { SettingsDownloadController() },
            CategorySpec(
                R.string.backup_and_restore,
                R.drawable.ic_backup_restore_24dp,
                SettingsHubGroup.STORAGE,
                SettingsBadgeTone.TERTIARY,
                SettingsBackupController::class,
            ) { SettingsBackupController() },
            CategorySpec(
                R.string.security,
                R.drawable.ic_security_24dp,
                SettingsHubGroup.STORAGE,
                SettingsBadgeTone.TERTIARY,
                SettingsSecurityController::class,
            ) { SettingsSecurityController() },
            CategorySpec(
                R.string.advanced,
                R.drawable.ic_code_24dp,
                SettingsHubGroup.SYSTEM,
                SettingsBadgeTone.SYSTEM,
                SettingsAdvancedController::class,
            ) { SettingsAdvancedController() },
            CategorySpec(
                R.string.about,
                R.drawable.ic_info_outline_24dp,
                SettingsHubGroup.SYSTEM,
                SettingsBadgeTone.SYSTEM,
                AboutController::class,
            ) { AboutController() },
        )

    private var selectedCategoryTitleRes by mutableIntStateOf(categories.first().titleRes)
    private var pendingPreferenceKey by mutableStateOf<String?>(null)
    private var hasVerticalHinge = false

    init {
        setHasOptionsMenu(true)
    }

    @Composable
    override fun ComposeContent() {
        val screenWidthDp = LocalConfiguration.current.screenWidthDp
        val foldingFeatures by collectFoldingFeaturesAsState()
        val hasVerticalHinge =
            foldingFeatures.any {
                it.orientation == FoldingFeature.Orientation.VERTICAL &&
                    (it.isSeparating || it.state == FoldingFeature.State.HALF_OPENED)
            }
        SideEffect {
            this.hasVerticalHinge = hasVerticalHinge
        }
        val useTwoPane = AdaptivePanePolicy.shouldUseSettingsTwoPane(screenWidthDp, hasVerticalHinge)
        val selectedCategory =
            categories.firstOrNull { it.titleRes == selectedCategoryTitleRes } ?: categories.first()

        val nightMode by preferences.nightMode().collectAsState()
        val lightTheme by preferences.lightTheme().collectAsState()
        val darkTheme by preferences.darkTheme().collectAsState()
        val themeDarkAmoled by preferences.themeDarkAmoled().collectAsState()
        val backupInterval by preferences.backupInterval().collectAsState()
        val useBiometrics by preferences.useBiometrics().collectAsState()

        val appearanceSummary =
            buildAppearanceSummary(
                nightMode = nightMode,
                lightThemeName = stringResource(lightTheme.nameRes),
                darkThemeName = stringResource(darkTheme.darkNameRes),
                amoled = themeDarkAmoled,
            )
        val backupSummary = buildBackupSummary(backupInterval)
        val securitySummary =
            if (useBiometrics) {
                stringResource(R.string.lock_with_biometrics)
            } else {
                stringResource(R.string.settings_hub_security_summary)
            }
        val aboutSummary =
            if (BuildConfig.DEBUG) {
                "${stringResource(R.string.app_name)} r${BuildConfig.COMMIT_COUNT}"
            } else {
                "${stringResource(R.string.app_name)} v${BuildConfig.VERSION_NAME}"
            }

        SettingsMainScreen(
            entries =
                categories.map { category ->
                    val summary =
                        when (category.titleRes) {
                            R.string.general -> stringResource(R.string.settings_hub_general_summary)
                            R.string.appearance -> appearanceSummary
                            R.string.reader -> stringResource(R.string.settings_hub_reader_summary)
                            R.string.library -> stringResource(R.string.settings_hub_library_summary)
                            R.string.browse -> stringResource(R.string.settings_hub_browse_summary)
                            R.string.tracking -> stringResource(R.string.settings_hub_tracking_summary)
                            R.string.downloads -> stringResource(R.string.settings_hub_downloads_summary)
                            R.string.backup_and_restore -> backupSummary
                            R.string.security -> securitySummary
                            R.string.advanced -> stringResource(R.string.settings_hub_advanced_summary)
                            R.string.about -> aboutSummary
                            else -> null
                        }
                    SettingsMainEntry(
                        titleRes = category.titleRes,
                        iconRes = category.iconRes,
                        summary = summary,
                        group = category.group,
                        badgeTone = category.badgeTone,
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

    @Composable
    private fun buildAppearanceSummary(
        nightMode: Int,
        lightThemeName: String,
        darkThemeName: String,
        amoled: Boolean,
    ): String =
        when (nightMode) {
            AppCompatDelegate.MODE_NIGHT_NO ->
                "$lightThemeName • ${stringResource(R.string.settings_theme_mode_light)}"
            AppCompatDelegate.MODE_NIGHT_YES ->
                if (amoled) {
                    "$darkThemeName • ${stringResource(R.string.pure_black_dark_mode)}"
                } else {
                    "$darkThemeName • ${stringResource(R.string.settings_theme_mode_dark)}"
                }
            else -> stringResource(R.string.follow_system_theme)
        }

    @Composable
    private fun buildBackupSummary(backupInterval: Int): String =
        when (backupInterval) {
            0 -> stringResource(R.string.settings_hub_backup_summary)
            1 -> "${stringResource(R.string.automatic_backups)} • ${stringResource(R.string.every_1_hour)}"
            6 -> "${stringResource(R.string.automatic_backups)} • ${stringResource(R.string.every_6_hours)}"
            12 -> "${stringResource(R.string.automatic_backups)} • ${stringResource(R.string.every_12_hours)}"
            24 -> "${stringResource(R.string.automatic_backups)} • ${stringResource(R.string.daily)}"
            48 -> "${stringResource(R.string.automatic_backups)} • ${stringResource(R.string.every_2_days)}"
            168 -> "${stringResource(R.string.automatic_backups)} • ${stringResource(R.string.weekly)}"
            else -> stringResource(R.string.settings_hub_backup_summary)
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
        if (!AdaptivePanePolicy.shouldUseSettingsTwoPane(screenWidthDp, hasVerticalHinge)) return false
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
        openSearch()
    }

    private fun openSearch() {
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
        private const val URL_HELP = "$GITHUB_URL#readme"
        private const val DETAIL_ROUTER_TAG = "settings_detail_router"
        private const val STATE_SELECTED_CATEGORY = "selected_category_title_res"
    }
}
