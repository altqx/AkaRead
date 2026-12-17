package eu.kanade.tachiyomi.ui.security

import android.os.Bundle
import android.view.ViewGroup
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.base.activity.BaseThemedActivity
import eu.kanade.tachiyomi.util.compose.AppComposeTheme
import eu.kanade.tachiyomi.util.system.AuthenticatorUtil
import java.util.Date
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class BiometricActivity : BaseThemedActivity() {
    private val executor: ExecutorService = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val composeView =
            ComposeView(this).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
                setViewTreeLifecycleOwner(this@BiometricActivity)
                setViewTreeViewModelStoreOwner(this@BiometricActivity)
                setViewTreeSavedStateRegistryOwner(this@BiometricActivity)
                layoutParams =
                    ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
            }
        setContentView(composeView)
        composeView.setContent {
            AppComposeTheme {
                Box(modifier = Modifier.fillMaxSize())
            }
        }
        val fromSearch = intent.getBooleanExtra("fromSearch", false)
        AuthenticatorUtil.isAuthenticating = true
        val biometricPrompt =
            BiometricPrompt(
                this,
                executor,
                object : BiometricPrompt
                    .AuthenticationCallback() {
                    override fun onAuthenticationError(
                        errorCode: Int,
                        errString: CharSequence,
                    ) {
                        super.onAuthenticationError(errorCode, errString)
                        AuthenticatorUtil.isAuthenticating = false
                        if (fromSearch) {
                            finish()
                        } else {
                            finishAffinity()
                        }
                    }

                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        super.onAuthenticationSucceeded(result)
                        SecureActivityDelegate.locked = false
                        AuthenticatorUtil.isAuthenticating = false
                        preferences.lastUnlock().set(Date().time)
                        finish()
                    }
                },
            )

        val promptInfo =
            BiometricPrompt.PromptInfo
                .Builder()
                .setTitle(getString(R.string.unlock_library))
                .setAllowedAuthenticators(
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL or BiometricManager.Authenticators.BIOMETRIC_WEAK,
                ).build()

        biometricPrompt.authenticate(promptInfo)
    }
}
