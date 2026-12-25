package app.akaread.data.qs

import android.os.Build
import android.service.quicksettings.TileService
import app.akaread.data.library.LibraryUpdateJob
import app.akaread.di.AppGraph

class LibraryUpdateTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        syncTile()
    }

    override fun onClick() {
        super.onClick()
        val prefs = AppGraph.get().preferencesHelper
        val isRunning = runCatching { LibraryUpdateJob.isRunning(applicationContext) }.getOrDefault(false)
        val offline = prefs.offlineMode().get()
        if (offline && !isRunning) {
            syncTile()
            return
        }
        val renderState =
            QuickSettingsTileStateResolver.resolveLibraryUpdate(
                isUpdating = isRunning,
                offlineMode = offline,
                deviceLocked = isLocked,
                biometricsEnabled = prefs.useBiometrics().get(),
            )
        val action = {
            if (isRunning) {
                LibraryUpdateJob.stop(applicationContext)
            } else {
                LibraryUpdateJob.startNow(applicationContext)
            }
            syncTile(overrideUpdating = !isRunning)
        }
        if (renderState.requiresUnlockOnClick) {
            unlockAndRun(action)
        } else {
            action()
        }
    }

    private fun syncTile(overrideUpdating: Boolean? = null) {
        val tile = qsTile ?: return
        val prefs = AppGraph.get().preferencesHelper
        val isRunning =
            overrideUpdating ?: runCatching { LibraryUpdateJob.isRunning(applicationContext) }.getOrDefault(false)
        val renderState =
            QuickSettingsTileStateResolver.resolveLibraryUpdate(
                isUpdating = isRunning,
                offlineMode = prefs.offlineMode().get(),
                deviceLocked = isLocked,
                biometricsEnabled = prefs.useBiometrics().get(),
            )
        tile.state = renderState.visualState.tileState
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = getString(renderState.subtitleRes)
        }
        tile.updateTile()
    }
}
