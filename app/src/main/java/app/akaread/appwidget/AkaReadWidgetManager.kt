package app.akaread.appwidget

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.setWidgetPreviews
import eu.kanade.tachiyomi.appwidget.UpdatesGridCoverScreenGlanceReceiver as ManifestUpdatesGridCoverScreenGlanceReceiver
import eu.kanade.tachiyomi.appwidget.UpdatesGridGlanceReceiver as ManifestUpdatesGridGlanceReceiver
import kotlinx.coroutines.CancellationException
import timber.log.Timber

class AkaReadWidgetManager {
    @SuppressLint("CheckResult")
    suspend fun Context.init() {
        val manager = GlanceAppWidgetManager(this)
        if (manager.getGlanceIds(UpdatesGridGlanceWidget::class.java).isNotEmpty()) {
            UpdatesGridGlanceWidget().loadData()
        }
        if (manager.getGlanceIds(UpdatesGridCoverScreenGlanceWidget::class.java).isNotEmpty()) {
            UpdatesGridCoverScreenGlanceWidget().loadData()
        }
        if (manager.getGlanceIds(ContinueReadingGlanceWidget::class.java).isNotEmpty()) {
            ContinueReadingGlanceWidget().loadData()
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            try {
                manager.setWidgetPreviews<ManifestUpdatesGridGlanceReceiver>()
                manager.setWidgetPreviews<ManifestUpdatesGridCoverScreenGlanceReceiver>()
                manager.setWidgetPreviews<ContinueReadingGlanceReceiver>()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // OEM launchers and Glance widget-preview registration can fail non-fatally on API 35+.
                Timber.e(e, "Failed to set widget previews")
            }
        }
    }
}
