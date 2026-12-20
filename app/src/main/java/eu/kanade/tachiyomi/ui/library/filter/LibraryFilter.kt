package eu.kanade.tachiyomi.ui.library.filter

import eu.kanade.tachiyomi.presentation.browse.TriStateFilterState

data class LibraryFilter(
    val headerName: String,
    val filters: List<String>,
    val tagGroup: FilterTagGroup,
    var activeFilter: Int,
)

data class TrackerFilterOption(
    val trackerId: Int,
    val name: String,
    val state: TriStateFilterState,
)
