package eu.kanade.tachiyomi.ui.manga

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringArrayResource
import androidx.core.graphics.drawable.toBitmap
import coil3.request.ImageRequest
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.database.DatabaseHelper
import eu.kanade.tachiyomi.data.database.models.Manga
import eu.kanade.tachiyomi.data.image.coil.useCustomCover
import eu.kanade.tachiyomi.extension.ExtensionManager
import eu.kanade.tachiyomi.source.LocalSource
import eu.kanade.tachiyomi.source.icon
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.ui.base.controller.compose.ComposeDialogController
import eu.kanade.tachiyomi.ui.manga.compose.EditMangaDialogContent
import eu.kanade.tachiyomi.util.isLocal
import eu.kanade.tachiyomi.util.lang.chop
import eu.kanade.tachiyomi.util.system.ImageUtil
import eu.kanade.tachiyomi.util.system.LocaleHelper
import eu.kanade.tachiyomi.util.system.clipboardHasImage
import eu.kanade.tachiyomi.util.system.dpToPx
import eu.kanade.tachiyomi.util.system.getClipboardImageUri
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import uy.kohesive.injekt.injectLazy

class EditMangaDialog : ComposeDialogController {
    private val manga: Manga

    private var customCoverUri by mutableStateOf<Uri?>(null)

    private var willResetCover by mutableStateOf(false)

    private val originalGenres by lazy { manga.getOriginalGenres().orEmpty() }
    private val extensionManager: ExtensionManager by injectLazy()

    private val infoController: MangaDetailsController?
        get() = targetController as? MangaDetailsController

    constructor(target: MangaDetailsController, manga: Manga) : super(
        Bundle()
            .apply {
                putLong(KEY_MANGA, manga.id!!)
            },
    ) {
        targetController = target
        this.manga = manga
    }

    @Suppress("unused")
    constructor(bundle: Bundle) : super(bundle) {
        manga =
            Injekt
                .get<DatabaseHelper>()
                .getManga(bundle.getLong(KEY_MANGA))
                .executeAsBlocking()!!
    }

    fun updateCover(uri: Uri) {
        willResetCover = false
        customCoverUri = uri
    }

