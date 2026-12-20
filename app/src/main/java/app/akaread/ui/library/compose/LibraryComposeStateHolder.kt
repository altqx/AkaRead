package app.akaread.ui.library.compose

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.akaread.presentation.library.LibraryUiState

class LibraryComposeStateHolder {
    var uiState by mutableStateOf(LibraryUiState(isLoading = true))
    var filterSheetExtraBottomPx by mutableIntStateOf(0)
}
