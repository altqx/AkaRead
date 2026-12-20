package eu.kanade.tachiyomi.appwidget

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceModifier
import androidx.glance.ImageProvider
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.background
import androidx.glance.layout.fillMaxSize
import androidx.glance.unit.ColorProvider
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.appwidget.util.appWidgetBackgroundRadius

class UpdatesGridCoverScreenGlanceWidget : UpdatesGridGlanceWidget() {
    override val containerModifier: GlanceModifier =
        GlanceModifier
            .fillMaxSize()
            .background(ImageProvider(R.drawable.appwidget_coverscreen_background))
            .appWidgetBackground()
            .appWidgetBackgroundRadius()

    override val foregroundColor: ColorProvider = ColorProvider(Color.White)
    override val coverWidth: Dp = 48.dp
    override val coverHeight: Dp = 72.dp
    override val maxRows: Int = 2
    override val maxColumns: Int = 2
    override val topPadding: Dp = 0.dp
    override val bottomPadding: Dp = 24.dp
    override val previewSize: DpSize = DpSize(width = 160.dp, height = 160.dp)
}
