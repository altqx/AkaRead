package eu.kanade.tachiyomi.presentation.manga

import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.database.models.Manga
import eu.kanade.tachiyomi.presentation.core.components.MangaCover
import eu.kanade.tachiyomi.presentation.core.components.SheetCardGroup
import eu.kanade.tachiyomi.presentation.core.components.SheetDragHandle
import eu.kanade.tachiyomi.presentation.core.components.SheetHeader
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.util.compose.AppComposeTheme
import eu.kanade.tachiyomi.util.manga.DuplicateLibraryManga
import eu.kanade.tachiyomi.util.mapStatus
import eu.kanade.tachiyomi.widget.ComposeBottomSheetDialog

class DuplicateMangaBottomSheet(
    activity: ComponentActivity,
    duplicates: List<DuplicateLibraryManga>,
    canMigrate: Boolean,
    onOpenManga: (DuplicateLibraryManga) -> Unit,
    onAddAnyway: () -> Unit,
    onMigrate: (DuplicateLibraryManga) -> Unit,
) : ComposeBottomSheetDialog(activity) {
    init {
        setContent {
            DuplicateMangaSheetContent(
                duplicates = duplicates,
                canMigrate = canMigrate,
                onOpenManga = { duplicate ->
                    dismiss()
                    onOpenManga(duplicate)
                },
                onAddAnyway = {
                    dismiss()
                    onAddAnyway()
                },
                onMigrate = { duplicate ->
                    if (canMigrate) {
                        dismiss()
                    }
                    onMigrate(duplicate)
                },
                onCancel = ::dismiss,
            )
        }
    }
}

@Composable
fun DuplicateMangaSheetContent(
    duplicates: List<DuplicateLibraryManga>,
    canMigrate: Boolean,
    onOpenManga: (DuplicateLibraryManga) -> Unit,
    onAddAnyway: () -> Unit,
    onMigrate: (DuplicateLibraryManga) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pagerState = rememberPagerState(pageCount = { duplicates.size })
    val selectedDuplicate = duplicates.getOrNull(pagerState.currentPage)

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding(),
    ) {
        SheetDragHandle()
        SheetHeader(
            title = stringResource(R.string.possible_duplicates_title),
            subtitle =
                pluralStringResource(
                    R.plurals.possible_duplicates_summary,
                    duplicates.size,
                    duplicates.size,
                ),
            trailing =
                if (duplicates.size > 1) {
                    {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                        ) {
                            Text(
                                text =
                                    stringResource(
                                        R.string.duplicate_page_indicator,
                                        pagerState.currentPage + 1,
                                        duplicates.size,
                                    ),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                } else {
                    null
                },
        )

        Spacer(modifier = Modifier.height(6.dp))

        if (duplicates.size == 1) {
            SheetCardGroup {
                DuplicateMangaCardBody(
                    duplicate = duplicates.first(),
                    onOpenManga = onOpenManga,
                )
            }
        } else if (duplicates.size > 1) {
            HorizontalPager(
                state = pagerState,
                contentPadding = PaddingValues(horizontal = 16.dp),
                pageSpacing = 12.dp,
                modifier = Modifier.fillMaxWidth(),
            ) { page ->
                val duplicate = duplicates[page]
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    DuplicateMangaCardBody(
                        duplicate = duplicate,
                        onOpenManga = onOpenManga,
                    )
                }
            }
        }

        if (!canMigrate) {
            Text(
                text = stringResource(R.string.must_view_details_before_migration),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
        } else {
            Spacer(modifier = Modifier.height(12.dp))
        }

        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = onAddAnyway,
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth().height(44.dp),
            ) {
                Text(
                    text = stringResource(R.string.action_add_anyway),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            FilledTonalButton(
                onClick = { selectedDuplicate?.let(onMigrate) },
                enabled = selectedDuplicate != null,
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth().height(44.dp),
            ) {
                Text(
                    text = stringResource(R.string.migrate_from_selected),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            OutlinedButton(
                onClick = onCancel,
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth().height(44.dp),
            ) {
                Text(
                    text = stringResource(R.string.cancel),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DuplicateMangaCardBody(
    duplicate: DuplicateLibraryManga,
    onOpenManga: (DuplicateLibraryManga) -> Unit,
) {
    val context = LocalContext.current
    val manga = duplicate.manga
    val statusText = context.mapStatus(manga.status)

    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.Top,
    ) {
        MangaCover(
            model = manga,
            contentDescription = manga.title,
            modifier =
                Modifier
                    .width(84.dp)
                    .height(120.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onOpenManga(duplicate) },
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = manga.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (duplicate.isStubSource) {
                    Icon(
                        imageVector = Icons.Filled.Warning,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(15.dp),
                    )
                }
                Text(
                    text = duplicate.sourceName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                DuplicateMetadataBadge(
                    text =
                        pluralStringResource(
                            R.plurals.chapters_plural,
                            duplicate.chapterCount,
                            duplicate.chapterCount.toString(),
                        ),
                )
                if (duplicate.unreadCount > 0) {
                    DuplicateMetadataBadge(
                        text = stringResource(R.string.duplicate_unread_count, duplicate.unreadCount),
                    )
                }
                DuplicateMetadataBadge(text = statusText)
            }

            Box(modifier = Modifier.fillMaxWidth()) {
                TextButton(
                    onClick = { onOpenManga(duplicate) },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier.height(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.open_in_library),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun DuplicateMetadataBadge(text: String) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

private fun fakeDuplicates(): List<DuplicateLibraryManga> =
    listOf(
        DuplicateLibraryManga(
            manga =
                Manga.create("/1", "Example Series", 1L).apply {
                    id = 10L
                    favorite = true
                    status = SManga.ONGOING
                },
            sourceName = "Source One",
            chapterCount = 42,
            unreadCount = 5,
        ),
        DuplicateLibraryManga(
            manga =
                Manga.create("/2", "Example Series", 2L).apply {
                    id = 11L
                    favorite = true
                    status = SManga.COMPLETED
                },
            sourceName = "Source Two",
            chapterCount = 58,
            unreadCount = 0,
            isStubSource = true,
        ),
    )

@Preview(name = "DuplicateMangaSheet", showBackground = true)
@Composable
private fun DuplicateMangaSheetPreview() {
    AppComposeTheme {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            DuplicateMangaSheetContent(
                duplicates = fakeDuplicates(),
                canMigrate = true,
                onOpenManga = {},
                onAddAnyway = {},
                onMigrate = {},
                onCancel = {},
            )
        }
    }
}

@Preview(name = "DuplicateMangaSheet (Night)", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun DuplicateMangaSheetNightPreview() {
    AppComposeTheme {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            DuplicateMangaSheetContent(
                duplicates = fakeDuplicates().take(1),
                canMigrate = false,
                onOpenManga = {},
                onAddAnyway = {},
                onMigrate = {},
                onCancel = {},
            )
        }
    }
}
