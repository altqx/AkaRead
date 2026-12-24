package app.akaread.ui.setting.search

import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import androidx.appcompat.widget.SearchView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.akaread.R
import app.akaread.presentation.browse.rememberShellScrollConnection
import app.akaread.presentation.browse.scrollOffsetFromTopPx
import app.akaread.ui.base.controller.BaseController
import app.akaread.ui.base.controller.compose.ComposeViewBinding
import app.akaread.ui.base.controller.compose.createComposeViewBinding
import app.akaread.ui.base.controller.compose.setOwnersFrom
import app.akaread.ui.main.SearchControllerInterface
import app.akaread.ui.main.compose.mainShellState
import app.akaread.ui.main.compose.recordAppBarScrollProgress
import app.akaread.ui.main.compose.recordBottomBarHiddenProgress
import app.akaread.ui.main.compose.rememberShellContentPadding
import app.akaread.ui.setting.SettingsAppearanceController
import app.akaread.ui.setting.SettingsBackupController
import app.akaread.ui.setting.SettingsController
import app.akaread.ui.setting.SettingsDownloadController
import app.akaread.ui.setting.SettingsMainController
import app.akaread.ui.setting.SettingsReaderController
import app.akaread.ui.setting.SettingsSecurityController
import app.akaread.ui.setting.compose.CategoryHeader
import app.akaread.ui.setting.compose.expressiveSegmentedColors
import app.akaread.ui.setting.compose.rememberSettingsSurfacePalette
import app.akaread.util.compose.AppComposeTheme
import app.akaread.util.view.activityBinding
import app.akaread.util.view.withFadeTransaction
import kotlin.reflect.KClass
import kotlin.reflect.full.createInstance

data class SettingsSearchGroup(
    val category: String,
    val items: List<SettingsSearchHelper.SettingsSearchResult>,
)

fun extractTopLevelSearchCategory(breadcrumb: String): String {
    val ltr = breadcrumb.substringBefore(" > ").trim()
    val rtl = breadcrumb.substringAfterLast(" < ").trim()
    return when {
        breadcrumb.contains(" > ") -> ltr
        breadcrumb.contains(" < ") -> rtl
        else -> breadcrumb.trim()
    }
}

fun groupSearchResultsByCategory(
    results: List<SettingsSearchHelper.SettingsSearchResult>,
): List<SettingsSearchGroup> =
    results
        .groupBy { extractTopLevelSearchCategory(it.breadcrumb) }
        .entries
        .map { (category, items) -> SettingsSearchGroup(category = category, items = items) }

