package app.akaread.data.qs

import android.os.Build
import android.service.quicksettings.TileService
import app.akaread.di.AppGraph

class OfflineModeTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        syncTile()
    }

    override fun onClick() {
        super.onClick()
        val prefs = AppGraph.get().preferencesHelper
        val next = !prefs.offlineMode().get()
        prefs.offlineMode().set(next)
        syncTile(next)
        QuickSettingsTileSync.requestLibraryUpdateTileUpdate(applicationContext)
    }

    private fun syncTile(enabled: Boolean = AppGraph.get().preferencesHelper.offlineMode().get()) {
        val tile = qsTile ?: return
        val renderState = QuickSettingsTileStateResolver.resolveOfflineMode(enabled = enabled)
        tile.state = renderState.visualState.tileState
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = getString(renderState.subtitleRes)
        }
        tile.updateTile()
    }
}
