package app.akaread.ui.setting

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Environment
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.preference.PreferenceScreen
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.hippo.unifile.UniFile
import app.akaread.R
import app.akaread.data.database.DatabaseHelper
import app.akaread.data.database.models.Category
import app.akaread.data.preference.PreferencesHelper
import app.akaread.data.preference.asImmediateFlowIn
import app.akaread.di.AppGraph
import app.akaread.di.fromAppGraph
import app.akaread.ui.setting.compose.ComposeSettingsController
import app.akaread.ui.setting.compose.downloads.DownloadsSettingsScreen
import app.akaread.util.system.toast
import app.akaread.util.system.withOriginalWidth
import java.io.File
import app.akaread.data.preference.PreferenceKeys as Keys

class SettingsDownloadController : ComposeSettingsController() {
    override val settingsTitleRes: Int = R.string.downloads

    private val db: DatabaseHelper by fromAppGraph { it.databaseHelper }

    @Composable
    override fun ComposeContent() {
        val context = LocalContext.current
        val categories =
            remember {
                listOf(Category.createDefault(context)) + db.getCategories().executeAsBlocking()
            }
        DownloadsSettingsScreen(
            preferences = preferences,
            categoryNames = categories.map { it.name },
            categoryValues = categories.map { it.id.toString() },
            onDownloadLocationClick = {
                if (activity != null) {
                    DownloadDirectoriesDialog(this@SettingsDownloadController).show()
                }
            },
            contentPadding = contentPaddingValues(),
        )
    }

