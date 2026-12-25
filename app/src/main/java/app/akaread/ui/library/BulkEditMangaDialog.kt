package app.akaread.ui.library

import android.os.Bundle
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.unit.dp
import app.akaread.R
import app.akaread.data.database.models.Manga
import app.akaread.ui.base.controller.compose.ComposeDialogController
import app.akaread.ui.library.compose.BulkEditMangaDialogContent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
        val idList = remember(mangaIds) { mangaIds.toList() }
        val loaded by
            produceState<Pair<List<Manga>, BulkEditState>?>(initialValue = null, key1 = idList) {
                value =
                    withContext(Dispatchers.Default) {
                        val mangas = controller.presenter.getBulkEditMangas(idList)
                        val state = controller.presenter.getBulkEditStateForMangas(mangas)
                        mangas to state
                    }
            }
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
        val resolved = loaded
        if (resolved == null) {
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(220.dp),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
            return
        }
        val (mangas, initialState) = resolved
        BulkEditMangaDialogContent(
            title = pluralStringResource(R.plurals.edit_x_series, mangaIds.size, mangaIds.size),
            mangas = mangas,
            initialState = initialState,
            statusEntries = statusEntries,
            seriesTypeEntries = seriesTypeEntries,
            amoled = controller.preferences.themeDarkAmoled().get(),
            onApply = { status, resetStatus, seriesType, resetSeriesType, resetTags, tagsToAdd, tagsToRemove ->
                controller.presenter.bulkEditManga(
                    mangaIds = idList,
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
