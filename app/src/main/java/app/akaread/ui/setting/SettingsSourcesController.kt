package app.akaread.ui.setting

import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import androidx.appcompat.widget.SearchView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.akaread.R
import app.akaread.data.preference.minusAssign
import app.akaread.data.preference.plusAssign
import app.akaread.di.fromAppGraph
import app.akaread.source.SourceManager
import eu.kanade.tachiyomi.source.online.HttpSource
import app.akaread.ui.main.FloatingSearchInterface
import app.akaread.ui.main.MainActivity
import app.akaread.ui.setting.compose.ComposeSettingsController
import app.akaread.ui.setting.compose.sourcessettings.SourcesScreen
import app.akaread.util.view.activityBinding
import app.akaread.util.view.setOnQueryTextChangeListener

class SettingsSourcesController :
    ComposeSettingsController(),
    FloatingSearchInterface {
    init {
        setHasOptionsMenu(true)
    }

    override val settingsTitleRes: Int = R.string.filter

    private val sourceManager: SourceManager by fromAppGraph { it.sourceManager }

    private var query by mutableStateOf("")
    private var sorting by mutableStateOf(SourcesSort.from(preferences.sourceSorting().get()) ?: SourcesSort.Alpha)

    var expandActionViewFromInteraction = false

    override fun getSearchTitle(): String? = applicationContext?.getString(R.string.search)

    @Composable
    override fun ComposeContent() {
        val onlineSources by
            sourceManager.onlineSources.collectAsState(initial = sourceManager.getOnlineSources())
        SourcesScreen(
            sources = onlineSources,
            enabledLanguages = preferences.enabledLanguages(),
            hiddenSources = preferences.hiddenSources(),
            sorting = sorting,
            query = query,
            onLanguageCheckedChange = ::onLanguageCheckedChange,
            onSourceCheckedChange = ::onSourceCheckedChange,
            onAllSourcesCheckedChange = ::onAllSourcesCheckedChange,
            contentPadding = contentPaddingValues(),
        )
    }

    private fun onLanguageCheckedChange(
        lang: String,
        checked: Boolean,
    ) {
        if (checked) {
            preferences.enabledLanguages() += lang
        } else {
            preferences.enabledLanguages() -= lang
        }
    }

    private fun onSourceCheckedChange(
        source: HttpSource,
        checked: Boolean,
    ) {
        val id = source.id.toString()
        val current = preferences.hiddenSources().get()
        preferences.hiddenSources().set(
            if (checked) {
                current - id
            } else {
                current + id
            },
        )
    }

    private fun onAllSourcesCheckedChange(
        sources: List<HttpSource>,
        checked: Boolean,
    ) {
        val current = preferences.hiddenSources().get().toMutableSet()
        val sourceIds = sources.map { it.id.toString() }
        if (checked) {
            current.removeAll(sourceIds)
        } else {
            current.addAll(sourceIds)
        }
        preferences.hiddenSources().set(current)
    }

    override fun showFloatingBar() = activityBinding?.appBar?.useLargeToolbar == true

    override fun onCreateOptionsMenu(
        menu: Menu,
        inflater: MenuInflater,
    ) {
        inflater.inflate(R.menu.settings_sources, menu)
        if (sorting == SourcesSort.Alpha) {
            menu.findItem(R.id.action_sort_alpha)?.isChecked = true
        } else {
            menu.findItem(R.id.action_sort_enabled)?.isChecked = true
        }

        val useSearchTB = showFloatingBar()
        val searchItem =
            if (useSearchTB) {
                activityBinding?.searchToolbar?.searchItem
            } else {
                (menu.findItem(R.id.action_search))
            }
        val searchView =
            if (useSearchTB) {
                activityBinding?.searchToolbar?.searchView
            } else {
                searchItem?.actionView as? SearchView
            }
        if (!useSearchTB) {
            searchView?.maxWidth = Int.MAX_VALUE
        }

        activityBinding?.searchToolbar?.setQueryHint(getSearchTitle(), query.isEmpty())

        if (query.isNotEmpty()) {
            searchItem?.expandActionView()
            searchView?.setQuery(query, true)
            searchView?.clearFocus()
        }

        setOnQueryTextChangeListener(activityBinding?.searchToolbar?.searchView) {
            query = it ?: ""
            true
        }

        setOnQueryTextChangeListener(searchView) {
            query = it ?: ""
            true
        }
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        sorting =
            when (item.itemId) {
                R.id.action_sort_alpha -> SourcesSort.Alpha
                R.id.action_sort_enabled -> SourcesSort.Enabled
                else -> return super.onOptionsItemSelected(item)
            }
        item.isChecked = true
        (activity as? MainActivity)?.let {
            val otherTB =
                if (it.currentToolbar == it.binding.searchToolbar) {
                    it.binding.toolbar
                } else {
                    it.binding.searchToolbar
                }
            otherTB.menu.findItem(item.itemId)?.isChecked = true
        }
        preferences.sourceSorting().set(sorting.value)
        return true
    }

    enum class SourcesSort(
        val value: Int,
    ) {
        Alpha(0),
        Enabled(1),
        ;

        companion object {
            fun from(i: Int): SourcesSort? = entries.find { it.value == i }
        }
    }
}
