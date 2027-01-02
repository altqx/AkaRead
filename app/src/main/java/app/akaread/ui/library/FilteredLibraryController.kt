package app.akaread.ui.library

import android.os.Bundle
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import androidx.recyclerview.widget.RecyclerView
import com.bluelinelabs.conductor.ControllerChangeHandler
import com.bluelinelabs.conductor.ControllerChangeType
import app.akaread.R
import app.akaread.ui.library.filter.FilterBottomSheet
import app.akaread.ui.more.stats.details.StatsDetailsController
import app.akaread.util.system.contextCompatDrawable
import app.akaread.util.system.getResourceColor
import app.akaread.util.view.hide
import app.akaread.util.view.previousController

class FilteredLibraryController(
    bundle: Bundle? = null,
) : LibraryController(bundle) {
    var queryText: String? = args.getString(KEY_QUERY_TEXT)
        private set
    var filterStatus: Array<Int> = args.getIntArray(KEY_FILTER_STATUS)?.toTypedArray() ?: emptyArray()
        private set
    var filterTracked: Int = args.getInt(KEY_FILTER_TRACKED, 0)
        private set
    private val filterTrackerName: String? = args.getString(KEY_FILTER_TRACKER_NAME)
    var filterMangaType: Array<Int> = args.getIntArray(KEY_FILTER_MANGA_TYPE)?.toTypedArray() ?: emptyArray()
        private set
    var filterSources: Array<Long> = args.getLongArray(KEY_FILTER_SOURCES)?.toTypedArray() ?: emptyArray()
        private set
    var filterLanguages: Array<String> = args.getStringArray(KEY_FILTER_LANGUAGES) ?: emptyArray()
        private set
    var filterTags: Array<String> = args.getStringArray(KEY_FILTER_TAGS) ?: emptyArray()
        private set

    var filterTrackingScore: Int = args.getInt(KEY_FILTER_TRACKING_SCORE, -1)
        private set
    var filterStartYear: Int = args.getInt(KEY_FILTER_START_YEAR, 0)
        private set
    var filterLength: IntRange? =
        if (args.containsKey(KEY_FILTER_LENGTH_FIRST) && args.containsKey(KEY_FILTER_LENGTH_LAST)) {
            args.getInt(KEY_FILTER_LENGTH_FIRST)..args.getInt(KEY_FILTER_LENGTH_LAST)
        } else {
            null
        }
        private set
    var filterCategories: Array<Int> = args.getIntArray(KEY_FILTER_CATEGORIES)?.toTypedArray() ?: emptyArray()
        private set

    private var customTitle: String? = args.getString(KEY_TITLE)

    init {
        if (filterTracked != 0 && filterTrackerName != null) {
            FilterBottomSheet.FILTER_TRACKER = filterTrackerName
        }
    }

    override fun getTitle(): String? = customTitle ?: super.getTitle()

    override val pullRefreshEnabled: Boolean
        get() = false

    constructor(
        title: String,
        queryText: String? = null,
        filterStatus: Array<Int> = emptyArray(),
        filterSources: Array<Long> = emptyArray(),
        filterMangaType: Array<Int> = emptyArray(),
        filterLanguages: Array<String> = emptyArray(),
        filterCategories: Array<Int> = emptyArray(),
        filterTags: Array<String> = emptyArray(),
        filterTracked: Int = 0,
        filterTrackerName: String? = null,
        filterTrackingScore: Int = -1,
        filterStartYear: Int = 0,
        filterLength: IntRange? = null,
    ) : this(
        Bundle().apply {
            putString(KEY_TITLE, title)
            if (queryText != null) {
                putString(KEY_QUERY_TEXT, queryText)
            }
            if (filterStatus.isNotEmpty()) {
                putIntArray(KEY_FILTER_STATUS, filterStatus.toIntArray())
            }
            if (filterSources.isNotEmpty()) {
                putLongArray(KEY_FILTER_SOURCES, filterSources.toLongArray())
            }
            if (filterMangaType.isNotEmpty()) {
                putIntArray(KEY_FILTER_MANGA_TYPE, filterMangaType.toIntArray())
            }
            if (filterLanguages.isNotEmpty()) {
                putStringArray(KEY_FILTER_LANGUAGES, filterLanguages)
            }
            if (filterCategories.isNotEmpty()) {
                putIntArray(KEY_FILTER_CATEGORIES, filterCategories.toIntArray())
            }
            if (filterTags.isNotEmpty()) {
                putStringArray(KEY_FILTER_TAGS, filterTags)
            }
            putInt(KEY_FILTER_TRACKED, filterTracked)
            if (filterTrackerName != null) {
                putString(KEY_FILTER_TRACKER_NAME, filterTrackerName)
            }
            putInt(KEY_FILTER_TRACKING_SCORE, filterTrackingScore)
            putInt(KEY_FILTER_START_YEAR, filterStartYear)
            if (filterLength != null) {
                putInt(KEY_FILTER_LENGTH_FIRST, filterLength.first)
                putInt(KEY_FILTER_LENGTH_LAST, filterLength.last)
            }
        },
    )

    override fun onViewCreated(view: View) {
        if (filterTracked != 0 && filterTrackerName != null) {
            FilterBottomSheet.FILTER_TRACKER = filterTrackerName
        }
        super.onViewCreated(view)
        binding.filterBottomSheet.root.sheetBehavior
            ?.hide()
        queryText?.let { search(it) }
    }

    override fun showFloatingBar() = false

    override fun showCategories(
        show: Boolean,
        closeSearch: Boolean,
        category: Int,
    ) {
        super.showCategories(show, closeSearch, category)
    }

    override fun onActionStateChanged(
        viewHolder: RecyclerView.ViewHolder?,
        actionState: Int,
    ) {
        super.onActionStateChanged(viewHolder, actionState)
    }

    override fun onItemReleased(position: Int) {
        super.onItemReleased(position)
    }

    override fun onCreateOptionsMenu(
        menu: Menu,
        inflater: MenuInflater,
    ) {
        inflater.inflate(R.menu.filtered_library, menu)
        val groupItem = menu.findItem(R.id.action_group_by)
        val context = binding.root.context
        val iconRes = LibraryGroup.groupTypeDrawableRes(presenter.groupType)
        val icon =
            context
                .contextCompatDrawable(iconRes)
                ?.apply { setTint(context.getResourceColor(R.attr.actionBarTintColor)) }
        groupItem?.icon = icon
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_group_by -> showGroupOptions()
            R.id.display_options -> showDisplayOptions()
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }

    override fun onNextLibraryUpdate(
        mangaMap: List<LibraryItem>,
        freshStart: Boolean,
    ) {
        super.onNextLibraryUpdate(mangaMap, freshStart)
        activity?.invalidateOptionsMenu()
    }

    override fun onChangeStarted(
        handler: ControllerChangeHandler,
        type: ControllerChangeType,
    ) {
        super.onChangeStarted(handler, type)
        if (type == ControllerChangeType.POP_ENTER) {
            updateStatsPage()
        }
        if (isBindingInitialized) {
            binding.filterBottomSheet.root.sheetBehavior
                ?.hide()
        }
    }

    override fun deleteMangasFromLibrary() {
        super.deleteMangasFromLibrary()
        updateStatsPage()
    }

    fun updateStatsPage() {
        (previousController as? StatsDetailsController)?.updateLibrary()
    }

    override fun showSheet() { }

    override fun toggleSheet() {
        closeTip()
    }

    override fun toggleCategoryVisibility(position: Int) {}

    override fun manageCategory(position: Int) {}

    companion object {
        private const val KEY_TITLE = "title"
        private const val KEY_QUERY_TEXT = "query_text"
        private const val KEY_FILTER_STATUS = "filter_status"
        private const val KEY_FILTER_SOURCES = "filter_sources"
        private const val KEY_FILTER_MANGA_TYPE = "filter_manga_type"
        private const val KEY_FILTER_LANGUAGES = "filter_languages"
        private const val KEY_FILTER_CATEGORIES = "filter_categories"
        private const val KEY_FILTER_TAGS = "filter_tags"
        private const val KEY_FILTER_TRACKED = "filter_tracked"
        private const val KEY_FILTER_TRACKER_NAME = "filter_tracker_name"
        private const val KEY_FILTER_TRACKING_SCORE = "filter_tracking_score"
        private const val KEY_FILTER_START_YEAR = "filter_start_year"
        private const val KEY_FILTER_LENGTH_FIRST = "filter_length_first"
        private const val KEY_FILTER_LENGTH_LAST = "filter_length_last"
    }
}
