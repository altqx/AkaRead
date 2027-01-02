package app.akaread.appwidget

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget

open class UpdatesGridCoverScreenGlanceReceiver : UpdatesGridGlanceReceiver() {
    override val glanceAppWidget: GlanceAppWidget
        get() = UpdatesGridCoverScreenGlanceWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        UpdatesGridWidgetWorker.enqueue(context)
    }
}
