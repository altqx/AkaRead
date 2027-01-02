package app.akaread.widget.preference

import android.os.Bundle
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.bluelinelabs.conductor.ControllerChangeHandler
import com.bluelinelabs.conductor.ControllerChangeType
import app.akaread.R
import app.akaread.data.track.TrackService
import app.akaread.data.track.kitsu.Kitsu
import app.akaread.data.track.yamtrack.Yamtrack
import app.akaread.di.AppGraph
import app.akaread.ui.base.controller.compose.ComposeDialogController
import app.akaread.util.system.toast
import app.akaread.util.system.withIOContext
import app.akaread.widget.preference.compose.TrackLoginDialogContent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import timber.log.Timber

class TrackLoginDialog(
    bundle: Bundle? = null,
) : ComposeDialogController(bundle) {
    private val service = AppGraph.get().trackManager.getService(args.getInt(KEY_SERVICE_ID))!!

    @StringRes
    private val usernameLabelRes: Int? =
        if (args.containsKey(KEY_USERNAME_LABEL_RES)) {
            args.getInt(KEY_USERNAME_LABEL_RES)
        } else {
            null
        }

    @StringRes
    private val passwordLabelRes: Int? =
        if (args.containsKey(KEY_PASSWORD_LABEL_RES)) {
            args.getInt(KEY_PASSWORD_LABEL_RES)
        } else {
            null
        }

    var canLogout = true

    val scope = CoroutineScope(Job() + Dispatchers.Main)

    private var isLoggingIn by mutableStateOf(false)

    constructor(
        service: TrackService,
        @StringRes usernameLabelRes: Int?,
        @StringRes passwordLabelRes: Int? = null,
    ) : this(
        Bundle().apply {
            putInt(KEY_SERVICE_ID, service.id)
            if (usernameLabelRes != null) {
                putInt(KEY_USERNAME_LABEL_RES, usernameLabelRes)
            }
            if (passwordLabelRes != null) {
                putInt(KEY_PASSWORD_LABEL_RES, passwordLabelRes)
            }
        },
    )

    companion object {
        private const val KEY_SERVICE_ID = "key"
        private const val KEY_USERNAME_LABEL_RES = "username_label_res"
        private const val KEY_PASSWORD_LABEL_RES = "password_label_res"
    }

    @Composable
    override fun DialogContent() {
        val context = LocalContext.current
        TrackLoginDialogContent(
            serviceName = context.getString(service.nameRes()),
            usernameLabelRes = usernameLabelRes,
            passwordLabelRes = passwordLabelRes,
            initialUsername = service.getUsername(),
            initialPassword = service.getPassword(),
            isEmailKeyboard = service is Kitsu,
            isUriKeyboard = service is Yamtrack,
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
            } catch (e: CancellationException) {
                throw e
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
