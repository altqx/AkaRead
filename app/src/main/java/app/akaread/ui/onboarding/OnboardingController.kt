package app.akaread.ui.onboarding

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import app.akaread.di.fromAppGraph
import com.google.android.material.color.DynamicColors
import app.akaread.R
import app.akaread.data.preference.PreferencesHelper
import app.akaread.ui.base.controller.BaseController
import app.akaread.ui.main.MainActivity
import app.akaread.ui.setting.SettingsBackupController
import app.akaread.ui.base.controller.compose.ComposeViewBinding
import app.akaread.ui.setting.compose.appearance.darkThemesForPicker
import app.akaread.ui.setting.compose.appearance.isThemeSelected
import app.akaread.ui.setting.compose.appearance.lightThemesForPicker
import app.akaread.ui.setting.compose.collectAsState
import app.akaread.ui.source.browse.repos.RepoController
import app.akaread.util.compose.AppComposeTheme
import app.akaread.util.system.Themes
import app.akaread.util.system.appDelegateNightMode
import app.akaread.util.system.isInNightMode
import app.akaread.util.system.toast
import app.akaread.util.view.withFadeTransaction

class OnboardingController : BaseController<ComposeViewBinding>() {
    private val preferences: PreferencesHelper by fromAppGraph { it.preferencesHelper }

    private var onboardingState by mutableStateOf(OnboardingState())
    private var isThemeRecreating = false

    override fun createBinding(inflater: LayoutInflater): ComposeViewBinding {
        val hostActivity = activity as? ComponentActivity
        val composeView = ComposeView(hostActivity ?: inflater.context)
        composeView.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
        if (hostActivity != null) {
            composeView.setViewTreeLifecycleOwner(hostActivity)
            composeView.setViewTreeViewModelStoreOwner(hostActivity)
            composeView.setViewTreeSavedStateRegistryOwner(hostActivity)
        }
        composeView.layoutParams =
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        return ComposeViewBinding(composeView)
    }

    override fun onViewCreated(view: View) {
        super.onViewCreated(view)
        binding.composeView.setContent {
            AppComposeTheme {
                val context = LocalContext.current
                val lifecycleOwner = LocalLifecycleOwner.current
                val nightMode by preferences.nightMode().collectAsState()
                val lightTheme by preferences.lightTheme().collectAsState()
                val darkTheme by preferences.darkTheme().collectAsState()
                val amoledDark by preferences.themeDarkAmoled().collectAsState()
                val supportsDynamic = remember { DynamicColors.isDynamicColorAvailable() }

                var permissionState by remember { mutableStateOf(readPermissionState(context)) }

                val notificationLauncher =
                    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
                        permissionState = readPermissionState(context)
                    }

                DisposableEffect(lifecycleOwner, context) {
                    val observer =
                        LifecycleEventObserver { _, event ->
                            if (event == Lifecycle.Event.ON_RESUME) {
                                permissionState = readPermissionState(context)
                            }
                        }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }

                OnboardingScreen(
                    state = onboardingState,
                    lightThemes = remember(supportsDynamic) { lightThemesForPicker(supportsDynamic) },
                    darkThemes = remember(supportsDynamic) { darkThemesForPicker(supportsDynamic) },
                    lightTheme = lightTheme,
                    darkTheme = darkTheme,
                    nightMode = nightMode,
                    systemInDarkTheme = context.isInNightMode(),
                    amoledDark = amoledDark,
                    permissionState = permissionState,
                    onNightModeSelect = { mode -> onNightModeSelected(mode, context) },
                    onLightThemeClick = { theme -> onThemeClicked(theme, isDarkList = false, context) },
                    onDarkThemeClick = { theme -> onThemeClicked(theme, isDarkList = true, context) },
                    onAmoledDarkChange = { enabled ->
                        preferences.themeDarkAmoled().set(enabled)
                        if (context.isInNightMode()) {
                            recreateActivity()
                        }
                    },
                    onRequestNotifications = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            preferences.hasShownNotifPermission().set(true)
                            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                    onRequestBatteryOptimization = { requestBatteryOptimization(context) },
                    onRequestInstallUnknownApps = { requestInstallUnknownApps(context) },
                    onOpenExtensionRepos = {
                        completeOnboarding()
                        router.replaceTopController(RepoController().withFadeTransaction())
                    },
                    onOpenRestoreBackup = {
                        completeOnboarding()
                        val backupController =
                            SettingsBackupController().apply {
                                preferenceKey = RESTORE_BACKUP_KEY
                            }
                        router.replaceTopController(backupController.withFadeTransaction())
                    },
                    onBack = { onboardingState = onboardingState.back() },
                    onNext = { onboardingState = onboardingState.next() },
                    onSkip = { finishAndPop() },
                    onComplete = { finishAndPop() },
                )
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_STEP_INDEX, onboardingState.currentIndex)
    }

