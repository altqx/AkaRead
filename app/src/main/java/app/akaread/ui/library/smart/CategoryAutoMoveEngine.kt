package app.akaread.ui.library.smart

import app.akaread.data.database.DatabaseHelper
import app.akaread.data.database.models.Chapter
import app.akaread.data.database.models.Manga
import app.akaread.data.database.models.MangaCategory
import app.akaread.data.preference.PreferenceStore
import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class CategoryAutoMoveConfig(
    val enabled: Boolean = false,
    val planToReadCategoryId: Int? = null,
    val readingCategoryId: Int? = null,
    val completedCategoryId: Int? = null,
)

enum class LifecycleTransition {
    NONE,
    PLAN_TO_READ_TO_READING,
    READING_TO_COMPLETED,
}

data class AutoMoveDecision(
    val targetCategoryIds: List<Int>,
    val transition: LifecycleTransition,
)

class CategoryAutoMoveEngine(
    private val preferenceStore: PreferenceStore,
    private val json: Json = DefaultJson,
) {
    private val configPref = preferenceStore.getString(KEY_AUTO_MOVE_CONFIG, "")

    fun getConfig(): CategoryAutoMoveConfig {
        val raw = configPref.get()
        if (raw.isBlank()) return CategoryAutoMoveConfig()
        return runCatching {
            json.decodeFromString<CategoryAutoMoveConfig>(raw)
        }.getOrDefault(CategoryAutoMoveConfig())
    }

    fun saveConfig(config: CategoryAutoMoveConfig) {
        configPref.set(json.encodeToString(config))
    }

    fun applyIfNeeded(
        db: DatabaseHelper,
        manga: Manga?,
    ): LifecycleTransition {
        val mangaId = manga?.id ?: return LifecycleTransition.NONE
        if (!manga.favorite) return LifecycleTransition.NONE
        val config = getConfig()
        if (!config.enabled) return LifecycleTransition.NONE

        val currentCategoryIds =
            db
                .getCategoriesForManga(manga)
                .executeAsBlocking()
                .mapNotNull { it.id }
        val chapters = db.getChapters(manga).executeAsBlocking()
        val decision =
            evaluate(
                config = config,
                seriesStatus = manga.status,
                currentCategoryIds = currentCategoryIds,
                chapters = chapters,
            )
        if (decision.transition == LifecycleTransition.NONE) {
            return LifecycleTransition.NONE
        }

        val updatedMappings =
            decision.targetCategoryIds
                .filter { it > 0 }
                .distinct()
                .map { categoryId ->
                    MangaCategory().apply {
                        manga_id = mangaId
                        category_id = categoryId
                    }
                }
        db.setMangaCategories(updatedMappings, listOf(manga))
        return decision.transition
    }

    companion object {
        const val KEY_AUTO_MOVE_CONFIG = "category_auto_move_config_v1"

        val DefaultJson =
            Json {
                ignoreUnknownKeys = true
                explicitNulls = false
            }

        fun evaluate(
            config: CategoryAutoMoveConfig,
            seriesStatus: Int,
            currentCategoryIds: List<Int>,
            chapters: List<Chapter>,
        ): AutoMoveDecision {
            if (!config.enabled || chapters.isEmpty()) {
                return AutoMoveDecision(currentCategoryIds, LifecycleTransition.NONE)
            }

            val readingId = config.readingCategoryId
            val completedId = config.completedCategoryId
            if (readingId != null &&
                completedId != null &&
                readingId != completedId &&
                readingId in currentCategoryIds &&
                seriesStatus == SManga.COMPLETED &&
                chapters.all { it.read }
            ) {
                val nextIds = replaceCategoryId(currentCategoryIds, fromId = readingId, toId = completedId)
                return AutoMoveDecision(nextIds, LifecycleTransition.READING_TO_COMPLETED)
            }

            val planToReadId = config.planToReadCategoryId
            if (planToReadId != null &&
                readingId != null &&
                planToReadId != readingId &&
                planToReadId in currentCategoryIds &&
                isFirstChapterRead(chapters)
            ) {
                val nextIds = replaceCategoryId(currentCategoryIds, fromId = planToReadId, toId = readingId)
                return AutoMoveDecision(nextIds, LifecycleTransition.PLAN_TO_READ_TO_READING)
            }

            return AutoMoveDecision(currentCategoryIds, LifecycleTransition.NONE)
        }

        fun isFirstChapterRead(chapters: List<Chapter>): Boolean {
            if (chapters.isEmpty()) return false
            val recognized = chapters.filter { it.isRecognizedNumber }
            if (recognized.isNotEmpty()) {
                val hasChapterOne = recognized.any { it.chapter_number == 1f }
                if (hasChapterOne) {
                    return recognized.any { it.chapter_number == 1f && it.read }
                }
                val firstNumber = recognized.minOf { it.chapter_number }
                return recognized.any { it.chapter_number == firstNumber && it.read }
            }
            val firstBySourceOrder = chapters.maxByOrNull { it.source_order } ?: return false
            return firstBySourceOrder.read
        }

        private fun replaceCategoryId(
            categoryIds: List<Int>,
            fromId: Int,
            toId: Int,
        ): List<Int> =
            categoryIds
                .map { if (it == fromId) toId else it }
                .distinct()
    }
}
