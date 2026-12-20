package app.akaread.ui.setting.compose.trackingsettings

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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.akaread.R
import app.akaread.data.preference.PreferencesHelper
import app.akaread.data.track.EnhancedTrackService
import app.akaread.data.track.TrackManager
import app.akaread.data.track.TrackPreferences
import app.akaread.data.track.TrackService
import app.akaread.data.track.kitsu.Kitsu
import app.akaread.data.track.mangabaka.MangaBaka
import app.akaread.data.track.model.AutoTrackState
import app.akaread.ui.setting.compose.AnimatedPreferenceVisibility
import app.akaread.ui.setting.compose.CategoryHeader
import app.akaread.ui.setting.compose.ClickPreferenceRow
import app.akaread.ui.setting.compose.ListPreferenceRow
import app.akaread.ui.setting.compose.SingleChoiceDialog
import app.akaread.ui.setting.compose.SwitchPreferenceRow
import app.akaread.ui.setting.compose.collectAsState
import app.akaread.ui.setting.compose.rememberScrollToKeyEffect
import com.fredporciuncula.flow.preferences.Preference as FlowPreference
import app.akaread.data.preference.PreferenceKeys as Keys

@Composable
fun TrackingScreen(
    autoUpdateTrack: FlowPreference<Boolean>,
    autoUpdateTrackOnMarkRead: FlowPreference<AutoTrackState>,
    twowaySyncTracking: FlowPreference<Boolean>,
    autoBindTrackers: FlowPreference<Boolean>,
    services: List<TrackService>,
    aniList: TrackService,
    kitsu: TrackService,
    mangaBaka: TrackService,
    enhancedServices: List<TrackService>,
    availableEnhancedIds: Set<Int> = emptySet(),
    preferences: PreferencesHelper,
    onServiceClick: (TrackService) -> Unit,
    onAniListScoringClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    val autoUpdateTrackChecked by autoUpdateTrack.collectAsState()
    val autoUpdateTrackOnMarkReadValue by autoUpdateTrackOnMarkRead.collectAsState()
    val twowaySyncTrackingChecked by twowaySyncTracking.collectAsState()
    val autoBindTrackersChecked by autoBindTrackers.collectAsState()

    val listState = rememberLazyListState()
    val keyToIndex =
        remember(services, enhancedServices, aniList, kitsu, mangaBaka) {
            buildMap {
                var index = 0
                put(Keys.autoUpdateTrack, index++)
                put(Keys.autoUpdateTrackOnMarkRead, index++)
                put(Keys.twowaySyncTracking, index++)
                put(Keys.autoBindTrackers, index++)
                put("tracking_services_header", index++)
                services.forEach { service ->
                    val serviceIndex = index++
                    put(TrackPreferences.trackUsername(service.id), serviceIndex)
                    if (service === aniList) {
                        put("update_anilist_scoring", serviceIndex)
                    }
                    if (service === kitsu) {
                        put("kitsu_score_type", serviceIndex)
                    }
                    if (service === mangaBaka) {
                        put("mangabaka_default_status", serviceIndex)
                    }
                }
                put("tracking_info", index++)
                put("tracking_enhanced_header", index++)
                enhancedServices.forEach { service ->
                    put(TrackPreferences.trackUsername(service.id), index++)
                }
                put("tracking_enhanced_info", index++)
            }
        }
    val highlightedKey = rememberScrollToKeyEffect(listState, keyToIndex)
    val highlightedBackground = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {
        item(key = Keys.autoUpdateTrack) {
            SwitchPreferenceRow(
                modifier = if (highlightedKey == Keys.autoUpdateTrack) Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.update_tracking_after_reading),
                checked = autoUpdateTrackChecked,
                onCheckedChange = { autoUpdateTrack.set(it) },
            )
        }
        item(key = Keys.autoUpdateTrackOnMarkRead) {
            var showDialog by remember { mutableStateOf(false) }
            val options =
                remember {
                    AutoTrackState.entries.map { it to it.titleRes }
                }.map { (state, titleRes) ->
                    state to stringResource(titleRes)
                }
            ListPreferenceRow(
                modifier =
                    if (highlightedKey == Keys.autoUpdateTrackOnMarkRead) {
                        Modifier.background(highlightedBackground)
                    } else {
                        Modifier
                    },
                title = stringResource(R.string.update_tracking_marked_read),
                summary = stringResource(autoUpdateTrackOnMarkReadValue.titleRes),
                onClick = { showDialog = true },
            )
            if (showDialog) {
                SingleChoiceDialog(
                    title = stringResource(R.string.update_tracking_marked_read),
                    options = options,
                    selectedValue = autoUpdateTrackOnMarkReadValue,
                    onDismiss = { showDialog = false },
                    onSelect = { value ->
                        autoUpdateTrackOnMarkRead.set(value)
                        showDialog = false
                    },
                )
            }
        }
        item(key = Keys.twowaySyncTracking) {
            SwitchPreferenceRow(
                modifier = if (highlightedKey == Keys.twowaySyncTracking) Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.two_way_sync_tracking),
                checked = twowaySyncTrackingChecked,
                onCheckedChange = { twowaySyncTracking.set(it) },
            )
        }
        item(key = Keys.autoBindTrackers) {
            SwitchPreferenceRow(
                modifier = if (highlightedKey == Keys.autoBindTrackers) Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.auto_bind_trackers),
                summary = stringResource(R.string.auto_bind_trackers_summary),
                checked = autoBindTrackersChecked,
                onCheckedChange = { autoBindTrackers.set(it) },
            )
        }
        item(key = "tracking_services_header") {
            CategoryHeader(
                modifier = if (highlightedKey == "tracking_services_header") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.services),
            )
        }
        items(services, key = { "tracking_service_${it.id}" }) { service ->
            val serviceKey = TrackPreferences.trackUsername(service.id)
            Column {
                TrackerServiceRow(
                    service = service,
                    preferences = preferences,
                    modifier = if (highlightedKey == serviceKey) Modifier.background(highlightedBackground) else Modifier,
                    onClick = { onServiceClick(service) },
                )
                if (service === aniList) {
                    AniListScoringRow(
                        aniList = aniList,
                        preferences = preferences,
                        modifier = if (highlightedKey == "update_anilist_scoring") Modifier.background(highlightedBackground) else Modifier,
                        onClick = onAniListScoringClick,
                    )
                }
                if (service === kitsu) {
                    KitsuScoreTypeRow(
                        kitsu = kitsu,
                        preferences = preferences,
                        modifier = if (highlightedKey == "kitsu_score_type") Modifier.background(highlightedBackground) else Modifier,
                    )
                }
                if (service === mangaBaka) {
                    MangaBakaDefaultStatusRow(
                        mangaBaka = mangaBaka,
                        preferences = preferences,
                        modifier =
                            if (highlightedKey ==
                                "mangabaka_default_status"
                            ) {
                                Modifier.background(highlightedBackground)
                            } else {
                                Modifier
                            },
                    )
                }
            }
        }
        item(key = "tracking_info") {
            TrackingInfoRow(infoRes = R.string.tracking_info)
        }
        item(key = "tracking_enhanced_header") {
            CategoryHeader(
                modifier = if (highlightedKey == "tracking_enhanced_header") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.enhanced_services),
            )
        }
        items(enhancedServices, key = { "tracking_enhanced_${it.id}" }) { service ->
            val serviceKey = TrackPreferences.trackUsername(service.id)
            TrackerServiceRow(
                service = service,
                preferences = preferences,
                enhancedSourceAvailable = service.id in availableEnhancedIds,
                modifier = if (highlightedKey == serviceKey) Modifier.background(highlightedBackground) else Modifier,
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
    modifier: Modifier = Modifier,
    enhancedSourceAvailable: Boolean = true,
) {
    val usernamePref = remember(service.id) { preferences.getStringPref(TrackPreferences.trackUsername(service.id)) }
    val displayUsernamePref =
        remember(service.id) { preferences.getStringPref(TrackPreferences.trackDisplayUsername(service.id)) }
    val authExpiredPref =
        remember(service.id) { preferences.getBooleanPref(TrackPreferences.trackAuthExpired(service.id)) }
    val username by usernamePref.collectAsState()
    val displayUsername by displayUsernamePref.collectAsState()
    val authExpired by authExpiredPref.collectAsState()
    val isEnhanced = service is EnhancedTrackService
    val isLogged = username.isNotEmpty()
    val showExpired = isLogged && !isEnhanced && authExpired
    val showMissingSource = isEnhanced && !enhancedSourceAvailable
    val requiredSourceLabel = if (showMissingSource) enhancedSourceLabel(service) else null
    val summaryText =
        when {
            showExpired -> stringResource(R.string.tracker_session_expired)
            showMissingSource && requiredSourceLabel != null ->
                stringResource(R.string.enhanced_tracker_source_required, requiredSourceLabel)
            isLogged && !isEnhanced -> displayUsername.ifBlank { username }
            else -> null
        }
    val logoColor = service.getLogoColor()
    val iconPadding = if ((logoColor ushr 24) == 0) 0.dp else 4.dp
    val contentAlpha = if (showMissingSource && !isLogged) 0.6f else 1f

    Row(
        modifier =
            modifier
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
                    .alpha(contentAlpha)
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
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .alpha(contentAlpha),
        ) {
            Text(
                text = stringResource(service.nameRes()),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!summaryText.isNullOrBlank()) {
                Text(
                    text = summaryText,
                    style = MaterialTheme.typography.bodySmall,
                    color =
                        if (showExpired) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (showExpired) {
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                painter = painterResource(R.drawable.ic_warning_white_24dp),
                contentDescription = stringResource(R.string.tracker_session_expired),
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(24.dp),
            )
        } else if (isLogged) {
            Icon(
                painter = painterResource(R.drawable.ic_done_24dp),
                contentDescription = stringResource(R.string.successfully_logged_in),
                tint = Color(0xFF4CAF50),
                modifier = Modifier.size(32.dp),
            )
        }
    }
}

internal fun enhancedSourceLabel(service: TrackService): String? =
    when (service.id) {
        TrackManager.KOMGA -> "Komga"
        TrackManager.KAVITA -> "Kavita"
        TrackManager.SUWAYOMI -> "Suwayomi (Tachidesk)"
        else -> null
    }

@Composable
private fun AniListScoringRow(
    aniList: TrackService,
    preferences: PreferencesHelper,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val usernamePref = remember(aniList.id) { preferences.getStringPref(TrackPreferences.trackUsername(aniList.id)) }
    val username by usernamePref.collectAsState()
    AnimatedPreferenceVisibility(visible = username.isNotEmpty()) {
        ClickPreferenceRow(
            modifier = modifier,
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
private fun KitsuScoreTypeRow(
    kitsu: TrackService,
    preferences: PreferencesHelper,
    modifier: Modifier = Modifier,
) {
    val usernamePref = remember(kitsu.id) { preferences.getStringPref(TrackPreferences.trackUsername(kitsu.id)) }
    val username by usernamePref.collectAsState()
    val isLoggedIn = username.isNotEmpty()
    val scoreTypePref = remember { preferences.kitsuScoreType() }
    val scoreType by scoreTypePref.collectAsState()
    var showDialog by remember { mutableStateOf(false) }
    val options =
        listOf(
            Kitsu.RATING_SIMPLE to stringResource(R.string.kitsu_score_simple),
            Kitsu.RATING_REGULAR to stringResource(R.string.kitsu_score_regular),
            Kitsu.RATING_ADVANCED to stringResource(R.string.kitsu_score_advanced),
        )
    val normalizedScoreType = Kitsu.normalizeScoreType(scoreType)
    val summary = options.firstOrNull { it.first == normalizedScoreType }?.second
    AnimatedPreferenceVisibility(visible = isLoggedIn) {
        ListPreferenceRow(
            modifier = modifier,
            title = stringResource(R.string.kitsu_score_type),
            summary = summary,
            onClick = { showDialog = true },
        )
    }
    if (showDialog && isLoggedIn) {
        SingleChoiceDialog(
            title = stringResource(R.string.kitsu_score_type),
            options = options,
            selectedValue = normalizedScoreType,
            onDismiss = { showDialog = false },
            onSelect = { value ->
                scoreTypePref.set(value)
                showDialog = false
            },
        )
    }
}

@Composable
private fun MangaBakaDefaultStatusRow(
    mangaBaka: TrackService,
    preferences: PreferencesHelper,
    modifier: Modifier = Modifier,
) {
    val usernamePref = remember(mangaBaka.id) { preferences.getStringPref(TrackPreferences.trackUsername(mangaBaka.id)) }
    val username by usernamePref.collectAsState()
    val isLoggedIn = username.isNotEmpty()
    val defaultStatusPref = remember { preferences.mangabakaDefaultStatus() }
    val defaultStatus by defaultStatusPref.collectAsState()
    var showDialog by remember { mutableStateOf(false) }
    val options =
        listOf(
            MangaBaka.PREF_PTR to stringResource(R.string.plan_to_read),
            MangaBaka.PREF_CONSIDERING to stringResource(R.string.considering),
        )
    val normalizedDefaultStatus = MangaBaka.normalizeDefaultStatus(defaultStatus)
    val summary = options.firstOrNull { it.first == normalizedDefaultStatus }?.second
    AnimatedPreferenceVisibility(visible = isLoggedIn) {
        ListPreferenceRow(
            modifier = modifier,
            title = stringResource(R.string.mangabaka_default_status),
            summary = summary,
            onClick = { showDialog = true },
        )
    }
    if (showDialog && isLoggedIn) {
        SingleChoiceDialog(
            title = stringResource(R.string.mangabaka_default_status),
            options = options,
            selectedValue = normalizedDefaultStatus,
            onDismiss = { showDialog = false },
            onSelect = { value ->
                defaultStatusPref.set(value)
                showDialog = false
            },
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
