package app.akaread.ui.library

import android.view.View
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import com.google.android.material.snackbar.BaseTransientBottomBar
import com.google.android.material.snackbar.Snackbar
import app.akaread.ui.base.controller.BaseController
import app.akaread.ui.main.MainActivity
import app.akaread.ui.main.compose.mainShellState
import app.akaread.util.system.launchUI
import app.akaread.util.view.snack

internal fun BaseController<*>.showControllerShellSnackbar(
    previousSnack: Snackbar?,
    message: String,
    actionLabel: String? = null,
    duration: SnackbarDuration = SnackbarDuration.Short,
    onAction: (() -> Unit)? = null,
    onDismiss: (() -> Unit)? = null,
    isUndo: Boolean = false,
    anchorViewProvider: () -> View? = { null },
    elevationPx: Float? = null,
): Snackbar? {
    previousSnack?.dismiss()
    val hostState = mainShellState?.snackbarHostState
    if (hostState != null) {
        hostState.currentSnackbarData?.dismiss()
        viewScope.launchUI {
            var actionPerformed = false
            try {
                val result =
                    hostState.showSnackbar(
                        message = message,
                        actionLabel = actionLabel,
                        duration = duration,
                    )
                if (result == SnackbarResult.ActionPerformed) {
                    actionPerformed = true
                    onAction?.invoke()
                }
            } finally {
                if (!actionPerformed) {
                    onDismiss?.invoke()
                }
            }
        }
        return null
    }
    val legacyLength =
        when {
            isUndo -> Snackbar.LENGTH_INDEFINITE
            duration == SnackbarDuration.Long -> Snackbar.LENGTH_LONG
            duration == SnackbarDuration.Indefinite -> Snackbar.LENGTH_INDEFINITE
            else -> Snackbar.LENGTH_SHORT
        }
    val newSnack =
        view?.snack(message, legacyLength) {
            anchorViewProvider()?.let { anchorView = it }
            if (elevationPx != null) {
                this.view.elevation = elevationPx
            }
            var handledAction = false
            if (actionLabel != null && onAction != null) {
                setAction(actionLabel) {
                    handledAction = true
                    onAction()
                }
            }
            if (onDismiss != null) {
                addCallback(
                    object : BaseTransientBottomBar.BaseCallback<Snackbar>() {
                        override fun onDismissed(
                            transientBottomBar: Snackbar?,
                            event: Int,
                        ) {
                            super.onDismissed(transientBottomBar, event)
                            if (!handledAction) {
                                onDismiss()
                            }
                        }
                    },
                )
            }
        }
    if (isUndo) {
        (activity as? MainActivity)?.setUndoSnackBar(newSnack)
    }
    return newSnack
}
