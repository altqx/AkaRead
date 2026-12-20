package eu.kanade.tachiyomi.presentation.reader

import android.content.res.Configuration
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.material.icons.outlined.CropFree
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.main.compose.rememberBlurBarsEnabled
import eu.kanade.tachiyomi.util.compose.AppComposeTheme

@Composable
internal fun readerChromeContainerColor(): Color {
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val blurEnabled = rememberBlurBarsEnabled()
    val alpha =
        when {
            blurEnabled && isDark -> 0.78f
            blurEnabled -> 0.84f
            isDark -> 0.92f
            else -> 0.95f
        }
    return MaterialTheme.colorScheme.surface.copy(alpha = alpha)
}

enum class ReaderBottomButtonId(
    val prefValue: String,
    @StringRes val labelRes: Int,
    @DrawableRes val iconRes: Int? = null,
    val defaultIcon: ImageVector? = null,
) {
    ViewChapters("vc", R.string.view_chapters, R.drawable.ic_format_list_numbered_24dp),
    WebView("wb", R.string.open_in_webview, R.drawable.ic_open_in_webview_24dp),
    ReadingMode("rm", R.string.reading_mode, R.drawable.ic_reader_default_24dp),
    Rotation("rot", R.string.rotation, R.drawable.ic_screen_rotation_24dp),
    CropBordersPaged("cbp", R.string.crop_borders_paged, defaultIcon = Icons.Outlined.CropFree),
    CropBordersWebtoon("cbw", R.string.crop_borders_webtoon, defaultIcon = Icons.Outlined.CropFree),
    PageLayout("pl", R.string.page_layout, R.drawable.ic_book_open_variant_24dp),
    ShiftDoublePage("sdp", R.string.shift_double_pages, R.drawable.ic_page_next_outline_24dp),
    DisplayOptions("display_options", R.string.display_options, R.drawable.ic_tune_24dp),
    ;

    fun toUi() = ReaderBottomButtonUi(this)

    companion object {
        val DEFAULT_PREF_VALUES: Set<String> = setOf("vc", "wb", "pl", "cbw")
    }
}

data class ReaderBottomButtonUi(
    val id: ReaderBottomButtonId,
    @StringRes val labelRes: Int = id.labelRes,
    @DrawableRes val iconRes: Int? = id.iconRes,
    val icon: ImageVector? = id.defaultIcon,
    val isActive: Boolean = false,
) {
    companion object {
        fun fromPrefValues(values: Collection<String>): List<ReaderBottomButtonUi> =
            ReaderBottomButtonId.entries
                .filter { it.prefValue in values }
                .map { it.toUi() }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ReaderTopBar(
    title: String,
    subtitle: String?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onTitleClick: () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
) {
    val containerColor = readerChromeContainerColor()
    TopAppBar(
        title = {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clickable { onTitleClick() }
                        .padding(horizontal = 4.dp, vertical = 4.dp),
            ) {
                Text(
                    text = title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.basicMarquee(),
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.basicMarquee(),
                    )
                }
            }
        },
        modifier = modifier,
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.close),
                )
            }
        },
        actions = actions,
        windowInsets =
            WindowInsets.systemBars
                .union(WindowInsets.displayCutout)
                .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
        colors =
            TopAppBarDefaults.topAppBarColors(
                containerColor = containerColor,
                scrolledContainerColor = containerColor,
            ),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ReaderBottomBar(
    buttons: List<ReaderBottomButtonUi>,
    onButtonClick: (ReaderBottomButtonUi) -> Unit,
    modifier: Modifier = Modifier,
    onButtonLongClick: (ReaderBottomButtonUi) -> Unit = {},
    buttonMenu: @Composable (ReaderBottomButtonId) -> Unit = {},
    seekBar: @Composable () -> Unit = {},
) {
    val containerColor = readerChromeContainerColor()
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = containerColor,
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 2.dp,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(
                        WindowInsets.systemBars
                            .union(WindowInsets.displayCutout)
                            .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                    ),
        ) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
            Column(
                modifier = Modifier.padding(top = 4.dp, bottom = 4.dp),
            ) {
                seekBar()
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    buttons.forEach { button ->
                        val description = stringResource(button.labelRes)
                        val iconTint =
                            if (button.isActive) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                LocalContentColor.current
                            }
                        val resolvedIcon =
                            if (
                                button.isActive &&
                                (
                                    button.id == ReaderBottomButtonId.CropBordersPaged ||
                                        button.id == ReaderBottomButtonId.CropBordersWebtoon
                                )
                            ) {
                                Icons.Outlined.Crop
                            } else {
                                button.icon
                            }
                        Box(contentAlignment = Alignment.Center) {
                            Box(
                                modifier =
                                    Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .combinedClickable(
                                            role = Role.Button,
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = ripple(bounded = false, radius = 20.dp),
                                            onClick = { onButtonClick(button) },
                                            onLongClick = { onButtonLongClick(button) },
                                        ),
                                contentAlignment = Alignment.Center,
                            ) {
                                when {
                                    resolvedIcon != null ->
                                        Icon(
                                            imageVector = resolvedIcon,
                                            contentDescription = description,
                                            tint = iconTint,
                                        )
                                    button.iconRes != null ->
                                        Icon(
                                            painter = painterResource(button.iconRes),
                                            contentDescription = description,
                                            tint = iconTint,
                                        )
                                }
                            }
                            buttonMenu(button.id)
                        }
                    }
                }
            }
        }
    }
}

@Preview(name = "Reader chrome bars", showBackground = true)
@Composable
private fun ReaderChromeBarsPreview() {
    AppComposeTheme {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column {
                ReaderTopBar(title = "Chapter 3", subtitle = "Chapter name", onBack = {})
                ReaderBottomBar(
                    buttons =
                        ReaderBottomButtonUi.fromPrefValues(
                            ReaderBottomButtonId.DEFAULT_PREF_VALUES + ReaderBottomButtonId.DisplayOptions.prefValue,
                        ),
                    onButtonClick = {},
                    seekBar = {
                        ReaderSeekBar(
                            progress = 0.35f,
                            onProgressChange = {},
                            currentChapterTitle = "Chapter 3",
                        )
                    },
                )
            }
        }
    }
}

@Preview(name = "Reader chrome bars (Night)", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun ReaderChromeBarsNightPreview() {
    AppComposeTheme {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column {
                ReaderTopBar(title = "Chapter 3", subtitle = "Chapter name", onBack = {})
                ReaderBottomBar(
                    buttons =
                        ReaderBottomButtonUi.fromPrefValues(
                            ReaderBottomButtonId.DEFAULT_PREF_VALUES,
                        ),
                    onButtonClick = {},
                    seekBar = {
                        ReaderSeekBar(progress = 0.35f, onProgressChange = {})
                    },
                )
            }
        }
    }
}
