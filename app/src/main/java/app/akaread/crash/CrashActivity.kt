package app.akaread.crash

import android.content.ClipData
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.ViewGroup
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat.Type.displayCutout
import androidx.core.view.WindowInsetsCompat.Type.systemBars
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import app.akaread.R
import app.akaread.crash.compose.CrashComposeBinding
import app.akaread.crash.compose.CrashScreen
import app.akaread.ui.base.activity.BaseActivity
import app.akaread.ui.main.MainActivity
import app.akaread.util.CrashLogUtil
import app.akaread.util.compose.AppComposeTheme
import app.akaread.util.system.clipboardManager
import app.akaread.util.system.isInNightMode
import app.akaread.util.system.launchIO
import app.akaread.util.system.toast

class CrashActivity : BaseActivity<CrashComposeBinding>() {
    private var startPaddingPx by mutableIntStateOf(0)
    private var topPaddingPx by mutableIntStateOf(0)
    private var endPaddingPx by mutableIntStateOf(0)
    private var bottomPaddingPx by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val composeView =
            ComposeView(this).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
                setViewTreeLifecycleOwner(this@CrashActivity)
                setViewTreeViewModelStoreOwner(this@CrashActivity)
                setViewTreeSavedStateRegistryOwner(this@CrashActivity)
                layoutParams =
                    ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
            }
        binding = CrashComposeBinding(composeView)
        setContentView(composeView)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        val lightBars = !isInNightMode()
        WindowInsetsControllerCompat(window, composeView).apply {
            isAppearanceLightStatusBars = lightBars
            isAppearanceLightNavigationBars = lightBars
        }
        ViewCompat.setOnApplyWindowInsetsListener(composeView) { _, insets ->
            val bars = insets.getInsets(systemBars() or displayCutout())
            startPaddingPx = bars.left
            topPaddingPx = bars.top
            endPaddingPx = bars.right
            bottomPaddingPx = bars.bottom
            insets
        }

        val stackTrace = GlobalExceptionHandler.getStackTraceFromIntent(intent)
        val subtitle = getString(R.string.crash_screen_description, getString(R.string.app_name))
        val suggestSafeMode = ExtensionSafeMode.shouldSuggestSafeMode(this)

        composeView.setContent {
            val density = LocalDensity.current
            AppComposeTheme {
                CrashScreen(
                    subtitle = subtitle,
                    stackTrace = stackTrace.orEmpty(),
                    startPadding = with(density) { startPaddingPx.toDp() },
                    topPadding = with(density) { topPaddingPx.toDp() },
                    endPadding = with(density) { endPaddingPx.toDp() },
                    bottomPadding = with(density) { bottomPaddingPx.toDp() },
                    suggestSafeMode = suggestSafeMode,
                    onCopyClick = {
                        val label = getString(R.string.crash_screen_title)
                        val text = stackTrace.orEmpty()
                        if (text.isNotBlank()) {
                            clipboardManager.setPrimaryClip(ClipData.newPlainText(label, text))
                            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                                toast(getString(R.string._copied_to_clipboard, label))
                            }
                        }
                    },
                    onShareClick = {
                        lifecycleScope.launchIO {
                            CrashLogUtil(this@CrashActivity).shareLogs(stackTrace)
                        }
                    },
                    onRestartClick = {
                        finishAffinity()
                        startActivity(Intent(this@CrashActivity, MainActivity::class.java))
                    },
                    onRestartWithoutExtensionsClick = {
                        ExtensionSafeMode.enable(this@CrashActivity)
                        val safeIntent =
                            Intent(this@CrashActivity, MainActivity::class.java).apply {
                                putExtra(ExtensionSafeMode.EXTRA_START_IN_SAFE_MODE, true)
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                            }
                        finishAffinity()
                        startActivity(safeIntent)
                    },
                )
            }
        }
    }
}
