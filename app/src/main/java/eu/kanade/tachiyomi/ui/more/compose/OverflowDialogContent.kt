package eu.kanade.tachiyomi.ui.more.compose

import android.content.res.ColorStateList
import android.view.ViewGroup
import android.widget.ImageView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.ColorUtils
import androidx.vectordrawable.graphics.drawable.AnimatedVectorDrawableCompat
import eu.kanade.tachiyomi.BuildConfig
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.data.preference.toggle
import eu.kanade.tachiyomi.util.system.getResourceColor

@Composable
fun OverflowDialogContent(
    preferences: PreferencesHelper,
    onSettingsClick: () -> Unit,
    onStatsClick: () -> Unit,
    onAboutClick: () -> Unit,
    onHelpClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val tintColor =
        remember(context) {
            Color(
                ColorUtils.blendARGB(
                    context.getResourceColor(R.attr.background),
                    context.getResourceColor(R.attr.colorPrimary),
                    0.075f,
                ),
            )
        }
    val incognito by remember(preferences) {
        preferences.incognitoMode().asFlow()
    }.collectAsState(initial = preferences.incognitoMode().get())
    var iconToken by remember { mutableIntStateOf(0) }
    var appliedIconToken by remember { mutableIntStateOf(0) }
    val version = if (BuildConfig.DEBUG) "r" + BuildConfig.COMMIT_COUNT else "v" + BuildConfig.VERSION_NAME

    Column(
        modifier =
            modifier
                .clip(RoundedCornerShape(12.dp))
                .background(tintColor)
                .defaultMinSize(minWidth = 250.dp)
                .padding(vertical = 6.dp),
    ) {
        OverflowMenuItem(
            title =
                stringResource(
                    if (incognito) R.string.turn_off_ else R.string.turn_on_,
                    stringResource(R.string.incognito_mode),
                ),
            subtitle = stringResource(R.string.pauses_reading_history),
            onClick = {
                preferences.incognitoMode().toggle()
                iconToken++
            },
        ) {
            AndroidView(
                factory = { factoryContext ->
                    ImageView(factoryContext).apply {
                        imageTintList =
                            ColorStateList.valueOf(factoryContext.getResourceColor(R.attr.colorOnBackground))
                        setImageResource(
                            if (preferences.incognitoMode().get()) {
                                R.drawable.ic_incognito_24dp
                            } else {
                                R.drawable.ic_glasses_24dp
                            },
                        )
                        layoutParams =
                            ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.WRAP_CONTENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT,
                            )
                    }
                },
                update = { imageView ->
                    if (appliedIconToken != iconToken) {
                        appliedIconToken = iconToken
                        val drawable =
                            AnimatedVectorDrawableCompat.create(
                                imageView.context,
                                if (incognito) {
                                    R.drawable.anim_read_to_incog
                                } else {
                                    R.drawable.anim_incog_to_read
                                },
                            )
                        imageView.setImageDrawable(drawable)
                        (drawable as? AnimatedVectorDrawableCompat)?.start()
                    }
                },
                modifier = Modifier.size(24.dp),
            )
        }
        HorizontalDivider(color = colorResource(R.color.divider))
        OverflowMenuItem(
            title = stringResource(R.string.settings),
            iconRes = R.drawable.ic_outline_settings_24dp,
            onClick = onSettingsClick,
        )
        OverflowMenuItem(
            title = stringResource(R.string.stats),
            iconRes = R.drawable.ic_query_stats_24dp,
            onClick = onStatsClick,
        )
        OverflowMenuItem(
            title = stringResource(R.string.about),
            subtitle = version,
            iconRes = R.drawable.ic_info_outline_24dp,
            onClick = onAboutClick,
        )
        OverflowMenuItem(
            title = stringResource(R.string.help),
            iconRes = R.drawable.ic_help_outline_24dp,
            onClick = onHelpClick,
        )
    }
}

@Composable
private fun OverflowMenuItem(
    title: String,
    subtitle: String? = null,
    iconRes: Int? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: @Composable (() -> Unit)? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable { onClick() }
                .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        if (icon != null) {
            icon()
        } else if (iconRes != null) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(24.dp),
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