    override fun onRestoreInstanceState(savedInstanceState: Bundle) {
        super.onRestoreInstanceState(savedInstanceState)
        val restoredIndex = savedInstanceState.getInt(STATE_STEP_INDEX, 0)
        onboardingState =
            OnboardingState(
                currentIndex = restoredIndex.coerceIn(0, OnboardingStepId.entries.lastIndex),
            )
    }

    override fun handleBack(): Boolean =
        when {
            !onboardingState.isFirstStep -> {
                onboardingState = onboardingState.back()
                true
            }
            !preferences.shownOnboardingFlow().get() -> true
            else -> super.handleBack()
        }

    private fun completeOnboarding() {
        preferences.shownOnboardingFlow().set(true)
    }

    private fun finishAndPop() {
        completeOnboarding()
        router.popController(this)
    }

    private fun recreateActivity() {
        if (!isThemeRecreating) {
            isThemeRecreating = true
            (activity as? MainActivity)?.recreateFully() ?: activity?.recreate()
        }
    }

    private fun onNightModeSelected(
        mode: Int,
        context: Context,
    ) {
        val current = preferences.nightMode().get()
        if (current == mode) return
        preferences.nightMode().set(mode)
        if (mode == AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM || mode != context.appDelegateNightMode()) {
            recreateActivity()
        }
    }

    private fun onThemeClicked(
        theme: Themes,
        isDarkList: Boolean,
        context: Context,
    ) {
        val listNightMode =
            if (isDarkList) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO
        val selected =
            !isThemeSelected(
                theme,
                isDarkList,
                preferences.lightTheme().get(),
                preferences.darkTheme().get(),
                preferences.nightMode().get(),
            )
        if (isDarkList) {
            preferences.darkTheme().set(theme)
        } else {
            preferences.lightTheme().set(theme)
        }
        if (!selected || preferences.nightMode().get() != AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM) {
            preferences.nightMode().set(listNightMode)
        }
        val notifyOnly =
            (
                preferences.nightMode().get() == AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM &&
                    listNightMode != context.appDelegateNightMode()
            ) ||
                (!selected && listNightMode == context.appDelegateNightMode())
        if (!notifyOnly) {
            recreateActivity()
        }
    }

    @SuppressLint("BatteryLife")
    private fun requestBatteryOptimization(context: Context) {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
        if (pm.isIgnoringBatteryOptimizations(context.packageName)) return
        val intent =
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = "package:${context.packageName}".toUri()
            }
        runCatching { startActivity(intent) }.onFailure {
            activity?.toast(it.message ?: context.getString(R.string.unknown_error))
        }
    }

    private fun requestInstallUnknownApps(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        if (context.packageManager.canRequestPackageInstalls()) return
        val intent =
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                data = "package:${context.packageName}".toUri()
            }
        runCatching { startActivity(intent) }.onFailure {
            activity?.toast(it.message ?: context.getString(R.string.unknown_error))
        }
    }

    private fun readPermissionState(context: Context): OnboardingPermissionState {
        val showNotifications = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        val notificationsGranted =
            !showNotifications ||
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) == PackageManager.PERMISSION_GRANTED
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val showBattery = powerManager != null
        val batteryIgnored = powerManager?.isIgnoringBatteryOptimizations(context.packageName) ?: true
        val showUnknownApps = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
        val unknownAppsGranted =
            !showUnknownApps || context.packageManager.canRequestPackageInstalls()
        return OnboardingPermissionState(
            showNotifications = showNotifications,
            notificationsGranted = notificationsGranted,
            showBatteryOptimization = showBattery,
            batteryOptimizationIgnored = batteryIgnored,
            showInstallUnknownApps = showUnknownApps,
            installUnknownAppsGranted = unknownAppsGranted,
        )
    }

    private companion object {
        private const val STATE_STEP_INDEX = "onboarding_step_index"
        private const val RESTORE_BACKUP_KEY = "pref_restore_backup"
    }
}
