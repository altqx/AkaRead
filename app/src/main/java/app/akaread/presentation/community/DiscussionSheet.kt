package app.akaread.presentation.community

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.akaread.R
import app.akaread.data.community.ChapterDiscussionLink
import app.akaread.data.community.DiscussionProvider
import app.akaread.presentation.core.components.SheetCardDivider
import app.akaread.presentation.core.components.SheetCardGroup
import app.akaread.presentation.core.components.SheetDragHandle
import app.akaread.presentation.core.components.SheetHeader
import app.akaread.widget.ComposeBottomSheetDialog

data class DiscussionSheetState(
    val visible: Boolean = false,
    val title: String = "",
    val subtitle: String? = null,
    val loading: Boolean = false,
    val links: List<ChapterDiscussionLink> = emptyList(),
)

@Composable
fun DiscussionSheetContent(
    title: String,
    subtitle: String?,
    loading: Boolean,
    links: List<ChapterDiscussionLink>,
    onLinkClick: (ChapterDiscussionLink) -> Unit,
    showDragHandle: Boolean = true,
) {
    val maxListHeight = (LocalConfiguration.current.screenHeightDp * 0.55f).dp.coerceAtLeast(220.dp)

    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 20.dp),
    ) {
        if (showDragHandle) {
            SheetDragHandle()
        }
        SheetHeader(
            title = title,
            subtitle = subtitle?.trim()?.takeIf { it.isNotEmpty() },
        )
        Spacer(modifier = Modifier.height(6.dp))

        when {
            loading -> {
                SheetCardGroup {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 22.dp),
                    ) {
                        CircularProgressIndicator(
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(22.dp),
                        )
                        Text(
                            text = stringResource(R.string.discussions_loading),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            links.isEmpty() -> {
                SheetCardGroup {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 24.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Forum,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(26.dp),
                        )
                        Text(
                            text = stringResource(R.string.discussions_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            else -> {
                SheetCardGroup(modifier = Modifier.heightIn(max = maxListHeight)) {
                    Column(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(vertical = 6.dp),
                    ) {
                        links.forEachIndexed { index, link ->
                            if (index > 0) {
                                SheetCardDivider()
                            }
                            DiscussionLinkRow(
                                link = link,
                                onClick = { onLinkClick(link) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiscussionLinkRow(
    link: ChapterDiscussionLink,
    onClick: () -> Unit,
) {
    val style = providerBadgeStyle(link.provider)
    val displayTitle = cleanDiscussionTitle(link)
    val replyLabel =
        link.replyCount?.takeIf { it > 0 }?.let {
            pluralStringResource(R.plurals.discussion_replies_count, it, it)
        }
    val metaLine =
        buildString {
            append(stringResource(style.labelRes))
            when {
                replyLabel != null -> {
                    append(" · ")
                    append(replyLabel)
                }
                link.isExternalSearch -> {
                    append(" · ")
                    append(stringResource(R.string.discussions_search_label))
                }
            }
        }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 2.dp)
                .clip(RoundedCornerShape(14.dp))
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 10.dp, vertical = 10.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(style.containerColor),
        ) {
            Text(
                text = style.monogram,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = style.contentColor,
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = displayTitle,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = metaLine,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Icon(
            imageVector = if (link.isExternalSearch) Icons.Rounded.Search else Icons.AutoMirrored.Rounded.OpenInNew,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
    }
}

private data class ProviderBadgeStyle(
    val monogram: String,
    val labelRes: Int,
    val containerColor: Color,
    val contentColor: Color,
)

private fun providerBadgeStyle(provider: DiscussionProvider): ProviderBadgeStyle =
    when (provider) {
        DiscussionProvider.MANGADEX ->
            ProviderBadgeStyle(
                monogram = "MD",
                labelRes = R.string.discussion_provider_mangadex,
                containerColor = Color(0x28FF6740),
                contentColor = Color(0xFFFF6740),
            )
        DiscussionProvider.ANILIST ->
            ProviderBadgeStyle(
                monogram = "AL",
                labelRes = R.string.discussion_provider_anilist,
                containerColor = Color(0x2802A9FF),
                contentColor = Color(0xFF02A9FF),
            )
        DiscussionProvider.MYANIMELIST ->
            ProviderBadgeStyle(
                monogram = "MAL",
                labelRes = R.string.discussion_provider_mal,
                containerColor = Color(0x282E51A2),
                contentColor = Color(0xFF5C85E6),
            )
        DiscussionProvider.REDDIT ->
            ProviderBadgeStyle(
                monogram = "r/",
                labelRes = R.string.discussion_provider_reddit,
                containerColor = Color(0x28FF4500),
                contentColor = Color(0xFFFF5722),
            )
    }

private fun cleanDiscussionTitle(link: ChapterDiscussionLink): String {
    val trimmed = link.title.trim()
    return trimmed
        .removePrefix("MangaDex Forum — ")
        .removePrefix("MyAnimeList Forum — ")
        .removePrefix("r/manga ")
        .trim()
        .ifEmpty { trimmed }
}

class DiscussionBottomSheetDialog(
    activity: ComponentActivity,
    private val title: String,
    private val subtitle: String?,
    private val onLinkClick: (ChapterDiscussionLink) -> Unit,
) : ComposeBottomSheetDialog(activity) {
    private var loading by mutableStateOf(true)
    private var links by mutableStateOf<List<ChapterDiscussionLink>>(emptyList())

    init {
        setContent {
            DiscussionSheetContent(
                title = title,
                subtitle = subtitle,
                loading = loading,
                links = links,
                onLinkClick = { link ->
                    dismiss()
                    onLinkClick(link)
                },
            )
        }
    }

    fun updateResults(results: List<ChapterDiscussionLink>) {
        loading = false
        links = results
    }
}
