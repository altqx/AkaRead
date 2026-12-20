package app.akaread.ui.setting.search

import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import androidx.appcompat.widget.SearchView
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import app.akaread.ui.setting.SettingsController
import app.akaread.ui.setting.SettingsMainController
import app.akaread.util.compose.AppComposeTheme
import app.akaread.util.view.activityBinding
import app.akaread.util.view.withFadeTransaction
import kotlin.reflect.full.createInstance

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
                        top = shellPadding.calculateTopPadding() + 4.dp,
                        end = shellPadding.calculateEndPadding(layoutDirection),
                        bottom = maxOf(shellPadding.calculateBottomPadding(), imeBottom) + 4.dp,
                    )
                Surface(
                    modifier = Modifier.fillMaxSize().nestedScroll(scrollConnection),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    SettingsSearchScreen(
                        results = results,
                        query = activeQuery,
                        contentPadding = contentPadding,
                        listState = listState,
                        onResultClick = ::onResultClick,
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

@Composable
private fun SettingsSearchScreen(
    results: List<SettingsSearchHelper.SettingsSearchResult>,
    query: String,
    contentPadding: PaddingValues,
    listState: LazyListState = rememberLazyListState(),
    onResultClick: (SettingsSearchHelper.SettingsSearchResult) -> Unit,
) {
    if (query.isNotBlank() && results.isEmpty()) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(contentPadding),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(R.string.no_results_found),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }

    val highlightColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.29f)
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {
        itemsIndexed(results) { _, result ->
            SettingsSearchResultRow(
                result = result,
                query = query,
                highlightColor = highlightColor,
                onClick = { onResultClick(result) },
            )
        }
    }
}

@Composable
private fun SettingsSearchResultRow(
    result: SettingsSearchHelper.SettingsSearchResult,
    query: String,
    highlightColor: Color,
    onClick: () -> Unit,
) {
    val highlightedTitle = remember(result.title, query, highlightColor) { highlightText(result.title, query, highlightColor) }
    val highlightedSummary = remember(result.summary, query, highlightColor) { highlightText(result.summary, query, highlightColor) }
    val highlightedBreadcrumb = remember(result.breadcrumb, query, highlightColor) { highlightText(result.breadcrumb, query, highlightColor) }

    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(16.dp),
    ) {
        Text(
            text = highlightedTitle,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (result.summary.isNotEmpty()) {
            Text(
                text = highlightedSummary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            text = highlightedBreadcrumb,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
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
                style = SpanStyle(background = highlightColor),
                start = matchIndex,
                end = endIndex,
            )
            startIndex = endIndex
        }
    }
}
