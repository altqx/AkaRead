package app.akaread.appwidget.components

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.CircularProgressIndicator
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import app.akaread.R
import app.akaread.appwidget.ContainerModifier
import app.akaread.appwidget.ContinueReadingWidgetEntry
import app.akaread.appwidget.util.stringResource
import app.akaread.ui.main.MainActivity
import app.akaread.ui.reader.ReaderActivity

object ContinueReadingWidgetSizes {
    val COMPACT = DpSize(180.dp, 110.dp)
    val WIDE = DpSize(280.dp, 110.dp)
    val EXPANDED = DpSize(280.dp, 200.dp)
}

@Composable
fun ContinueReadingWidget(
    items: List<Pair<ContinueReadingWidgetEntry, Bitmap?>>?,
    modifier: GlanceModifier = ContainerModifier,
) {
    val context = LocalContext.current
    val size = LocalSize.current
    val fallbackIntent =
        Intent(context, MainActivity::class.java)
            .setAction(MainActivity.SHORTCUT_RECENTS)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

    Column(
        modifier =
            modifier
                .padding(12.dp)
                .clickable(actionStartActivity(fallbackIntent)),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        when {
            items == null -> {
                CircularProgressIndicator(
                    color = ColorProvider(R.color.appwidget_on_secondary_container),
                )
            }
            items.isEmpty() -> {
                Text(
                    text = stringResource(R.string.sys_widget_continue_reading_empty),
                    style =
                        TextStyle(
                            color = ColorProvider(R.color.appwidget_on_secondary_container),
                            fontSize = 13.sp,
                        ),
                )
            }
            else -> {
                val hero = items.first()
                HeroContinueReadingCard(
                    context = context,
                    entry = hero.first,
                    cover = hero.second,
                    compact = size.width < 240.dp,
                )
                if (size.height >= 190.dp && items.size > 1) {
                    Spacer(modifier = GlanceModifier.height(8.dp))
                    items.drop(1).take(2).forEach { (entry, _) ->
                        SecondaryContinueReadingRow(
                            context = context,
                            entry = entry,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroContinueReadingCard(
    context: Context,
    entry: ContinueReadingWidgetEntry,
    cover: Bitmap?,
    compact: Boolean,
) {
    val resumeIntent = resumeReaderIntent(context, entry)
    Row(
        modifier =
            GlanceModifier
                .fillMaxWidth()
                .clickable(actionStartActivity(resumeIntent)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        UpdatesMangaCover(
            modifier = GlanceModifier,
            cover = cover,
            width = if (compact) 48.dp else 56.dp,
            height = if (compact) 72.dp else 84.dp,
        )
        Spacer(modifier = GlanceModifier.width(10.dp))
        Column(
            modifier = GlanceModifier.defaultWeight(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = entry.seriesTitle,
                maxLines = 2,
                style =
                    TextStyle(
                        color = ColorProvider(R.color.appwidget_on_secondary_container),
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                    ),
            )
            Spacer(modifier = GlanceModifier.height(2.dp))
            Text(
                text = entry.chapterName,
                maxLines = 1,
                style =
                    TextStyle(
                        color = ColorProvider(R.color.appwidget_on_secondary_container),
                        fontSize = 12.sp,
                    ),
            )
            if (entry.progressFraction > 0f) {
                Spacer(modifier = GlanceModifier.height(6.dp))
                LinearProgressIndicator(
                    progress = entry.progressFraction,
                    modifier = GlanceModifier.fillMaxWidth().height(4.dp),
                )
            }
            if (!compact) {
                Spacer(modifier = GlanceModifier.height(4.dp))
                val subtitle =
                    if (entry.lastPageRead > 0) {
                        context.getString(R.string.sys_widget_continue_reading_page_progress, entry.currentPageNumber)
                    } else {
                        context.getString(R.string.sys_widget_continue_reading_resume)
                    }
                Text(
                    text = subtitle,
                    maxLines = 1,
                    style =
                        TextStyle(
                            color = ColorProvider(R.color.appwidget_on_secondary_container),
                            fontWeight = FontWeight.Medium,
                            fontSize = 11.sp,
                        ),
                )
            }
        }
    }
}

@Composable
private fun SecondaryContinueReadingRow(
    context: Context,
    entry: ContinueReadingWidgetEntry,
) {
    val resumeIntent = resumeReaderIntent(context, entry)
    Row(
        modifier =
            GlanceModifier
                .fillMaxWidth()
                .padding(vertical = 3.dp)
                .clickable(actionStartActivity(resumeIntent)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "${entry.seriesTitle} · ${entry.chapterName}",
            maxLines = 1,
            style =
                TextStyle(
                    color = ColorProvider(R.color.appwidget_on_secondary_container),
                    fontSize = 12.sp,
                ),
            modifier = GlanceModifier.defaultWeight(),
        )
    }
}

private fun resumeReaderIntent(
    context: Context,
    entry: ContinueReadingWidgetEntry,
): Intent =
    Intent(context, ReaderActivity::class.java).apply {
        putExtra("manga", entry.seriesId)
        putExtra("chapter", entry.chapterId)
        addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
        // Unique category prevents Android PendingIntent coalescing (b/238793260).
        addCategory("continue_${entry.seriesId}_${entry.chapterId}")
    }
