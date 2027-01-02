package app.akaread.ui.setting.track

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import app.akaread.R
import app.akaread.data.track.TrackManager
import app.akaread.di.fromAppGraph
import app.akaread.ui.base.activity.BaseThemedActivity
import app.akaread.ui.main.MainActivity
import app.akaread.util.compose.AppComposeTheme
import app.akaread.util.system.isInNightMode
import app.akaread.util.system.launchIO
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber

abstract class BaseOAuthLoginActivity : BaseThemedActivity() {
    internal val trackManager: TrackManager by fromAppGraph { it.trackManager }

    abstract fun handleResult(data: Uri?)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        val serviceName =
            runCatching {
                packageManager.getActivityInfo(componentName, 0).loadLabel(packageManager).toString()
            }.getOrDefault("")

        val composeView =
            ComposeView(this).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
                setViewTreeLifecycleOwner(this@BaseOAuthLoginActivity)
                setViewTreeViewModelStoreOwner(this@BaseOAuthLoginActivity)
                setViewTreeSavedStateRegistryOwner(this@BaseOAuthLoginActivity)
                layoutParams =
                    ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
            }
        setContentView(composeView)
        val lightBars = !isInNightMode()
        WindowInsetsControllerCompat(window, composeView).apply {
            isAppearanceLightStatusBars = lightBars
            isAppearanceLightNavigationBars = lightBars
        }
        composeView.setContent {
            AppComposeTheme {
                OAuthLoginContent(
                    serviceName = serviceName,
                    onCloseClick = { finish() },
                )
            }
        }

        if (savedInstanceState == null) {
            handleResult(intent.data)
        }
    }

    internal fun handleOAuthCodeResult(
        data: Uri?,
        serviceName: String,
        verifyState: (String?) -> Boolean,
        onCode: suspend (String) -> Unit,
    ) {
        val state = data?.getQueryParameter("state")
        if (!verifyState(state)) {
            Timber.w("Invalid or missing OAuth state from $serviceName")
            returnToSettings()
            return
        }
        val code = data?.getQueryParameter("code")
        if (!code.isNullOrEmpty()) {
            login { onCode(code) }
        } else {
            returnToSettings()
        }
    }

    internal fun login(block: suspend () -> Unit) {
        lifecycleScope.launchIO {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.e(e)
            }
            withContext(Dispatchers.Main) {
                returnToSettings()
            }
        }
    }

    internal fun returnToSettings() {
        val intent = Intent(this, MainActivity::class.java)
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        startActivity(intent)
        finishAfterTransition()
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun OAuthLoginContent(
    serviceName: String,
    onCloseClick: () -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface),
    ) {
        TopAppBar(
            title = {
                Text(
                    text = serviceName,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            navigationIcon = {
                IconButton(onClick = onCloseClick) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close_24dp),
                        contentDescription = stringResource(R.string.close),
                    )
                }
            },
            windowInsets =
                WindowInsets.systemBars
                    .union(WindowInsets.displayCutout)
                    .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
            colors =
                TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surface,
                ),
        )
        Box(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            LoadingIndicator()
        }
    }
}
