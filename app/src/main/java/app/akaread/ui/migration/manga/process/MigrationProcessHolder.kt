package app.akaread.ui.migration.manga.process

import android.view.View
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import app.akaread.di.fromAppGraph
import coil3.dispose
import coil3.imageLoader
import coil3.request.ImageRequest
import app.akaread.R
import app.akaread.data.database.DatabaseHelper
import app.akaread.data.database.models.Manga
import app.akaread.data.image.coil.CoverViewTarget
import app.akaread.data.image.coil.useCustomCover
import app.akaread.databinding.MangaGridItemBinding
import app.akaread.databinding.MigrationProcessItemBinding
import eu.kanade.tachiyomi.source.Source
import app.akaread.source.SourceManager
import app.akaread.ui.base.holder.BaseFlexibleViewHolder
import app.akaread.ui.library.setFreeformCoverRatio
import app.akaread.ui.manga.MangaDetailsController
import app.akaread.util.system.executeOnIO
import app.akaread.util.system.launchUI
import app.akaread.util.system.withUIContext
import app.akaread.util.view.setCards
import app.akaread.util.view.setVectorCompat
import app.akaread.util.view.withFadeTransaction
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import java.text.DecimalFormat

class MigrationProcessHolder(
    private val view: View,
    private val adapter: MigrationProcessAdapter,
) : BaseFlexibleViewHolder(view, adapter) {
    private val db: DatabaseHelper by fromAppGraph { it.databaseHelper }
    private val sourceManager: SourceManager by fromAppGraph { it.sourceManager }
    private var item: MigrationProcessItem? = null
    private val binding = MigrationProcessItemBinding.bind(view)
    private var migrationJob: Job? = null
    private var scope = MainScope()

    init {
        binding.skipManga.setOnClickListener { it.post { adapter.removeManga(flexibleAdapterPosition) } }
        arrayOf(binding.migrationMangaCardFrom, binding.migrationMangaCardTo).forEach {
            setCards(adapter.preferences.outlineOnCovers().get(), it.card, it.unreadDownloadBadge.badgeView)
        }
        binding.migrationMangaCardFrom.title.maxLines = 1
        binding.migrationMangaCardTo.title.maxLines = 1
    }

    fun bind(item: MigrationProcessItem) {
        this.item = item
        migrationJob?.cancel()
        binding.migrationMangaCardFrom.resetManga()
        binding.migrationMangaCardTo.resetManga()

        binding.migrationMenu.setVectorCompat(
            R.drawable.ic_more_vert_24dp,
            R.attr.colorOnBackground,
        )
        binding.skipManga.setVectorCompat(
            R.drawable.ic_close_24dp,
            R.attr.colorOnBackground,
        )
        binding.migrationMenu.isInvisible = true
        binding.skipManga.isVisible = true

        migrationJob =
            scope.launchUI {
                binding.migrationMangaCardFrom.setFreeformCoverRatio(item.manga.manga())
                binding.migrationMangaCardTo.setFreeformCoverRatio(null)

                val manga = item.manga.manga()
                val source = item.manga.mangaSource()

                if (manga != null) {
                    withUIContext {
                        binding.migrationMangaCardFrom.attachManga(manga, source)
                        binding.migrationMangaCardFrom.root.setOnClickListener {
                            adapter.controller.router.pushController(
                                MangaDetailsController(
                                    manga,
                                    true,
                                ).withFadeTransaction(),
                            )
                        }
                    }

                    val searchResult =
                        item.manga.searchResult.get()?.let {
                            db.getManga(it).executeOnIO()
                        }
                    val resultSource =
                        searchResult?.source?.let {
                            sourceManager.get(it)
                        }
                    withUIContext {
                        if (item.manga.mangaId != this@MigrationProcessHolder.item?.manga?.mangaId ||
                            item.manga.migrationStatus == MigrationStatus.RUNNUNG
                        ) {
                            return@withUIContext
                        }
                        if (searchResult != null && resultSource != null) {
                            binding.migrationMangaCardTo.attachManga(searchResult, resultSource)
                            binding.migrationMangaCardTo.root.setOnClickListener {
                                adapter.controller.router.pushController(
                                    MangaDetailsController(
                                        searchResult,
                                        true,
                                    ).withFadeTransaction(),
                                )
                            }
                        } else {
                            binding.migrationMangaCardTo.coverThumbnail.setImageDrawable(null)
                            binding.migrationMangaCardTo.progress.isVisible = false
                            binding.migrationMangaCardTo.title.text =
                                view.context.getString(R.string.no_alternatives_found)
                        }
                        binding.migrationMenu.isVisible = true
                        binding.skipManga.isVisible = false
                        adapter.sourceFinished()
                    }
                }
            }
    }

    fun unbind() {
        migrationJob?.cancel()
        binding.migrationMangaCardTo.resetManga()
        binding.migrationMangaCardFrom.resetManga()
    }

    private fun MangaGridItemBinding.resetManga() {
        progress.isVisible = true
        coverThumbnail.dispose()
        coverThumbnail.setImageDrawable(null)
        compactTitle.text = ""
        title.text = ""
        subtitle.text = ""
        unreadDownloadBadge.badgeView.setChapters(null)
        (root.layoutParams as ConstraintLayout.LayoutParams).verticalBias = 0.5f
        subtitle.text = ""
        root.setOnClickListener(null)
    }

    private suspend fun MangaGridItemBinding.attachManga(
        manga: Manga,
        source: Source,
    ) {
        val mangaChapters = db.getChapters(manga).executeOnIO()
        (root.layoutParams as ConstraintLayout.LayoutParams).verticalBias = 1f
        progress.isVisible = false

        val request =
            ImageRequest
                .Builder(view.context)
                .data(manga)
                .target(CoverViewTarget(coverThumbnail, progress))
                .useCustomCover(false)
                .build()
        view.context.imageLoader.enqueue(request)

        compactTitle.isVisible = true
        gradient.isVisible = true
        compactTitle.text =
            if (manga.title.isBlank()) {
                view.context.getString(R.string.unknown)
            } else {
                manga.title
            }

        gradient.isVisible = true
        title.text = source.toString()

        unreadDownloadBadge.badgeView.setChapters(mangaChapters.size)
        val latestChapter = mangaChapters.maxOfOrNull { it.chapter_number } ?: -1f

        if (latestChapter > 0f) {
            subtitle.text =
                root.context.getString(
                    R.string.latest_,
                    DecimalFormat("#.#").format(latestChapter),
                )
        } else {
            subtitle.text =
                root.context.getString(
                    R.string.latest_,
                    root.context.getString(R.string.unknown),
                )
        }
    }
}