class SettingsSearchController :
    BaseController<ComposeViewBinding>(),
    SearchControllerInterface {
    private var searchView: SearchView? = null
    var query: String = ""
    private var activeQuery by mutableStateOf("")
    private var results by mutableStateOf<List<SettingsSearchHelper.SettingsSearchResult>>(emptyList())

    init {
        setHasOptionsMenu(true)
    }

    override fun createBinding(inflater: LayoutInflater) = createComposeViewBinding(inflater.context)

    override fun getTitle(): String = query

    override fun onCreateOptionsMenu(
        menu: Menu,
        inflater: MenuInflater,
    ) {
        inflater.inflate(R.menu.settings_main, menu)

        val searchItem = activityBinding?.searchToolbar?.searchItem
        searchView = activityBinding?.searchToolbar?.searchView

        activityBinding?.searchToolbar?.setQueryHint(applicationContext?.getString(R.string.search_settings), false)

        searchItem?.expandActionView()
        updateResults(null)

        searchView?.setOnQueryTextListener(
            object : SearchView.OnQueryTextListener {
                override fun onQueryTextSubmit(query: String?): Boolean {
                    updateResults(query)
                    return false
                }

                override fun onQueryTextChange(newText: String?): Boolean {
                    if (!newText.isNullOrBlank()) {
                        query = newText
                    }
                    updateResults(newText)
                    return false
                }
            },
        )

        searchView?.setQuery(query, true)
    }

    override fun onActionViewCollapse(item: MenuItem?) {
        if (isAttached) {
            router.popController(this)
        }
    }

    override fun onViewCreated(view: View) {
        super.onViewCreated(view)
        binding.setOwnersFrom(activity ?: binding.composeView.context)
        SettingsSearchHelper.initPreferenceSearchResultCollection(view.context)
        binding.composeView.setContent {
            AppComposeTheme {
                val shellState = mainShellState
                val palette = rememberSettingsSurfacePalette()
                val listState = rememberLazyListState()
                val scrollConnection =
                    rememberShellScrollConnection(
                        getAppBarProgress = { shellState?.appBarScrollProgress ?: 0f },
                        setAppBarProgress = ::recordAppBarScrollProgress,
                        getBottomBarProgress = { shellState?.bottomBarHiddenProgress ?: 0f },
                        setBottomBarProgress = ::recordBottomBarHiddenProgress,
                        appBarRangePxProvider = { shellState?.actualAppBarHeightPx?.toFloat() ?: 0f },
                        twoStageAppBarProvider = { shellState?.hasMorphingHeader == true },
                        scrollOffsetFromTopPx = { listState.scrollOffsetFromTopPx() },
                    )
                val layoutDirection = LocalLayoutDirection.current
                val shellPadding =
                    rememberShellContentPadding(
                        shellState = shellState,
                        includeTop = true,
                        includeBottom = true,
                    )
                val imeBottom = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
                val contentPadding =
                    PaddingValues(
                        start = shellPadding.calculateStartPadding(layoutDirection),
                        top = shellPadding.calculateTopPadding() + 8.dp,
                        end = shellPadding.calculateEndPadding(layoutDirection),
                        bottom = maxOf(shellPadding.calculateBottomPadding(), imeBottom) + 16.dp,
                    )
                Surface(
                    modifier = Modifier.fillMaxSize().nestedScroll(scrollConnection),
                    color = palette.canvas,
                ) {
                    SettingsSearchScreen(
                        results = results,
                        query = activeQuery,
                        contentPadding = contentPadding,
                        listState = listState,
                        onResultClick = ::onResultClick,
                        onQuickCategoryClick = ::onQuickCategoryClick,
                    )
                }
            }
        }
    }

    override fun onDestroyView(view: View) {
        searchView = null
        super.onDestroyView(view)
    }

    private fun updateResults(newQuery: String?) {
        activeQuery = newQuery.orEmpty()
        results =
            if (!newQuery.isNullOrBlank()) {
                SettingsSearchHelper.getFilteredResults(newQuery)
            } else {
                emptyList()
            }
    }

    private fun onResultClick(result: SettingsSearchHelper.SettingsSearchResult) {
        // Conductor rejects pushing a reused controller instance across backstack entries.
        val ctrl = result.searchControllerClass.createInstance()
        ctrl.preferenceKey = result.key
        onTitleClick(ctrl)
    }

    private fun onQuickCategoryClick(controllerClass: KClass<out SettingsController>) {
        val ctrl = controllerClass.createInstance()
        onTitleClick(ctrl)
    }

    private fun onTitleClick(ctrl: SettingsController) {
        searchView?.query?.toString()?.let {
            query = it
        }

        val previous = router.backstack.getOrNull(router.backstackSize - 2)?.controller
        if (previous is SettingsMainController && previous.openFromSearch(ctrl)) {
            val searchItem = activityBinding?.searchToolbar?.searchItem
            if (searchItem?.isActionViewExpanded == true) {
                searchItem.collapseActionView()
            } else if (isAttached) {
                router.popController(this)
            }
            return
        }

        router.pushController(ctrl.withFadeTransaction())
    }
}

private data class QuickSearchCategory(
    val titleRes: Int,
    val controllerClass: KClass<out SettingsController>,
)

