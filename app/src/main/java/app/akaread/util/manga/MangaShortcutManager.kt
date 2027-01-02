package app.akaread.util.manga

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Icon
import coil3.asDrawable
import coil3.imageLoader
import coil3.request.ImageRequest
import app.akaread.R
import app.akaread.appwidget.AkaReadWidgetManager
import app.akaread.data.cache.CoverCache
import app.akaread.data.database.DatabaseHelper
import app.akaread.data.database.models.Manga
import app.akaread.data.preference.PreferencesHelper
import app.akaread.di.AppGraph
import eu.kanade.tachiyomi.source.Source
import app.akaread.source.SourceManager
import app.akaread.source.icon
import app.akaread.ui.main.MainActivity
import app.akaread.ui.main.SearchActivity
import app.akaread.ui.recents.RecentsPresenter
import app.akaread.ui.source.browse.BrowseSourceController
import app.akaread.util.system.launchIO
import kotlinx.coroutines.Job
import timber.log.Timber
import kotlin.math.min

class MangaShortcutManager(
    val preferences: PreferencesHelper = AppGraph.get().preferencesHelper,
    val db: DatabaseHelper = AppGraph.get().databaseHelper,
    val coverCache: CoverCache = AppGraph.get().coverCache,
    val sourceManager: SourceManager = AppGraph.get().sourceManager,
) {
    private var updateShortcutsJob: Job? = null

    fun updateShortcuts(activityContext: Context) {
        val context = activityContext.applicationContext
        updateShortcutsJob?.cancel()
        updateShortcutsJob =
            launchIO {
                with(AkaReadWidgetManager()) { context.init() }
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N_MR1) {
                    val shortcutManager = context.getSystemService(ShortcutManager::class.java) ?: return@launchIO
                    if (!preferences.showSeriesInShortcuts() && !preferences.showSourcesInShortcuts()) {
                        shortcutManager.removeAllDynamicShortcuts()
                        return@launchIO
                    }
                    // Android counts static manifest shortcuts toward maxShortcutCountPerActivity.
                    val maxDynamicShortcuts =
                        (shortcutManager.maxShortcutCountPerActivity - shortcutManager.manifestShortcuts.size)
                            .coerceAtLeast(0)
                    if (maxDynamicShortcuts == 0) {
                        shortcutManager.removeAllDynamicShortcuts()
                        return@launchIO
                    }

                    val recentManga =
                        if (preferences.showSeriesInShortcuts()) {
                            RecentsPresenter.getRecentManga()
                        } else {
                            emptyList()
                        }
                    val recentSources =
                        if (preferences.showSourcesInShortcuts()) {
                            preferences.lastUsedSources().get().mapNotNull {
                                val splitS = it.split(":")
                                val id = splitS.getOrNull(0)?.toLongOrNull() ?: return@mapNotNull null
                                val timestamp = splitS.getOrNull(1)?.toLongOrNull() ?: return@mapNotNull null
                                sourceManager.getOrStub(id) to timestamp
                            }
                        } else {
                            emptyList()
                        }
                    val recents =
                        (recentManga.take(maxDynamicShortcuts) + recentSources)
                            .sortedByDescending { it.second }
                            .map { it.first }
                            .take(maxDynamicShortcuts)

                    val shortcuts =
                        recents.mapNotNull { item ->
                            when (item) {
                                is Manga -> {
                                    val request = ImageRequest.Builder(context).data(item).build()
                                    val bitmap =
                                        (
                                            context
                                                .imageLoader
                                                .execute(request)
                                                .image
                                                ?.asDrawable(context.resources) as? BitmapDrawable
                                        )?.bitmap

                                    ShortcutInfo
                                        .Builder(
                                            context,
                                            "Manga-${item.id?.toString() ?: item.title}",
                                        ).setShortLabel(
                                            item.title.takeUnless { it.isBlank() }
                                                ?: context.getString(R.string.manga),
                                        ).setLongLabel(
                                            item.title.takeUnless { it.isBlank() }
                                                ?: context.getString(R.string.manga),
                                        ).setIcon(
                                            if (bitmap != null) {
                                                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                                                    Icon.createWithAdaptiveBitmap(bitmap.toSquare())
                                                } else {
                                                    Icon.createWithBitmap(bitmap)
                                                }
                                            } else {
                                                Icon.createWithResource(context, R.drawable.ic_book_24dp)
                                            },
                                        ).setIntent(
                                            SearchActivity
                                                .openMangaIntent(context, item.id, true)
                                                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                                        ).build()
                                }
                                is Source -> {
                                    val bitmap = (item.icon() as? BitmapDrawable)?.bitmap

                                    ShortcutInfo
                                        .Builder(context, "Source-${item.id}")
                                        .setShortLabel(item.name)
                                        .setLongLabel(item.name)
                                        .setIcon(
                                            if (bitmap != null) {
                                                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                                                    Icon.createWithAdaptiveBitmap(bitmap.toSquare())
                                                } else {
                                                    Icon.createWithBitmap(bitmap)
                                                }
                                            } else {
                                                Icon.createWithResource(
                                                    context,
                                                    R.drawable.sc_extensions_48dp,
                                                )
                                            },
                                        ).setIntent(
                                            Intent(
                                                context,
                                                SearchActivity::class.java,
                                            ).setAction(MainActivity.SHORTCUT_SOURCE)
                                                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                                                .putExtra(BrowseSourceController.SOURCE_ID_KEY, item.id),
                                        ).build()
                                }
                                else -> {
                                    null
                                }
                            }
                        }
                    Timber.d("Shortcuts: ${shortcuts.joinToString(", ") { it.longLabel ?: "n/a" }}")
                    try {
                        shortcutManager.dynamicShortcuts = shortcuts
                    } catch (e: IllegalArgumentException) {
                        Timber.e(e, "Failed to update dynamic shortcuts")
                    } catch (e: IllegalStateException) {
                        Timber.e(e, "Failed to update dynamic shortcuts")
                    }
                }
            }
    }

    private fun Bitmap.toSquare(): Bitmap? {
        val side = min(width, height)

        val xOffset = (width - side) / 2
        // Slight offset for the y, since a lil bit under the top is usually the focus of covers
        val yOffset = ((height - side) / 2 * 0.25).toInt()

        return Bitmap.createBitmap(this, xOffset, yOffset, side, side)
    }
}