    // Settings search indexes via setupPreferenceScreen; the Compose UI path never calls it.
    override fun setupPreferenceScreen(screen: PreferenceScreen) =
        screen.apply {
            titleRes = R.string.downloads

            preference {
                key = Keys.downloadsDirectory
                titleRes = R.string.download_location
                onClick {
                    if (activity != null) {
                        DownloadDirectoriesDialog(this@SettingsDownloadController).show()
                    }
                }

                preferences.downloadsDirectory().asImmediateFlowIn(viewScope) { path ->
                    val dir = UniFile.fromUri(context, path.toUri())
                    summary = dir?.filePath ?: path
                }
            }
            switchPreference {
                key = Keys.downloadOnlyOverWifi
                titleRes = R.string.only_download_over_wifi
                defaultValue = true
            }
            switchPreference {
                bindTo(preferences.saveChaptersAsCBZ())
                titleRes = R.string.save_chapters_as_cbz
            }
            switchPreference {
                bindTo(preferences.splitTallImages())
                titleRes = R.string.split_tall_images
                summaryRes = R.string.split_tall_images_summary
            }
            switchPreference {
                bindTo(preferences.saveComicInfo())
                titleRes = R.string.save_comic_info
                summaryRes = R.string.save_comic_info_summary
            }
            sliderPreference {
                bindTo(preferences.numberOfConcurrentSourceDownloads())
                titleRes = R.string.concurrent_source_downloads
                entryValues = (1..10).toList()
                valueFormatter = { context.resources.getQuantityString(R.plurals.num_sources, it, it) }
            }
            switchPreference {
                bindTo(preferences.parallelChapterDownloads())
                titleRes = R.string.parallel_chapter_downloads
            }
            sliderPreference {
                bindTo(preferences.numberOfConcurrentPageDownloads())
                titleRes = R.string.concurrent_page_downloads
                summaryRes = R.string.concurrent_page_downloads_summary
                entryValues = (1..15).toList()
                valueFormatter = { context.resources.getQuantityString(R.plurals.num_pages, it, it) }
            }

            val dbCategories = db.getCategories().executeAsBlocking()
            val categories = listOf(Category.createDefault(context)) + dbCategories

            preferenceCategory {
                titleRes = R.string.remove_after_read

                switchPreference {
                    key = Keys.removeAfterMarkedAsRead
                    titleRes = R.string.remove_when_marked_as_read
                    defaultValue = false
                }
                intListPreference(activity) {
                    bindTo(preferences.removeAfterReadSlots())
                    titleRes = R.string.remove_after_read
                    entriesRes =
                        arrayOf(
                            R.string.never,
                            R.string.last_read_chapter,
                            R.string.second_to_last,
                            R.string.third_to_last,
                            R.string.fourth_to_last,
                            R.string.fifth_to_last,
                        )
                    entryRange = -1..4
                    defaultValue = -1
                }
                multiSelectListPreferenceMat(activity) {
                    bindTo(preferences.removeExcludeCategories())
                    titleRes = R.string.pref_remove_exclude_categories
                    entries = categories.map { it.name }
                    entryValues = categories.map { it.id.toString() }
                    noSelectionRes = R.string.none
                    preferences.removeAfterReadSlots().asImmediateFlowIn(viewScope) { isVisible = it != -1 }
                }
                switchPreference {
                    bindTo(preferences.removeBookmarkedChapters())
                    titleRes = R.string.allow_deleting_bookmarked_chapters
                }
            }

            preferenceCategory {
                titleRes = R.string.download_new_chapters

                switchPreference {
                    bindTo(preferences.downloadNewChapters())
                    titleRes = R.string.download_new_chapters
                }
                switchPreference {
                    bindTo(preferences.downloadNewUnreadChaptersOnly())
                    titleRes = R.string.download_new_unread_chapters_only
                    summaryRes = R.string.download_new_unread_chapters_only_summary
                    preferences.downloadNewChapters().asImmediateFlowIn(viewScope) { isVisible = it }
                }
                triStateListPreference(activity) {
                    preferences.apply {
                        bindTo(downloadNewChaptersInCategories(), excludeCategoriesInDownloadNew())
                    }
                    titleRes = R.string.categories
                    entries = categories.map { it.name }
                    entryValues = categories.map { it.id.toString() }
                    allSelectionRes = R.string.all

                    preferences.downloadNewChapters().asImmediateFlowIn(viewScope) { isVisible = it }
                }
            }

            preferenceCategory {
                titleRes = R.string.download_ahead

                intListPreference(activity) {
                    bindTo(preferences.autoDownloadWhileReading())
                    titleRes = R.string.auto_download_while_reading
                    entries =
                        listOf(
                            context.getString(R.string.never),
                            context.resources.getQuantityString(R.plurals.next_unread_chapters, 2, 2),
                            context.resources.getQuantityString(R.plurals.next_unread_chapters, 3, 3),
                            context.resources.getQuantityString(R.plurals.next_unread_chapters, 5, 5),
                            context.resources.getQuantityString(R.plurals.next_unread_chapters, 10, 10),
                        )
                    entryValues = listOf(0, 2, 3, 5, 10)
                }
                infoPreference(R.string.download_ahead_info)
            }

            preferenceCategory {
                titleRes = R.string.automatic_removal

                intListPreference(activity) {
                    bindTo(preferences.deleteRemovedChapters())
                    titleRes = R.string.delete_removed_chapters
                    summary = activity?.getString(R.string.delete_downloaded_if_removed_online)
                    entriesRes =
                        arrayOf(
                            R.string.ask_on_chapters_page,
                            R.string.always_keep,
                            R.string.always_delete,
                        )
                    entryRange = 0..2
                }
            }

            preferenceCategory {
                titleRes = R.string.storage_schedule_category

                switchPreference {
                    bindTo(preferences.downloadScheduleEnabled())
                    titleRes = R.string.storage_schedule_enabled
                    summaryRes = R.string.storage_schedule_enabled_summary
                }
                switchPreference {
                    bindTo(preferences.offlineMode())
                    titleRes = R.string.storage_offline_mode_title
                    summaryRes = R.string.storage_offline_mode_summary
                }
                switchPreference {
                    bindTo(preferences.splitLocalTankobonArchives())
                    titleRes = R.string.storage_tankobon_split_title
                    summaryRes = R.string.storage_tankobon_split_summary
                }
            }
        }

    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?,
    ) {
        when (requestCode) {
            DOWNLOAD_DIR ->
                if (data != null && resultCode == Activity.RESULT_OK) {
                    val context = applicationContext ?: return
                    val uri = data.data ?: return
                    val flags =
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or
                            Intent.FLAG_GRANT_WRITE_URI_PERMISSION

                    runCatching {
                        @Suppress("NewApi")
                        context.contentResolver.takePersistableUriPermission(uri, flags)
                    }

                    val file = UniFile.fromUri(context, uri) ?: return
                    preferences.downloadsDirectory().set(file.uri.toString())
                }
        }
    }

    fun predefinedDirectorySelected(selectedDir: String) {
        val path = Uri.fromFile(File(selectedDir))
        preferences.downloadsDirectory().set(path.toString())
    }

    fun customDirectorySelected() {
        try {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), DOWNLOAD_DIR)
        } catch (_: ActivityNotFoundException) {
            activity?.toast(R.string.file_picker_error)
        }
    }

    class DownloadDirectoriesDialog(
        val controller: SettingsDownloadController,
    ) : MaterialAlertDialogBuilder(controller.activity!!.withOriginalWidth()) {
        private val preferences: PreferencesHelper = AppGraph.get().preferencesHelper

        val activity = controller.activity!!

        init {
            val currentDir = preferences.downloadsDirectory().get()
            val externalDirs =
                getExternalDirs() + File(activity.getString(R.string.custom_location))
            val selectedIndex = externalDirs.map(File::toString).indexOfFirst { it in currentDir }
            val items = externalDirs.map { it.path }

            setTitle(R.string.download_location)
            setSingleChoiceItems(items.toTypedArray(), selectedIndex) { dialog, position ->
                if (position == externalDirs.lastIndex) {
                    controller.customDirectorySelected()
                } else {
                    controller.predefinedDirectorySelected(items[position])
                }
                dialog.dismiss()
            }
            setNegativeButton(android.R.string.cancel, null)
        }

        private fun getExternalDirs(): List<File> {
            val defaultDir =
                Environment.getExternalStorageDirectory().absolutePath +
                    File.separator + activity.resources?.getString(R.string.app_name) +
                    File.separator + "downloads"

            return mutableListOf(File(defaultDir)) +
                ContextCompat.getExternalFilesDirs(activity, "").filterNotNull()
        }
    }

    private companion object {
        const val DOWNLOAD_DIR = 104
    }
}