@Composable
private fun SettingsSearchScreen(
    results: List<SettingsSearchHelper.SettingsSearchResult>,
    query: String,
    contentPadding: PaddingValues,
    listState: LazyListState = rememberLazyListState(),
    onResultClick: (SettingsSearchHelper.SettingsSearchResult) -> Unit,
    onQuickCategoryClick: (KClass<out SettingsController>) -> Unit,
) {
    if (query.isBlank()) {
        val quickCategories =
            remember {
                listOf(
                    QuickSearchCategory(R.string.appearance, SettingsAppearanceController::class),
                    QuickSearchCategory(R.string.reader, SettingsReaderController::class),
                    QuickSearchCategory(R.string.downloads, SettingsDownloadController::class),
                    QuickSearchCategory(R.string.backup_and_restore, SettingsBackupController::class),
                    QuickSearchCategory(R.string.security, SettingsSecurityController::class),
                )
            }
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(contentPadding)
                    .padding(horizontal = 24.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Surface(
                shape = MaterialShapes.Cookie9Sided.toShape(),
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(64.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        modifier = Modifier.size(28.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = stringResource(R.string.settings_search_prompt),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(20.dp))
            Text(
                text = stringResource(R.string.settings_search_quick_categories),
                style = MaterialTheme.typography.labelLargeEmphasized,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(modifier = Modifier.height(10.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                quickCategories.forEach { category ->
                    FilterChip(
                        selected = false,
                        onClick = { onQuickCategoryClick(category.controllerClass) },
                        label = { Text(text = stringResource(category.titleRes)) },
                        shape = CircleShape,
                    )
                }
            }
        }
        return
    }

    if (results.isEmpty()) {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(contentPadding)
                    .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Surface(
                shape = MaterialShapes.Ghostish.toShape(),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(72.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.SearchOff,
                        contentDescription = null,
                        modifier = Modifier.size(30.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = stringResource(R.string.no_results_found),
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        return
    }

    val groups = remember(results) { groupSearchResultsByCategory(results) }
    var selectedCategory by remember(query) { mutableStateOf<String?>(null) }
    val visibleGroups =
        remember(groups, selectedCategory) {
            if (selectedCategory == null) {
                groups
            } else {
                groups.filter { it.category == selectedCategory }
            }
        }
    val highlightColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {
        if (groups.size > 1) {
            item(key = "search_filter_chips") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item(key = "chip_all") {
                        FilterChip(
                            selected = selectedCategory == null,
                            onClick = { selectedCategory = null },
                            label = { Text("${stringResource(R.string.all)} (${results.size})") },
                            shape = CircleShape,
                            colors =
                                FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                ),
                        )
                    }
                    items(groups, key = { it.category }) { group ->
                        FilterChip(
                            selected = selectedCategory == group.category,
                            onClick = {
                                selectedCategory =
                                    if (selectedCategory == group.category) null else group.category
                            },
                            label = { Text("${group.category} (${group.items.size})") },
                            shape = CircleShape,
                            colors =
                                FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                ),
                        )
                    }
                }
            }
        }

        items(visibleGroups, key = { it.category }) { group ->
            Column(modifier = Modifier.fillMaxWidth()) {
                CategoryHeader(title = group.category)
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                ) {
                    group.items.forEachIndexed { index, result ->
                        SettingsSearchResultRow(
                            result = result,
                            query = query,
                            highlightColor = highlightColor,
                            shapes = ListItemDefaults.segmentedShapes(index, group.items.size),
                            onClick = { onResultClick(result) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSearchResultRow(
    result: SettingsSearchHelper.SettingsSearchResult,
    query: String,
    highlightColor: Color,
    shapes: androidx.compose.material3.ListItemShapes,
    onClick: () -> Unit,
) {
    val highlightedTitle = remember(result.title, query, highlightColor) { highlightText(result.title, query, highlightColor) }
    val highlightedSummary = remember(result.summary, query, highlightColor) { highlightText(result.summary, query, highlightColor) }
    val subBreadcrumb =
        remember(result.breadcrumb) {
            when {
                result.breadcrumb.contains(" > ") -> result.breadcrumb.substringAfter(" > ")
                result.breadcrumb.contains(" < ") -> result.breadcrumb.substringBeforeLast(" < ")
                else -> ""
            }
        }
    val highlightedSubBreadcrumb =
        remember(subBreadcrumb, query, highlightColor) {
            highlightText(subBreadcrumb, query, highlightColor)
        }

    SegmentedListItem(
        onClick = onClick,
        shapes = shapes,
        colors = expressiveSegmentedColors(),
        overlineContent =
            if (subBreadcrumb.isNotBlank()) {
                {
                    Text(
                        text = highlightedSubBreadcrumb,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else {
                null
            },
        supportingContent =
            if (result.summary.isNotEmpty()) {
                {
                    Text(
                        text = highlightedSummary,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else {
                null
            },
        trailingContent = {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
        },
        content = {
            Text(
                text = highlightedTitle,
                style = MaterialTheme.typography.titleMedium,
            )
        },
    )
}

private fun highlightText(
    text: String,
    query: String,
    highlightColor: Color,
): AnnotatedString {
    if (query.isBlank() || text.isEmpty()) {
        return AnnotatedString(text)
    }
    return buildAnnotatedString {
        append(text)
        var startIndex = 0
        while (startIndex < text.length) {
            val matchIndex = text.indexOf(query, startIndex = startIndex, ignoreCase = true)
            if (matchIndex < 0) break
            val endIndex = matchIndex + query.length
            addStyle(
                style =
                    SpanStyle(
                        background = highlightColor,
                        fontWeight = FontWeight.Bold,
                    ),
                start = matchIndex,
                end = endIndex,
            )
            startIndex = endIndex
        }
    }
}
