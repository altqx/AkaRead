package eu.kanade.tachiyomi.ui.library

import android.os.Bundle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.pluralStringResource
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.base.controller.compose.ComposeDialogController
import eu.kanade.tachiyomi.ui.library.compose.BulkEditMangaDialogContent

class BulkEditMangaDialog : ComposeDialogController {
    private val mangaIds: LongArray

    private val libraryController
        get() = targetController as LibraryController

    constructor(target: LibraryController, mangaIds: LongArray) : super(
        Bundle().apply { putLongArray(KEY_MANGA_IDS, mangaIds) },
    ) {
        targetController = target
        this.mangaIds = mangaIds
    }

    @Suppress("unused")
    constructor(bundle: Bundle) : super(bundle) {
        mangaIds = bundle.getLongArray(KEY_MANGA_IDS) ?: longArrayOf()
    }

    @Composable
    override fun DialogContent() {
        val initialState = remember { libraryController.presenter.getBulkEditState(mangaIds.toList()) }
        val mangas = remember { libraryController.presenter.getBulkEditMangas(mangaIds.toList()) }
        val statusEntries =
            remember {
                listOf(activity!!.getString(R.string.default_value)) +
                    activity!!.resources.getStringArray(R.array.manga_statuses).toList() +
                    activity!!.getString(R.string.source_default)
            }
        val seriesTypeEntries =
            remember {
                listOf(activity!!.getString(R.string.default_value)) +
                    activity!!.resources.getStringArray(R.array.series_type).toList() +
                    activity!!.getString(R.string.source_default)
            }
        BulkEditMangaDialogContent(
            title = pluralStringResource(R.plurals.edit_x_series, mangaIds.size, mangaIds.size),
            mangas = mangas,
            initialState = initialState,
            statusEntries = statusEntries,
            seriesTypeEntries = seriesTypeEntries,
            amoled = libraryController.preferences.themeDarkAmoled().get(),
            onApply = { status, resetStatus, seriesType, resetSeriesType, resetTags, tagsToAdd, tagsToRemove ->
                libraryController.presenter.bulkEditManga(
                    mangaIds = mangaIds.toList(),
                    status = status,
                    resetStatus = resetStatus,
                    seriesType = seriesType,
                    resetSeriesType = resetSeriesType,
                    resetTags = resetTags,
                    tagsToAdd = tagsToAdd,
                    tagsToRemove = tagsToRemove,
                )
            },
            onDismiss = { dismissShowingDialog() },
        )
    }

    companion object {
        private const val KEY_MANGA_IDS = "manga_ids"
    }
}
