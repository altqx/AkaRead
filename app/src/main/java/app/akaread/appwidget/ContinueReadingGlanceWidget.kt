package app.akaread.appwidget

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.core.graphics.drawable.toBitmap
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.PreviewSizeMode
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.appwidget.updateAll
import androidx.glance.currentState
import app.akaread.R
import app.akaread.appwidget.components.ContinueReadingWidget
import app.akaread.appwidget.components.ContinueReadingWidgetSizes
import app.akaread.appwidget.components.LockedWidget
import app.akaread.data.database.DatabaseHelper
import app.akaread.data.preference.PreferencesHelper
import app.akaread.di.fromAppGraph
import app.akaread.ui.recents.UpNextQueueBuilder
import app.akaread.util.system.dpToPx
import coil3.asDrawable
import coil3.imageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.transformations
import coil3.size.Precision
import coil3.size.Scale
import coil3.transform.RoundedCornersTransformation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

class ContinueReadingGlanceWidget : GlanceAppWidget() {
    private val app: Application by fromAppGraph { it.application }
    private val db: DatabaseHelper by fromAppGraph { it.databaseHelper }
    private val preferences: PreferencesHelper by fromAppGraph { it.preferencesHelper }

    override val sizeMode: SizeMode =
        SizeMode.Responsive(
            setOf(
                ContinueReadingWidgetSizes.COMPACT,
                ContinueReadingWidgetSizes.WIDE,
                ContinueReadingWidgetSizes.EXPANDED,
            ),
        )

    override val previewSizeMode: PreviewSizeMode =
        SizeMode.Responsive(setOf(ContinueReadingWidgetSizes.WIDE))

    override suspend fun provideGlance(
        context: Context,
        id: GlanceId,
    ) {
        provideContent {
            if (preferences.useBiometrics().get()) {
                LockedWidget()
            } else {
                val rawSnapshot = currentState(SnapshotKey)
                val items by produceState<List<Pair<ContinueReadingWidgetEntry, Bitmap?>>?>(null, rawSnapshot) {
                    val entries = ContinueReadingSnapshotCodec.decode(rawSnapshot)
                    value = loadCovers(entries)
                }
                ContinueReadingWidget(items = items)
            }
        }
    }

    override suspend fun providePreview(
        context: Context,
        widgetCategory: Int,
    ) {
        val useLock = preferences.useBiometrics().get()
        val items =
            if (useLock) {
                null
            } else {
                val upNext = UpNextQueueBuilder.loadFromDatabase(db, maxItems = ContinueReadingSnapshotCodec.MAX_ITEMS)
                val entries = ContinueReadingSnapshotCodec.fromUpNextEntries(upNext)
                loadCovers(entries)
            }
        provideContent {
            if (useLock) {
                LockedWidget()
            } else {
                ContinueReadingWidget(items = items)
            }
        }
    }

    suspend fun loadData() =
        withContext(Dispatchers.IO) {
            if (preferences.useBiometrics().get()) {
                updateAll(app)
                return@withContext
            }
            val manager = GlanceAppWidgetManager(app)
            val ids = manager.getGlanceIds(ContinueReadingGlanceWidget::class.java)
            if (ids.isEmpty()) return@withContext

            val upNext = UpNextQueueBuilder.loadFromDatabase(db, maxItems = ContinueReadingSnapshotCodec.MAX_ITEMS)
            val entries = ContinueReadingSnapshotCodec.fromUpNextEntries(upNext)
            val encoded = ContinueReadingSnapshotCodec.encode(entries)

            withContext(NonCancellable) {
                ids.forEach { id ->
                    updateAppWidgetState(app, id) { prefs -> prefs[SnapshotKey] = encoded }
                    update(app, id)
                }
            }
        }

    private suspend fun loadCovers(
        entries: List<ContinueReadingWidgetEntry>,
    ): List<Pair<ContinueReadingWidgetEntry, Bitmap?>> {
        val widthPx = 56.dpToPx
        val heightPx = 84.dpToPx
        val maxCovers = ContinueReadingSnapshotCodec.maxCoversForMemoryBudget(widthPx, heightPx)
        val roundPx = app.resources.getDimension(R.dimen.appwidget_inner_radius)
        return entries.mapIndexed { index, entry ->
            val bitmap =
                if (index < maxCovers) {
                    val request =
                        ImageRequest
                            .Builder(app)
                            .data(entry.toCoverManga())
                            .memoryCachePolicy(CachePolicy.DISABLED)
                            .precision(Precision.EXACT)
                            .size(widthPx, heightPx)
                            .scale(Scale.FILL)
                            .let {
                                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                                    it.transformations(RoundedCornersTransformation(roundPx))
                                } else {
                                    it
                                }
                            }.build()
                    app.imageLoader
                        .execute(request)
                        .image
                        ?.asDrawable(app.resources)
                        ?.toBitmap()
                } else {
                    null
                }
            entry to bitmap
        }
    }

    companion object {
        private val SnapshotKey = stringPreferencesKey("continue_reading_snapshot")
    }
}
