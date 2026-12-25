package app.akaread.data.qs

import android.os.Build
import android.service.quicksettings.TileService
import app.akaread.di.AppGraph

class IncognitoTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        syncTile()
    }

    override fun onClick() {
        super.onClick()
        val prefs = AppGraph.get().preferencesHelper
        val renderState =
            QuickSettingsTileStateResolver.resolveIncognito(
                enabled = prefs.incognitoMode().get(),
                deviceLocked = isLocked,
                biometricsEnabled = prefs.useBiometrics().get(),
            )
        val toggle = {
            prefs.incognitoMode().set(!prefs.incognitoMode().get())
            syncTile()
        }
        if (renderState.requiresUnlockOnClick) {
            unlockAndRun(toggle)
        } else {
            toggle()
        }
    }

    private fun syncTile() {
        val tile = qsTile ?: return
        val prefs = AppGraph.get().preferencesHelper
        val renderState =
            QuickSettingsTileStateResolver.resolveIncognito(
                enabled = prefs.incognitoMode().get(),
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
