package eu.kanade.tachiyomi.ui.setting.compose.trackingsettings

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.data.track.TrackPreferences
import eu.kanade.tachiyomi.data.track.TrackService
import eu.kanade.tachiyomi.ui.setting.compose.CategoryHeader
import eu.kanade.tachiyomi.ui.setting.compose.ClickPreferenceRow
import eu.kanade.tachiyomi.ui.setting.compose.SwitchPreferenceRow
import eu.kanade.tachiyomi.ui.setting.compose.collectAsState
import com.fredporciuncula.flow.preferences.Preference as FlowPreference

@Composable
fun TrackingScreen(
    autoUpdateTrack: FlowPreference<Boolean>,
    trackMarkedAsRead: FlowPreference<Boolean>,
    twowaySyncTracking: FlowPreference<Boolean>,
    services: List<TrackService>,
    aniList: TrackService,
    enhancedServices: List<TrackService>,
    preferences: PreferencesHelper,
    onServiceClick: (TrackService) -> Unit,
    onAniListScoringClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    val autoUpdateTrackChecked by autoUpdateTrack.collectAsState()
    val trackMarkedAsReadChecked by trackMarkedAsRead.collectAsState()
    val twowaySyncTrackingChecked by twowaySyncTracking.collectAsState()

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {
        item(key = "tracking_auto_update") {
            SwitchPreferenceRow(
                title = stringResource(R.string.update_tracking_after_reading),
                checked = autoUpdateTrackChecked,
                onCheckedChange = { autoUpdateTrack.set(it) },
            )
        }
        item(key = "tracking_marked_as_read") {
            SwitchPreferenceRow(
                title = stringResource(R.string.update_tracking_marked_read),
                checked = trackMarkedAsReadChecked,
                onCheckedChange = { trackMarkedAsRead.set(it) },
            )
        }
        item(key = "tracking_twoway_sync") {
            SwitchPreferenceRow(
                title = stringResource(R.string.two_way_sync_tracking),
                checked = twowaySyncTrackingChecked,
                onCheckedChange = { twowaySyncTracking.set(it) },
            )
        }
        item(key = "tracking_services_header") {
            CategoryHeader(title = stringResource(R.string.services))
        }
        items(services, key = { "tracking_service_${it.id}" }) { service ->
            Column {
                TrackerServiceRow(
                    service = service,
                    preferences = preferences,
                    onClick = { onServiceClick(service) },
                )
                if (service === aniList) {
                    AniListScoringRow(
                        aniList = aniList,
                        preferences = preferences,
                        onClick = onAniListScoringClick,
                    )
                }
            }
        }
        item(key = "tracking_info") {
            TrackingInfoRow(infoRes = R.string.tracking_info)
        }
        item(key = "tracking_enhanced_header") {
            CategoryHeader(title = stringResource(R.string.enhanced_services))
        }
        items(enhancedServices, key = { "tracking_enhanced_${it.id}" }) { service ->
            TrackerServiceRow(
                service = service,
                preferences = preferences,
                onClick = { onServiceClick(service) },
            )
        }
        item(key = "tracking_enhanced_info") {
            TrackingInfoRow(infoRes = R.string.enhanced_tracking_info)
        }
    }
}

@Composable
private fun TrackerServiceRow(
    service: TrackService,
    preferences: PreferencesHelper,
    onClick: () -> Unit,
) {
    val usernamePref = remember(service.id) { preferences.getStringPref(TrackPreferences.trackUsername(service.id)) }
    val username by usernamePref.collectAsState()
    val logoColor = service.getLogoColor()
    val iconPadding = if ((logoColor ushr 24) == 0) 0.dp else 4.dp

    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .defaultMinSize(minHeight = 56.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier =
                Modifier
                    .size(36.dp)
                    .background(Color(logoColor), RoundedCornerShape(4.dp)),
        ) {
            Icon(
                painter = painterResource(service.getLogo()),
                contentDescription = null,
                tint = Color.Unspecified,
                modifier =
                    Modifier
                        .fillMaxSize()
                        .padding(iconPadding),
            )
        }
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = stringResource(service.nameRes()),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (username.isNotEmpty()) {
            Icon(
                painter = painterResource(R.drawable.ic_done_24dp),
                contentDescription = stringResource(R.string.successfully_logged_in),
                tint = Color(0xFF4CAF50),
                modifier = Modifier.size(32.dp),
            )
        }
    }
}

@Composable
private fun AniListScoringRow(
    aniList: TrackService,
    preferences: PreferencesHelper,
    onClick: () -> Unit,
) {
    val usernamePref = remember(aniList.id) { preferences.getStringPref(TrackPreferences.trackUsername(aniList.id)) }
    val username by usernamePref.collectAsState()
    if (username.isNotEmpty()) {
        ClickPreferenceRow(
            title =
                stringResource(
                    R.string.update_tracking_scoring_type,
                    stringResource(R.string.anilist),
                ),
            onClick = onClick,
        )
    }
}

@Composable
private fun TrackingInfoRow(
    @StringRes infoRes: Int,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 56.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_info_outline_24dp),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp),
        )
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = stringResource(infoRes),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
    }
}
