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

    private val libraryController: LibraryController?
        get() = targetController as? LibraryController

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
        val controller = libraryController ?: return
        val hostActivity = activity ?: return
        val initialState = remember { controller.presenter.getBulkEditState(mangaIds.toList()) }
        val mangas = remember { controller.presenter.getBulkEditMangas(mangaIds.toList()) }
        val statusEntries =
            remember {
                listOf(hostActivity.getString(R.string.default_value)) +
                    hostActivity.resources.getStringArray(R.array.manga_statuses).toList() +
                    hostActivity.getString(R.string.source_default)
            }
        val seriesTypeEntries =
            remember {
                listOf(hostActivity.getString(R.string.default_value)) +
                    hostActivity.resources.getStringArray(R.array.series_type).toList() +
                    hostActivity.getString(R.string.source_default)
            }
        BulkEditMangaDialogContent(
            title = pluralStringResource(R.plurals.edit_x_series, mangaIds.size, mangaIds.size),
            mangas = mangas,
            initialState = initialState,
            statusEntries = statusEntries,
            seriesTypeEntries = seriesTypeEntries,
            amoled = controller.preferences.themeDarkAmoled().get(),
            onApply = { status, resetStatus, seriesType, resetSeriesType, resetTags, tagsToAdd, tagsToRemove ->
                controller.presenter.bulkEditManga(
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
