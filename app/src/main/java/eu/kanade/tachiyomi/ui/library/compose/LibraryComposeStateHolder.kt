package eu.kanade.tachiyomi.ui.library.compose

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import eu.kanade.tachiyomi.presentation.library.LibraryUiState

class LibraryComposeStateHolder {
    var uiState by mutableStateOf(LibraryUiState(isLoading = true))
    var topPaddingPx by mutableStateOf(0)
    var bottomPaddingPx by mutableStateOf(0)
}