    @Composable
    override fun DialogContent() {
        val context = LocalContext.current
        val view = LocalView.current
        val isLocal = manga.isLocal()

        val languages =
            remember(manga, context) {
                if (isLocal) {
                    buildLanguages(context)
                } else {
                    emptyList()
                }
            }
        val languageEntries =
            remember(languages, context) {
                languages.map { LocaleHelper.getSourceDisplayName(it, context) }
            }
        val initialLanguagePosition =
            remember(languages, context) {
                if (isLocal) {
                    languages
                        .indexOf(LocalSource.getMangaLang(manga, context))
                        .takeIf { it > -1 } ?: 0
                } else {
                    0
                }
            }

        val titleLabel = context.getString(R.string.title)
        val authorLabel = context.getString(R.string.author)
        val artistLabel = context.getString(R.string.artist)
        val descriptionLabel = context.getString(R.string.description)

        val initialTitle =
            if (isLocal) {
                if (manga.title != manga.url) manga.title else ""
            } else {
                if (manga.title != manga.originalTitle) manga.title else ""
            }
        val titleHint =
            if (isLocal) {
                "$titleLabel: ${manga.url}"
            } else {
                "$titleLabel: ${manga.originalTitle}"
            }
        val initialAuthor =
            if (isLocal) {
                manga.author ?: ""
            } else {
                if (manga.author != manga.originalAuthor) manga.author ?: "" else ""
            }
        val authorHint =
            if (isLocal || manga.originalAuthor == null) {
                authorLabel
            } else {
                "$authorLabel: ${manga.originalAuthor}"
            }
        val initialArtist =
            if (isLocal) {
                manga.artist ?: ""
            } else {
                if (manga.artist != manga.originalArtist) manga.artist ?: "" else ""
            }
        val artistHint =
            if (isLocal || manga.originalArtist == null) {
                artistLabel
            } else {
                "$artistLabel: ${manga.originalArtist}"
            }
        val initialDescription =
            if (isLocal) {
                manga.description ?: ""
            } else {
                if (manga.description != manga.originalDescription) manga.description ?: "" else ""
            }
        val descriptionHint =
            if (isLocal || manga.originalDescription == null) {
                descriptionLabel
            } else {
                "$descriptionLabel: ${manga.originalDescription?.replace("\n", " ")?.chop(20)}"
            }

        val resetCoverRequest =
            remember(manga, context) {
                ImageRequest
                    .Builder(context)
                    .data(manga)
                    .useCustomCover(false)
                    .build()
            }
        val coverModel: Any? =
            when {
                customCoverUri != null -> customCoverUri
                willResetCover -> resetCoverRequest
                else -> manga
            }

        val originalIconBitmap =
            remember(manga, context, isLocal) {
                if (isLocal) {
                    null
                } else {
                    infoController?.presenter?.source?.icon()?.let { icon ->
                        val resized = ImageUtil.resizeBitMapDrawable(icon, context.resources, 24.dpToPx)
                        (resized ?: icon).toBitmap(24.dpToPx, 24.dpToPx)
                    }
                }
            }

        EditMangaDialogContent(
            coverModel = coverModel,
            showResetCover = !isLocal,
            onCoverClick = { infoController?.changeCover() },
            onCoverLongClick = {
                if (!view.context.clipboardHasImage()) {
                    false
                } else {
                    view.startActionMode(pasteCoverActionModeCallback(view), ActionMode.TYPE_FLOATING)
                    true
                }
            },
            onResetCoverClick = {
                customCoverUri = null
                willResetCover = true
            },
            initialTitle = initialTitle,
            titleHint = titleHint,
            titleOriginal = if (isLocal) null else manga.originalTitle,
            initialAuthor = initialAuthor,
            authorHint = authorHint,
            authorOriginal = if (isLocal) null else manga.originalAuthor,
            initialArtist = initialArtist,
            artistHint = artistHint,
            artistOriginal = if (isLocal) null else manga.originalArtist,
            initialDescription = initialDescription,
            descriptionHint = descriptionHint,
            descriptionOriginal = if (isLocal) null else manga.originalDescription,
            statusEntries = stringArrayResource(R.array.manga_statuses).toList(),
            initialStatusPosition = manga.status.coerceIn(SManga.UNKNOWN, SManga.ON_HIATUS),
            statusOriginalIndex = if (isLocal) null else manga.originalStatus,
            seriesTypeEntries = stringArrayResource(R.array.series_type).toList(),
            initialSeriesTypePosition = manga.seriesType() - 1,
            seriesTypeOriginalIndex = if (isLocal) null else manga.seriesType(true) - 1,
            originalIconBitmap = originalIconBitmap,
            showLanguage = isLocal,
            languageEntries = languageEntries,
            initialLanguagePosition = initialLanguagePosition,
            initialTags = manga.getGenres().orEmpty(),
            tagIsCustom = { tag -> originalGenres.none { it.equals(tag, ignoreCase = true) } },
            seriesTypeForTags = { currentTags -> manga.seriesType(customTags = currentTags.joinToString(", ")) },
            originalSeriesTypePosition = manga.seriesType(true) - 1,
            resetTagsLabel =
                context.getString(
                    if (manga.originalGenre.isNullOrBlank() || isLocal) {
                        R.string.clear_tags
                    } else {
                        R.string.reset_tags
                    },
                ),
            canResetToOriginalTags = !(manga.originalGenre.isNullOrBlank() || isLocal),
            originalTags = manga.getOriginalGenres().orEmpty(),
            amoled =
                infoController
                    ?.presenter
                    ?.preferences
                    ?.themeDarkAmoled()
                    ?.get() ?: false,
            onSave = { title, author, artist, description, tags, statusPosition, seriesTypePosition, languagePosition ->
                infoController?.presenter?.updateManga(
                    title,
                    author,
                    artist,
                    customCoverUri,
                    description,
                    tags.toTypedArray(),
                    statusPosition,
                    seriesTypePosition,
                    languages.getOrNull(languagePosition),
                    willResetCover,
                )
            },
            onDismiss = { dismissShowingDialog() },
        )
    }

    private fun buildLanguages(context: Context): List<String> {
        val activeLangs =
            infoController
                ?.presenter
                ?.preferences
                ?.enabledLanguages()
                ?.get()
                .orEmpty()
        return listOf("") +
            extensionManager.availableExtensionsFlow.value
                .groupBy { it.lang }
                .keys
                .sortedWith(
                    compareBy(
                        { it !in activeLangs },
                        { LocaleHelper.getSourceDisplayName(it, context) },
                    ),
                ).filter { it != "all" && it != "other" }
    }

    private fun pasteCoverActionModeCallback(view: View): ActionMode.Callback =
        object : ActionMode.Callback {
            override fun onCreateActionMode(
                mode: ActionMode?,
                menu: Menu?,
            ): Boolean {
                menu?.add(0, MENU_PASTE, 0, android.R.string.paste)
                return true
            }

            override fun onPrepareActionMode(
                mode: ActionMode?,
                menu: Menu?,
            ): Boolean = false

            override fun onActionItemClicked(
                mode: ActionMode?,
                item: MenuItem?,
            ): Boolean {
                if (item?.itemId != MENU_PASTE) return false
                val uri = view.context.getClipboardImageUri() ?: return false
                updateCover(uri)
                mode?.finish()
                return true
            }

            override fun onDestroyActionMode(mode: ActionMode?) = Unit
        }

    private companion object {
        const val KEY_MANGA = "manga_id"
        const val MENU_PASTE = 1
    }
}
