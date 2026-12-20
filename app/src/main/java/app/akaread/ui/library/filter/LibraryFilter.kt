package app.akaread.ui.library.filter

import app.akaread.presentation.browse.TriStateFilterState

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
