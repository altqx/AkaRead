package eu.kanade.tachiyomi.ui.onboarding

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.rememberHazeState
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.presentation.core.components.SheetCardDivider
import eu.kanade.tachiyomi.presentation.core.components.SheetCardGroup
import eu.kanade.tachiyomi.ui.main.compose.blurBarBackground
import eu.kanade.tachiyomi.ui.main.compose.blurBarSource
import eu.kanade.tachiyomi.ui.main.compose.rememberBlurBarsEnabled
import eu.kanade.tachiyomi.ui.setting.compose.SwitchPreferenceRow
import eu.kanade.tachiyomi.ui.setting.compose.appearance.ThemePickerSection
import eu.kanade.tachiyomi.util.system.Themes

data class OnboardingPermissionState(
    val showNotifications: Boolean,
    val notificationsGranted: Boolean,
    val showBatteryOptimization: Boolean,
    val batteryOptimizationIgnored: Boolean,
    val showInstallUnknownApps: Boolean,
    val installUnknownAppsGranted: Boolean,
)

@Composable
fun OnboardingScreen(
    state: OnboardingState,
    lightThemes: List<Themes>,
    darkThemes: List<Themes>,
    lightTheme: Themes,
    darkTheme: Themes,
    nightMode: Int,
    systemInDarkTheme: Boolean,
    amoledDark: Boolean,
    permissionState: OnboardingPermissionState,
    onNightModeSelect: (Int) -> Unit,
    onLightThemeClick: (Themes) -> Unit,
    onDarkThemeClick: (Themes) -> Unit,
    onAmoledDarkChange: (Boolean) -> Unit,
    onRequestNotifications: () -> Unit,
    onRequestBatteryOptimization: () -> Unit,
    onRequestInstallUnknownApps: () -> Unit,
    onOpenExtensionRepos: () -> Unit,
    onOpenRestoreBackup: () -> Unit,
    onBack: () -> Unit,
    onNext: () -> Unit,
    onSkip: () -> Unit,
    onComplete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val animatedProgress by animateFloatAsState(
        targetValue = state.progress,
        label = "onboardingProgress",
    )
    val blurBarsEnabled = rememberBlurBarsEnabled()
    val hazeState = rememberHazeState()
    val blurState = if (blurBarsEnabled) hazeState else null

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .widthIn(max = 560.dp),
            ) {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text =
                                stringResource(
                                    R.string.onboarding_step_indicator,
                                    state.currentIndex + 1,
                                    state.totalSteps,
                                ),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { animatedProgress },
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp)),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            strokeCap = StrokeCap.Round,
                        )
                    }
                    if (!state.isLastStep) {
                        Spacer(modifier = Modifier.width(12.dp))
                        TextButton(
                            onClick = onSkip,
                            shape = RoundedCornerShape(20.dp),
                        ) {
                            Text(text = stringResource(R.string.onboarding_action_skip))
                        }
                    }
                }

                Box(
                    modifier =
                        Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                ) {
                    AnimatedContent(
                        targetState = state.currentStep,
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .blurBarSource(blurState),
                        transitionSpec = {
                            val forward = targetState.ordinal >= initialState.ordinal
                            val offset = if (forward) 1 else -1
                            (slideInHorizontally { width -> width / 5 * offset } + fadeIn()) togetherWith
                                (slideOutHorizontally { width -> -width / 5 * offset } + fadeOut())
                        },
                        label = "onboardingStepContent",
                    ) { step ->
                        Box(modifier = Modifier.fillMaxSize().padding(bottom = 84.dp)) {
                            when (step) {
                                OnboardingStepId.WELCOME -> WelcomeStep()
                                OnboardingStepId.APPEARANCE ->
                                    AppearanceStep(
                                        lightThemes = lightThemes,
                                        darkThemes = darkThemes,
                                        lightTheme = lightTheme,
                                        darkTheme = darkTheme,
                                        nightMode = nightMode,
                                        systemInDarkTheme = systemInDarkTheme,
                                        amoledDark = amoledDark,
                                        onNightModeSelect = onNightModeSelect,
                                        onLightThemeClick = onLightThemeClick,
                                        onDarkThemeClick = onDarkThemeClick,
                                        onAmoledDarkChange = onAmoledDarkChange,
                                    )
                                OnboardingStepId.PERMISSIONS ->
                                    PermissionsStep(
                                        permissionState = permissionState,
                                        onRequestNotifications = onRequestNotifications,
                                        onRequestBatteryOptimization = onRequestBatteryOptimization,
                                        onRequestInstallUnknownApps = onRequestInstallUnknownApps,
                                    )
                                OnboardingStepId.READY ->
                                    ReadyStep(
                                        onOpenExtensionRepos = onOpenExtensionRepos,
                                        onOpenRestoreBackup = onOpenRestoreBackup,
                                    )
                            }
                        }
                    }

                    val actionBarShape = RoundedCornerShape(28.dp)
                    Surface(
                        shape = actionBarShape,
                        color =
                            if (blurState != null) {
                                Color.Transparent
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer
                            },
                        border =
                            if (blurState != null) {
                                BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                            } else {
                                null
                            },
                        modifier =
                            Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                                .clip(actionBarShape)
                                .blurBarBackground(
                                    blurState = blurState,
                                    tint = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.72f),
                                    blurRadius = 20.dp,
                                ),
                    ) {
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (!state.isFirstStep) {
                                OutlinedButton(
                                    onClick = onBack,
                                    shape = RoundedCornerShape(22.dp),
                                    modifier = Modifier.height(48.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.onboarding_action_back),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Button(
                                onClick = if (state.isLastStep) onComplete else onNext,
                                shape = RoundedCornerShape(22.dp),
                                modifier =
                                    Modifier
                                        .weight(1f)
                                        .height(48.dp),
                            ) {
                                Text(
                                    text =
                                        stringResource(
                                            if (state.isLastStep) {
                                                R.string.onboarding_action_get_started
                                            } else {
                                                R.string.onboarding_action_next
                                            },
                                        ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StepHeader(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun WelcomeStep() {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(top = 24.dp, bottom = 16.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier =
                Modifier
                    .padding(horizontal = 20.dp)
                    .size(72.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Image(
                    painter = painterResource(R.drawable.ic_akaread_background),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize().scale(1.5f),
                )
                Image(
                    painter = painterResource(R.drawable.ic_akaread_foreground),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize().scale(1.5f),
                )
            }
        }
        Spacer(modifier = Modifier.height(20.dp))
        StepHeader(
            title = stringResource(R.string.onboarding_welcome_title),
            subtitle = stringResource(R.string.onboarding_welcome_subtitle),
        )
        Spacer(modifier = Modifier.height(28.dp))
        SheetCardGroup {
            OnboardingFeatureRow(
                icon = painterResource(R.drawable.ic_library_outline_24dp),
                title = stringResource(R.string.onboarding_feature_library_title),
                subtitle = stringResource(R.string.onboarding_feature_library_subtitle),
            )
            SheetCardDivider()
            OnboardingFeatureRow(
                icon = painterResource(R.drawable.ic_read_outline_24dp),
                title = stringResource(R.string.onboarding_feature_reader_title),
                subtitle = stringResource(R.string.onboarding_feature_reader_subtitle),
            )
            SheetCardDivider()
            OnboardingFeatureRow(
                icon = painterResource(R.drawable.ic_backup_restore_24dp),
                title = stringResource(R.string.onboarding_feature_backups_title),
                subtitle = stringResource(R.string.onboarding_feature_backups_subtitle),
            )
        }
    }
}

@Composable
private fun OnboardingFeatureRow(
    icon: Painter,
    title: String,
    subtitle: String,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.secondaryContainer,
            modifier = Modifier.size(40.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    painter = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun AppearanceStep(
    lightThemes: List<Themes>,
    darkThemes: List<Themes>,
    lightTheme: Themes,
    darkTheme: Themes,
    nightMode: Int,
    systemInDarkTheme: Boolean,
    amoledDark: Boolean,
    onNightModeSelect: (Int) -> Unit,
    onLightThemeClick: (Themes) -> Unit,
    onDarkThemeClick: (Themes) -> Unit,
    onAmoledDarkChange: (Boolean) -> Unit,
) {
    val modes =
        listOf(
            AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM to R.string.onboarding_theme_system,
            AppCompatDelegate.MODE_NIGHT_NO to R.string.onboarding_theme_light,
            AppCompatDelegate.MODE_NIGHT_YES to R.string.onboarding_theme_dark,
        )

    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(top = 12.dp, bottom = 16.dp),
    ) {
        StepHeader(
            title = stringResource(R.string.onboarding_appearance_title),
            subtitle = stringResource(R.string.onboarding_appearance_subtitle),
        )
        Spacer(modifier = Modifier.height(20.dp))
        SheetCardGroup {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                modes.forEach { (mode, labelRes) ->
                    val selected = nightMode == mode
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color =
                            if (selected) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                Color.Transparent
                            },
                        contentColor =
                            if (selected) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        modifier =
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onNightModeSelect(mode) },
                    ) {
                        Box(
                            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(labelRes),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            if (nightMode != AppCompatDelegate.MODE_NIGHT_NO) {
                SheetCardDivider()
                SwitchPreferenceRow(
                    title = stringResource(R.string.pure_black_dark_mode),
                    checked = amoledDark,
                    onCheckedChange = onAmoledDarkChange,
                )
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
        SheetCardGroup {
            Column(modifier = Modifier.padding(vertical = 12.dp)) {
                ThemePickerSection(
                    lightThemes = lightThemes,
                    darkThemes = darkThemes,
                    lightTheme = lightTheme,
                    darkTheme = darkTheme,
                    nightMode = nightMode,
                    systemInDarkTheme = systemInDarkTheme,
                    amoledDark = amoledDark,
                    onLightThemeClick = onLightThemeClick,
                    onDarkThemeClick = onDarkThemeClick,
                )
            }
        }
    }
}

@Composable
private fun PermissionsStep(
    permissionState: OnboardingPermissionState,
    onRequestNotifications: () -> Unit,
    onRequestBatteryOptimization: () -> Unit,
    onRequestInstallUnknownApps: () -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(top = 12.dp, bottom = 16.dp),
    ) {
        StepHeader(
            title = stringResource(R.string.onboarding_permissions_title),
            subtitle = stringResource(R.string.onboarding_permissions_subtitle),
        )
        Spacer(modifier = Modifier.height(20.dp))
        SheetCardGroup {
            var needsDivider = false
            if (permissionState.showNotifications) {
                PermissionRow(
                    icon = Icons.Rounded.Notifications,
                    title = stringResource(R.string.onboarding_permission_notifications_title),
                    subtitle = stringResource(R.string.onboarding_permission_notifications_subtitle),
                    granted = permissionState.notificationsGranted,
                    onClick = onRequestNotifications,
                )
                needsDivider = true
            }
            if (permissionState.showBatteryOptimization) {
                if (needsDivider) SheetCardDivider()
                PermissionRow(
                    icon = Icons.Rounded.BatteryChargingFull,
                    title = stringResource(R.string.disable_battery_optimization),
                    subtitle = stringResource(R.string.onboarding_permission_battery_subtitle),
                    granted = permissionState.batteryOptimizationIgnored,
                    onClick = onRequestBatteryOptimization,
                )
                needsDivider = true
            }
            if (permissionState.showInstallUnknownApps) {
                if (needsDivider) SheetCardDivider()
                PermissionRow(
                    icon = Icons.Rounded.SystemUpdateAlt,
                    title = stringResource(R.string.onboarding_permission_install_title),
                    subtitle = stringResource(R.string.onboarding_permission_install_subtitle),
                    granted = permissionState.installUnknownAppsGranted,
                    onClick = onRequestInstallUnknownApps,
                )
            }
        }
    }
}

@Composable
private fun PermissionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    granted: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(enabled = !granted, onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = CircleShape,
            color =
                if (granted) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.secondaryContainer
                },
            modifier = Modifier.size(40.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint =
                        if (granted) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        },
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Surface(
            shape = RoundedCornerShape(14.dp),
            color =
                if (granted) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHighest
                },
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (granted) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(14.dp),
                    )
                }
                Text(
                    text =
                        stringResource(
                            if (granted) {
                                R.string.onboarding_permission_granted
                            } else {
                                R.string.onboarding_permission_needed
                            },
                        ),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color =
                        if (granted) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                )
            }
        }
    }
}

@Composable
private fun ReadyStep(
    onOpenExtensionRepos: () -> Unit,
    onOpenRestoreBackup: () -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(top = 24.dp, bottom = 16.dp),
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier =
                Modifier
                    .padding(horizontal = 20.dp)
                    .size(64.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    painter = painterResource(R.drawable.ic_check_circle_24dp),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(34.dp),
                )
            }
        }
        Spacer(modifier = Modifier.height(20.dp))
        StepHeader(
            title = stringResource(R.string.onboarding_ready_title),
            subtitle = stringResource(R.string.onboarding_ready_subtitle),
        )
        Spacer(modifier = Modifier.height(28.dp))
        SheetCardGroup {
            ReadyActionRow(
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.Extension,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(22.dp),
                    )
                },
                title = stringResource(R.string.extension_repos),
                subtitle = stringResource(R.string.onboarding_ready_repos_subtitle),
                onClick = onOpenExtensionRepos,
            )
            SheetCardDivider()
            ReadyActionRow(
                icon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_backup_restore_24dp),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(22.dp),
                    )
                },
                title = stringResource(R.string.restore_backup),
                subtitle = stringResource(R.string.onboarding_ready_backup_subtitle),
                onClick = onOpenRestoreBackup,
            )
        }
    }
}

@Composable
private fun ReadyActionRow(
    icon: @Composable () -> Unit,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.secondaryContainer,
            modifier = Modifier.size(40.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                icon()
            }
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            painter = painterResource(R.drawable.ic_chevron_right_24dp),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
    }
}
