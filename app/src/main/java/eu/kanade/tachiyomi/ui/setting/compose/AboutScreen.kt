package eu.kanade.tachiyomi.ui.setting.compose

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.updater.GITHUB_URL

@Composable
fun AboutScreen(
    versionSummary: String,
    buildTimeSummary: String,
    showCheckForUpdates: Boolean,
    onWhatsNewClick: () -> Unit,
    onCheckForUpdatesClick: () -> Unit,
    onVersionClick: () -> Unit,
    onHelpTranslateClick: () -> Unit,
    onHelpfulTranslationLinksClick: () -> Unit,
    onOssLicensesClick: () -> Unit,
    onLinkClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {
        item(key = "pref_whats_new") {
            ClickPreferenceRow(
                title = stringResource(R.string.whats_new_this_release),
                onClick = onWhatsNewClick,
            )
        }
        if (showCheckForUpdates) {
            item(key = "pref_check_for_updates") {
                ClickPreferenceRow(
                    title = stringResource(R.string.check_for_updates),
                    onClick = onCheckForUpdatesClick,
                )
            }
        }
        item(key = "pref_version") {
            TextPreferenceRow(
                title = stringResource(R.string.version),
                value = versionSummary,
                onClick = onVersionClick,
            )
        }
        item(key = "pref_build_time") {
            TextPreferenceRow(
                title = stringResource(R.string.build_time),
                value = buildTimeSummary,
            )
        }
        item(key = "pref_about_help_translate") {
            ClickPreferenceRow(
                title = stringResource(R.string.help_translate),
                onClick = onHelpTranslateClick,
            )
        }
        item(key = "pref_about_helpful_translation_links") {
            ClickPreferenceRow(
                title = stringResource(R.string.helpful_translation_links),
                onClick = onHelpfulTranslationLinksClick,
            )
        }
        item(key = "pref_oss") {
            ClickPreferenceRow(
                title = stringResource(R.string.open_source_licenses),
                onClick = onOssLicensesClick,
            )
        }
        item(key = "pref_about_links") {
            AboutLinksRow(onLinkClick = onLinkClick)
        }
    }
}

private data class AboutLink(
    @DrawableRes val iconRes: Int,
    val description: String,
    val url: String,
)

@Composable
private fun AboutLinksRow(
    onLinkClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val links =
        listOf(
            AboutLink(
                R.drawable.ic_open_in_webview_24dp,
                stringResource(R.string.website),
                "https://mihon.app",
            ),
            AboutLink(
                R.drawable.ic_discord_24dp,
                stringResource(R.string.discord),
                "https://discord.gg/mihon",
            ),
            AboutLink(R.drawable.ic_x_24dp, "X", "https://x.com/mihonapp"),
            AboutLink(R.drawable.ic_facebook_24dp, "Facebook", "https://facebook.com/mihonapp"),
            AboutLink(
                R.drawable.ic_reddit_24dp,
                "Reddit",
                "https://www.reddit.com/r/mihonapp",
            ),
            AboutLink(R.drawable.ic_github_24dp, "GitHub", GITHUB_URL),
            AboutLink(R.drawable.ic_mihon, "Mihon", "https://github.com/mihonapp"),
        )

    FlowRow(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
    ) {
        links.forEach { link ->
            AboutLinkButton(
                link = link,
                onClick = { onLinkClick(link.url) },
            )
        }
    }
}

@Composable
private fun AboutLinkButton(
    link: AboutLink,
    onClick: () -> Unit,
) {
    val tooltipState = rememberTooltipState()
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = {
            PlainTooltip { Text(link.description) }
        },
        state = tooltipState,
    ) {
        IconButton(
            onClick = onClick,
            modifier = Modifier.size(56.dp),
        ) {
            Icon(
                painter = painterResource(link.iconRes),
                contentDescription = link.description,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}
