package eu.kanade.tachiyomi.ui.setting

import android.app.ActivityManager
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import androidx.compose.runtime.Composable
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

class SettingsMainController :
    ComposeSettingsController(),
    FloatingSearchInterface {
    override val settingsTitleRes: Int = R.string.settings

    init {
        setHasOptionsMenu(true)
    }

    @Composable
    override fun ComposeContent() {
        SettingsMainScreen(
            entries =
                listOf(
                    SettingsMainEntry(
                        titleRes = R.string.general,
                        iconRes = R.drawable.ic_tune_24dp,
                        onClick = { navigateTo(SettingsGeneralController()) },
                    ),
                    SettingsMainEntry(
                        titleRes = R.string.appearance,
                        iconRes = R.drawable.ic_appearance_outline_24dp,
                        onClick = { navigateTo(SettingsAppearanceController()) },
                    ),
                    SettingsMainEntry(
                        titleRes = R.string.library,
                        iconRes = R.drawable.ic_library_outline_24dp,
                        onClick = { navigateTo(SettingsLibraryController()) },
                    ),
                    SettingsMainEntry(
                        titleRes = R.string.reader,
                        iconRes = R.drawable.ic_read_outline_24dp,
                        onClick = { navigateTo(SettingsReaderController()) },
                    ),
                    SettingsMainEntry(
                        titleRes = R.string.downloads,
                        iconRes = R.drawable.ic_file_download_24dp,
                        onClick = { navigateTo(SettingsDownloadController()) },
                    ),
                    SettingsMainEntry(
                        titleRes = R.string.browse,
                        iconRes = R.drawable.ic_browse_outline_24dp,
                        onClick = { navigateTo(SettingsBrowseController()) },
                    ),
                    SettingsMainEntry(
                        titleRes = R.string.tracking,
                        iconRes = R.drawable.ic_sync_24dp,
                        onClick = { navigateTo(SettingsTrackingController()) },
                    ),
                    SettingsMainEntry(
                        titleRes = R.string.backup_and_restore,
                        iconRes = R.drawable.ic_backup_restore_24dp,
                        onClick = { navigateTo(SettingsBackupController()) },
                    ),
                    SettingsMainEntry(
                        titleRes = R.string.security,
                        iconRes = R.drawable.ic_security_24dp,
                        onClick = { navigateTo(SettingsSecurityController()) },
                    ),
                    SettingsMainEntry(
                        titleRes = R.string.advanced,
                        iconRes = R.drawable.ic_code_24dp,
                        onClick = { navigateTo(SettingsAdvancedController()) },
                    ),
                    SettingsMainEntry(
                        titleRes = R.string.about,
                        iconRes = R.drawable.ic_info_outline_24dp,
                        onClick = { navigateTo(AboutController()) },
                    ),
                ),
            contentPadding = contentPaddingValues(),
        )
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
    }
}
