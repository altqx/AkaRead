package eu.kanade.tachiyomi.presentation.reader

import android.content.res.Configuration
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.CropFree
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.util.compose.AppComposeTheme

@Composable
internal fun readerChromeContainerColor(): Color {
    val alpha = if (isSystemInDarkTheme()) 0.92f else 0.95f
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
) {
    companion object {
        fun fromPrefValues(values: Collection<String>): List<ReaderBottomButtonUi> =
            ReaderBottomButtonId.entries
                .filter { it.prefValue in values }
                .map { it.toUi() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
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
                        .clickable { onTitleClick() }
                        .padding(horizontal = 4.dp),
            ) {
                Text(
                    text = title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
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
        colors =
            TopAppBarDefaults.topAppBarColors(
                containerColor = containerColor,
                scrolledContainerColor = containerColor,
            ),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderBottomBar(
    buttons: List<ReaderBottomButtonUi>,
    onButtonClick: (ReaderBottomButtonUi) -> Unit,
    modifier: Modifier = Modifier,
    seekBar: @Composable () -> Unit = {},
) {
    val containerColor = readerChromeContainerColor()
    BottomAppBar(
        modifier = modifier,
        containerColor = containerColor,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            seekBar()
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                buttons.forEach { button ->
                    IconButton(onClick = { onButtonClick(button) }) {
                        val description = stringResource(button.labelRes)
                        when {
                            button.icon != null -> Icon(button.icon, contentDescription = description)
                            button.iconRes != null ->
                                Icon(
                                    painterResource(button.iconRes),
                                    contentDescription = description,
                                )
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
