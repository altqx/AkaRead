package app.akaread.ui.source.globalsearch

import android.annotation.SuppressLint
import android.graphics.drawable.Drawable
import android.view.View
import android.widget.ImageView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import coil3.dispose
import coil3.imageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.request.placeholder
import com.google.android.material.animation.AnimationUtils.lerp
import com.google.android.material.shape.CornerFamily
import app.akaread.R
import app.akaread.data.database.DatabaseHelper
import app.akaread.data.database.models.Chapter
import app.akaread.data.database.models.Manga
import app.akaread.data.image.coil.CoverViewTarget
import app.akaread.data.image.coil.useCustomCover
import app.akaread.data.preference.PreferencesHelper
import app.akaread.databinding.SourceGlobalSearchControllerCardItemBinding
import app.akaread.di.fromAppGraph
import app.akaread.ui.base.holder.BaseFlexibleViewHolder
import app.akaread.util.system.isLTR
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DecimalFormat

@SuppressLint("RestrictedApi")
class GlobalSearchMangaHolder(
    view: View,
    adapter: GlobalSearchCardAdapter,
) : BaseFlexibleViewHolder(view, adapter) {
    private val binding = SourceGlobalSearchControllerCardItemBinding.bind(view)
    private var boundMangaId: Long? = null
    private var chapterLoadJob: Job? = null

    init {
        itemView.setOnClickListener {
            val item = adapter.getItem(flexibleAdapterPosition)
            if (item != null) {
                adapter.mangaClickListener.onMangaClick(item.manga)
            }
        }
        val radius = binding.favoriteButton.radius
        binding.favoriteButton.shapeAppearanceModel =
            binding.favoriteButton.shapeAppearanceModel
                .toBuilder()
                .apply {
                    if (itemView.context.resources.isLTR) {
                        setTopLeftCorner(CornerFamily.ROUNDED, 0f)
                        setBottomLeftCorner(CornerFamily.ROUNDED, 0f)
                        setBottomRightCorner(CornerFamily.ROUNDED, radius)
                        setTopRightCorner(CornerFamily.ROUNDED, 0f)
                    } else {
                        setTopLeftCorner(CornerFamily.ROUNDED, 0f)
                        setBottomLeftCorner(CornerFamily.ROUNDED, radius)
                        setBottomRightCorner(CornerFamily.ROUNDED, 0f)
                        setTopRightCorner(CornerFamily.ROUNDED, 0f)
                    }
                }.build()
        itemView.setOnLongClickListener {
            adapter.mangaClickListener.onMangaLongClick(flexibleAdapterPosition, adapter)
            true
        }
        binding.maskableLayout.setOnMaskChangedListener { maskRect ->
            // Any custom motion to run when mask size changes
            binding.title.translationX = maskRect.left
            binding.title.setAlpha(lerp(1F, 0F, 0F, 80F, maskRect.left))
            binding.favoriteButton.setAlpha(binding.title.alpha)
        }
        itemView.addOnAttachStateChangeListener(
            object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) = Unit

                override fun onViewDetachedFromWindow(v: View) {
                    chapterLoadJob?.cancel()
                    chapterLoadJob = null
                }
            },
        )
    }

    fun bind(
        manga: Manga,
        isDuplicateInLibrary: Boolean,
    ) {
        binding.title.text = manga.title
        binding.favoriteButton.isVisible = manga.favorite
        applyUniformGridIfNeeded()
        binding.duplicateInLibraryButton.isVisible = isDuplicateInLibrary
        setImage(manga)
        loadChaptersCount(manga, forceRefresh = false)
        binding.itemImage.alpha = if (manga.favorite || isDuplicateInLibrary) 0.34f else 1.0f
    }

    private fun applyUniformGridIfNeeded() {
        val isUniform = preferences.uniformGrid().get()
        if (isUniform) {
            // Match library uniform size behavior
            binding.itemImage.adjustViewBounds = false
            binding.itemImage.scaleType = ImageView.ScaleType.CENTER_CROP
            binding.itemImage.updateLayoutParams<ConstraintLayout.LayoutParams> {
                height = ConstraintLayout.LayoutParams.MATCH_CONSTRAINT
                dimensionRatio = "15:22"
            }
        } else {
            // Revert to freeform behavior
            binding.itemImage.adjustViewBounds = true
            binding.itemImage.scaleType = ImageView.ScaleType.CENTER_CROP
            binding.itemImage.updateLayoutParams<ConstraintLayout.LayoutParams> {
                height = ConstraintLayout.LayoutParams.WRAP_CONTENT
                // clear ratio
                dimensionRatio = ""
            }
        }
    }

    var drawable: Drawable? = null

    fun setImage(manga: Manga) {
        binding.itemImage.dispose()
        if (!manga.thumbnail_url.isNullOrEmpty()) {
            val request =
                ImageRequest
                    .Builder(itemView.context)
                    .data(manga)
                    .placeholder(android.R.color.transparent)
                    .memoryCachePolicy(CachePolicy.DISABLED)
                    .target(CoverViewTarget(binding.itemImage, binding.progress))
                    .useCustomCover(false)
                    .crossfade(false)
                    .build()
            itemView.context.imageLoader.enqueue(request)
        }
    }

    fun setChaptersCount(manga: Manga) {
        loadChaptersCount(manga, forceRefresh = true)
    }

    private fun loadChaptersCount(
        manga: Manga,
        forceRefresh: Boolean,
    ) {
        chapterLoadJob?.cancel()
        chapterLoadJob = null
        val mangaId = manga.id
        boundMangaId = mangaId
        binding.subtitle.text = null
        binding.unreadDownloadBadge.badgeView.setChapters(null)
        if (!preferences.fetchMangaChapters().get() || mangaId == null) {
            return
        }
        if (!forceRefresh) {
            val cached = chapterSummaryCache[mangaId]
            if (cached != null) {
                applyChapterSummary(manga, cached)
                return
            }
        }
        chapterLoadJob =
            holderScope.launch {
                val summary =
                    withContext(Dispatchers.IO) {
                        summarizeGlobalSearchChapters(db.getChapters(mangaId).executeAsBlocking())
                    }
                chapterSummaryCache[mangaId] = summary
                withContext(Dispatchers.Main.immediate) {
                    if (boundMangaId == mangaId) {
                        applyChapterSummary(manga, summary)
                    }
                }
            }
    }

    private fun applyChapterSummary(
        manga: Manga,
        summary: GlobalSearchChapterSummary,
    ) {
        if (summary.chapterCount <= 0) {
            return
        }
        if (!manga.favorite) {
            binding.unreadDownloadBadge.badgeView.setChapters(summary.chapterCount)
        }
        if (summary.latestChapter >= 0f) {
            binding.subtitle.text =
                binding.root.context.getString(
                    R.string.latest_,
                    DecimalFormat("#.#").format(summary.latestChapter),
                )
        } else {
            binding.subtitle.text =
                binding.root.context.getString(
                    R.string.latest_,
                    binding.root.context.getString(R.string.unknown),
                )
        }
    }

    private companion object {
        private val db: DatabaseHelper by fromAppGraph { it.databaseHelper }
        private val preferences: PreferencesHelper by fromAppGraph { it.preferencesHelper }
        private val holderScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val chapterSummaryCache = GlobalSearchChapterSummaryCache()
    }
}

internal data class GlobalSearchChapterSummary(
    val chapterCount: Int,
    val latestChapter: Float,
)

internal fun summarizeGlobalSearchChapters(chapters: List<Chapter>): GlobalSearchChapterSummary {
    if (chapters.isEmpty()) return GlobalSearchChapterSummary(chapterCount = 0, latestChapter = -1f)
    return GlobalSearchChapterSummary(
        chapterCount = chapters.size,
        latestChapter = chapters.maxOfOrNull { it.chapter_number } ?: -1f,
    )
}

internal class GlobalSearchChapterSummaryCache(
    private val maxEntries: Int = 512,
) {
    private val map =
        object : LinkedHashMap<Long, GlobalSearchChapterSummary>(maxEntries, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, GlobalSearchChapterSummary>?): Boolean =
                size > maxEntries
        }

    @Synchronized
    operator fun get(mangaId: Long): GlobalSearchChapterSummary? = map[mangaId]

    @Synchronized
    operator fun set(
        mangaId: Long,
        summary: GlobalSearchChapterSummary,
    ) {
        map[mangaId] = summary
    }

    @Synchronized
    fun clear() {
        map.clear()
    }
}
