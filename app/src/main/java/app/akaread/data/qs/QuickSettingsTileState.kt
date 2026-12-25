package app.akaread.data.qs

import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import app.akaread.R

enum class QuickSettingsTileVisualState(
    val tileState: Int,
) {
    ACTIVE(Tile.STATE_ACTIVE),
    INACTIVE(Tile.STATE_INACTIVE),
    UNAVAILABLE(Tile.STATE_UNAVAILABLE),
}

data class QuickSettingsTileRenderState(
    val visualState: QuickSettingsTileVisualState,
    @StringRes val subtitleRes: Int,
    val requiresUnlockOnClick: Boolean,
)

object QuickSettingsTileStateResolver {
    fun resolveIncognito(
        enabled: Boolean,
        deviceLocked: Boolean,
        biometricsEnabled: Boolean,
    ): QuickSettingsTileRenderState =
        QuickSettingsTileRenderState(
            visualState = if (enabled) QuickSettingsTileVisualState.ACTIVE else QuickSettingsTileVisualState.INACTIVE,
            subtitleRes = if (enabled) R.string.sys_qs_tile_incognito_subtitle_on else R.string.sys_qs_tile_incognito_subtitle_off,
            requiresUnlockOnClick = deviceLocked && biometricsEnabled,
        )

    fun resolveLibraryUpdate(
        isUpdating: Boolean,
        offlineMode: Boolean,
        deviceLocked: Boolean,
        biometricsEnabled: Boolean,
    ): QuickSettingsTileRenderState =
        QuickSettingsTileRenderState(
            visualState =
                when {
                    isUpdating -> QuickSettingsTileVisualState.ACTIVE
                    offlineMode -> QuickSettingsTileVisualState.UNAVAILABLE
                    else -> QuickSettingsTileVisualState.INACTIVE
                },
            subtitleRes =
                when {
                    isUpdating -> R.string.sys_qs_tile_update_subtitle_running
                    offlineMode -> R.string.sys_qs_tile_offline_subtitle_on
                    else -> R.string.sys_qs_tile_update_subtitle_idle
                },
            requiresUnlockOnClick = deviceLocked && biometricsEnabled,
        )

    fun resolveOfflineMode(enabled: Boolean): QuickSettingsTileRenderState =
        QuickSettingsTileRenderState(
            visualState = if (enabled) QuickSettingsTileVisualState.ACTIVE else QuickSettingsTileVisualState.INACTIVE,
            subtitleRes = if (enabled) R.string.sys_qs_tile_offline_subtitle_on else R.string.sys_qs_tile_offline_subtitle_off,
            requiresUnlockOnClick = false,
        )
}

object QuickSettingsTileSync {
    fun requestIncognitoUpdate(context: Context) {
        requestTileUpdate(context, IncognitoTileService::class.java)
    }

    fun requestLibraryUpdateTileUpdate(context: Context) {
        requestTileUpdate(context, LibraryUpdateTileService::class.java)
    }

    fun requestOfflineModeUpdate(context: Context) {
        requestTileUpdate(context, OfflineModeTileService::class.java)
        requestTileUpdate(context, LibraryUpdateTileService::class.java)
    }

    private fun requestTileUpdate(
        context: Context,
        serviceClass: Class<out TileService>,
    ) {
        runCatching {
            TileService.requestListeningState(
                context.applicationContext,
                ComponentName(context.applicationContext, serviceClass),
            )
        }
    }

    fun canRequestAddTile(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    fun requestAddTile(
        context: Context,
        serviceClass: Class<out TileService>,
        @StringRes labelRes: Int,
        @DrawableRes iconRes: Int,
        onResult: (Int) -> Unit = {},
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val statusBarManager = context.getSystemService(StatusBarManager::class.java) ?: return
        statusBarManager.requestAddTileService(
            ComponentName(context, serviceClass),
            context.getString(labelRes),
            Icon.createWithResource(context, iconRes),
            ContextCompat.getMainExecutor(context),
            onResult,
        )
    }
}
