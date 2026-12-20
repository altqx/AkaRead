package eu.kanade.tachiyomi.widget.preference

import android.os.Bundle
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.bluelinelabs.conductor.ControllerChangeHandler
import com.bluelinelabs.conductor.ControllerChangeType
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.track.TrackManager
import eu.kanade.tachiyomi.data.track.TrackService
import eu.kanade.tachiyomi.data.track.kitsu.Kitsu
import eu.kanade.tachiyomi.ui.base.controller.compose.ComposeDialogController
import eu.kanade.tachiyomi.util.system.toast
import eu.kanade.tachiyomi.util.system.withIOContext
import eu.kanade.tachiyomi.widget.preference.compose.TrackLoginDialogContent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import timber.log.Timber
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class TrackLoginDialog(
    bundle: Bundle? = null,
) : ComposeDialogController(bundle) {
    private val service = Injekt.get<TrackManager>().getService(args.getInt(KEY_SERVICE_ID))!!

    @StringRes
    private val usernameLabelRes: Int? =
        if (args.containsKey(KEY_USERNAME_LABEL_RES)) {
            args.getInt(KEY_USERNAME_LABEL_RES)
        } else {
            null
        }

    var canLogout = true

    val scope = CoroutineScope(Job() + Dispatchers.Main)

    private var isLoggingIn by mutableStateOf(false)

    constructor(
        service: TrackService,
        @StringRes usernameLabelRes: Int?,
    ) : this(
        Bundle().apply {
            putInt(KEY_SERVICE_ID, service.id)
            if (usernameLabelRes != null) {
                putInt(KEY_USERNAME_LABEL_RES, usernameLabelRes)
            }
        },
    )

    companion object {
        private const val KEY_SERVICE_ID = "key"
        private const val KEY_USERNAME_LABEL_RES = "username_label_res"
    }

    @Composable
    override fun DialogContent() {
        val context = LocalContext.current
        TrackLoginDialogContent(
            serviceName = context.getString(service.nameRes()),
            usernameLabelRes = usernameLabelRes,
            initialUsername = service.getUsername(),
            initialPassword = service.getPassword(),
            isEmailKeyboard = service is Kitsu,
            isLoggingIn = isLoggingIn,
            onLoginClick = { user, pass -> checkLogin(user, pass) },
        )
    }

    private fun checkLogin(
        user: String,
        pass: String,
    ) {
        val hostActivity = activity ?: return
        if (user.isBlank() || pass.isBlank()) {
            hostActivity.toast(R.string.username_must_not_be_blank)
            return
        }

        setShowingDialogCancelable(false)
        isLoggingIn = true
        scope.launch {
            try {
                withIOContext { service.login(user, pass) }
                isLoggingIn = false
                dismissShowingDialog()
                hostActivity.toast(R.string.successfully_logged_in)
            } catch (error: Exception) {
                Timber.e(error)
                errorResult()
                hostActivity.toast(error.message)
            }
        }
    }

    private fun errorResult() {
        setShowingDialogCancelable(true)
        isLoggingIn = false
    }

    override fun onChangeStarted(
        handler: ControllerChangeHandler,
        type: ControllerChangeType,
    ) {
        super.onChangeStarted(handler, type)
        if (!type.isEnter) {
            onDialogClosed()
        }
    }

    fun onDialogClosed() {
        scope.cancel()
        (targetController as? Listener)?.trackLoginDialogClosed(service)
    }

    interface Listener {
        fun trackLoginDialogClosed(service: TrackService)
    }
}
