package eu.kanade.tachiyomi.widget.preference

import android.os.Bundle
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.track.TrackManager
import eu.kanade.tachiyomi.data.track.TrackService
import eu.kanade.tachiyomi.ui.base.controller.compose.ComposeDialogController
import eu.kanade.tachiyomi.ui.base.controller.compose.DialogButtonsRow
import eu.kanade.tachiyomi.util.system.toast
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class TrackLogoutDialog(
    bundle: Bundle? = null,
) : ComposeDialogController(bundle) {
    private val service = Injekt.get<TrackManager>().getService(args.getInt("key"))!!

    constructor(service: TrackService) : this(Bundle().apply { putInt("key", service.id) })

    @Composable
    override fun DialogContent() {
        val context = LocalContext.current
        val serviceName = context.getString(service.nameRes())
        Column(modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 8.dp)) {
            Text(
                text = stringResource(R.string.log_out_from_, serviceName),
                style = MaterialTheme.typography.headlineSmall,
            )
            DialogButtonsRow(
                onCancel = { dismissShowingDialog() },
                onConfirm = {
                    service.logout()
                    (targetController as? Listener)?.trackLogoutDialogClosed(service)
                    activity?.toast(R.string.successfully_logged_out)
                    dismissShowingDialog()
                },
                confirmText = stringResource(R.string.log_out),
            )
        }
    }

    interface Listener {
        fun trackLogoutDialogClosed(service: TrackService)
    }
}
