package app.akaread.ui.more.compose

import android.content.Context
import android.content.ContextWrapper
import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.akaread.BuildConfig
import app.akaread.R
import app.akaread.data.preference.PreferencesHelper
import app.akaread.ui.main.MainActivity

@Composable
fun OverflowDialogContent(
    preferences: PreferencesHelper,
    onSettingsClick: () -> Unit,
    onStatsClick: () -> Unit,
    onAboutClick: () -> Unit,
    onHelpClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val incognito by remember(preferences) {
        preferences.incognitoMode().asFlow()
    }.collectAsState(initial = preferences.incognitoMode().get())
    val version = if (BuildConfig.DEBUG) "r" + BuildConfig.COMMIT_COUNT else "v" + BuildConfig.VERSION_NAME

    val incognitoCardColor by animateColorAsState(
        targetValue =
            if (incognito) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainer
            },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "incognitoCardBg",
    )
    val incognitoBadgeColor by animateColorAsState(
        targetValue =
            if (incognito) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.surfaceContainerHighest
            },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "incognitoBadgeBg",
    )
    val incognitoIconTint by animateColorAsState(
        targetValue =
            if (incognito) {
                MaterialTheme.colorScheme.onPrimary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "incognitoIconTint",
    )

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 6.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(incognitoCardColor)
                    .toggleable(
                        value = incognito,
                        role = Role.Switch,
                        onValueChange = { enabled ->
                            if (enabled) {
                                context.findMainActivity()?.showNotificationPermissionPrompt(true)
                            }
                            preferences.incognitoMode().set(enabled)
                        },
                    ).padding(horizontal = 8.dp, vertical = 6.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(incognitoBadgeColor),
            ) {
                Icon(
                    painter =
                        painterResource(
                            if (incognito) R.drawable.ic_incognito_24dp else R.drawable.ic_glasses_24dp,
                        ),
                    contentDescription = null,
                    tint = incognitoIconTint,
                    modifier = Modifier.size(16.dp),
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f).padding(end = 2.dp)) {
                Text(
                    text = stringResource(R.string.incognito_mode),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color =
                        if (incognito) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.pauses_reading_history),
                    style = MaterialTheme.typography.labelSmall,
                    color =
                        if (incognito) {
                            MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Switch(
                checked = incognito,
                onCheckedChange = null,
                modifier = Modifier.height(28.dp).scale(0.8f),
            )
        }

        Spacer(modifier = Modifier.height(4.dp))
        HorizontalDivider(
            modifier = Modifier.padding(horizontal = 10.dp),
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
        )
        Spacer(modifier = Modifier.height(2.dp))

        OverflowMenuItem(
            title = stringResource(R.string.settings),
            iconRes = R.drawable.ic_outline_settings_24dp,
            onClick = onSettingsClick,
        )
        OverflowMenuItem(
            title = stringResource(R.string.stats),
            iconRes = R.drawable.ic_query_stats_24dp,
            onClick = onStatsClick,
        )
        OverflowMenuItem(
            title = stringResource(R.string.about),
            iconRes = R.drawable.ic_info_outline_24dp,
            badgeText = version,
            onClick = onAboutClick,
        )
        OverflowMenuItem(
            title = stringResource(R.string.help),
            iconRes = R.drawable.ic_help_outline_24dp,
            onClick = onHelpClick,
        )
    }
}

@Composable
private fun OverflowMenuItem(
    title: String,
    @DrawableRes iconRes: Int,
    onClick: () -> Unit,
    badgeText: String? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 40.dp)
                .padding(vertical = 1.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp),
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (badgeText != null) {
            Spacer(modifier = Modifier.width(8.dp))
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
    }
}

private tailrec fun Context.findMainActivity(): MainActivity? =
    when (this) {
        is MainActivity -> this
        is ContextWrapper -> baseContext.findMainActivity()
        else -> null
    }
