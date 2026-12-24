package app.akaread.ui.setting.compose.trackingsettings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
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
import app.akaread.ui.setting.compose.ClickPreferenceRow
import app.akaread.ui.setting.compose.InfoBannerCard
import app.akaread.ui.setting.compose.ListPreferenceRow
import app.akaread.ui.setting.compose.SegmentedPreferenceGroup
import app.akaread.ui.setting.compose.SingleChoiceDialog
import app.akaread.ui.setting.compose.SwitchPreferenceRow
import app.akaread.ui.setting.compose.collectAsState
import app.akaread.ui.setting.compose.expressiveSegmentedColors
import app.akaread.ui.setting.compose.rememberScrollToKeyEffect
import app.akaread.ui.setting.compose.rememberSettingsSurfacePalette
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

    var showAutoTrackMarkReadDialog by remember { mutableStateOf(false) }
    var showKitsuScoreDialog by remember { mutableStateOf(false) }
    var showMangaBakaStatusDialog by remember { mutableStateOf(false) }

    val aniListLogged by remember(aniList.id) {
        preferences.getStringPref(TrackPreferences.trackUsername(aniList.id))
    }.collectAsState()
    val kitsuLogged by remember(kitsu.id) {
        preferences.getStringPref(TrackPreferences.trackUsername(kitsu.id))
    }.collectAsState()
    val mangaBakaLogged by remember(mangaBaka.id) {
        preferences.getStringPref(TrackPreferences.trackUsername(mangaBaka.id))
    }.collectAsState()

    val kitsuScorePref = remember { preferences.kitsuScoreType() }
    val kitsuScoreType by kitsuScorePref.collectAsState()
    val normalizedKitsuScore = Kitsu.normalizeScoreType(kitsuScoreType)
    val kitsuScoreOptions =
        listOf(
            Kitsu.RATING_SIMPLE to stringResource(R.string.kitsu_score_simple),
            Kitsu.RATING_REGULAR to stringResource(R.string.kitsu_score_regular),
            Kitsu.RATING_ADVANCED to stringResource(R.string.kitsu_score_advanced),
        )

    val mangaBakaStatusPref = remember { preferences.mangabakaDefaultStatus() }
    val mangaBakaStatus by mangaBakaStatusPref.collectAsState()
    val normalizedMangaBakaStatus = MangaBaka.normalizeDefaultStatus(mangaBakaStatus)
    val mangaBakaStatusOptions =
        listOf(
            MangaBaka.PREF_PTR to stringResource(R.string.plan_to_read),
            MangaBaka.PREF_CONSIDERING to stringResource(R.string.considering),
        )

    val listState = rememberLazyListState()
    val keyToIndex =
        remember(services, enhancedServices) {
            buildMap {
                put(Keys.autoUpdateTrack, 0)
                put(Keys.autoUpdateTrackOnMarkRead, 0)
                put(Keys.twowaySyncTracking, 0)
                put(Keys.autoBindTrackers, 0)
                put("tracking_services_header", 1)
                services.forEach { service ->
                    put(TrackPreferences.trackUsername(service.id), 1)
                }
                put("update_anilist_scoring", 1)
                put("kitsu_score_type", 1)
                put("mangabaka_default_status", 1)
                put("tracking_info", 2)
                put("tracking_enhanced_header", 3)
                enhancedServices.forEach { service ->
                    put(TrackPreferences.trackUsername(service.id), 3)
                }
                put("tracking_enhanced_info", 4)
            }
        }
    val highlightedKey = rememberScrollToKeyEffect(listState, keyToIndex)

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding =
            PaddingValues(
                top = contentPadding.calculateTopPadding() + 8.dp,
                bottom = contentPadding.calculateBottomPadding() + 24.dp,
            ),
    ) {
        item(key = "group_tracking_sync") {
            SegmentedPreferenceGroup {
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.update_tracking_after_reading),
                        checked = autoUpdateTrackChecked,
                        onCheckedChange = { autoUpdateTrack.set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.autoUpdateTrack,
                    )
                }
                item { shapes ->
                    ListPreferenceRow(
                        title = stringResource(R.string.update_tracking_marked_read),
                        summary = stringResource(autoUpdateTrackOnMarkReadValue.titleRes),
                        onClick = { showAutoTrackMarkReadDialog = true },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.autoUpdateTrackOnMarkRead,
                    )
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.two_way_sync_tracking),
                        checked = twowaySyncTrackingChecked,
                        onCheckedChange = { twowaySyncTracking.set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.twowaySyncTracking,
                    )
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.auto_bind_trackers),
                        summary = stringResource(R.string.auto_bind_trackers_summary),
                        checked = autoBindTrackersChecked,
                        onCheckedChange = { autoBindTrackers.set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.autoBindTrackers,
                    )
                }
            }
        }

        item(key = "group_tracking_services") {
            SegmentedPreferenceGroup(
                title = stringResource(R.string.services),
                headerHighlighted = highlightedKey == "tracking_services_header",
            ) {
                services.forEach { service ->
                    val serviceKey = TrackPreferences.trackUsername(service.id)
                    item { shapes ->
                        TrackerServiceRow(
                            service = service,
                            preferences = preferences,
                            shapes = shapes,
                            highlighted = highlightedKey == serviceKey,
                            onClick = { onServiceClick(service) },
                        )
                    }
                    if (service === aniList && aniListLogged.isNotEmpty()) {
                        item { shapes ->
                            ClickPreferenceRow(
                                title =
                                    stringResource(
                                        R.string.update_tracking_scoring_type,
                                        stringResource(R.string.anilist),
                                    ),
                                onClick = onAniListScoringClick,
                                showChevron = true,
                                shapes = shapes,
                                highlighted = highlightedKey == "update_anilist_scoring",
                            )
                        }
                    }
                    if (service === kitsu && kitsuLogged.isNotEmpty()) {
                        item { shapes ->
                            ListPreferenceRow(
                                title = stringResource(R.string.kitsu_score_type),
                                summary = kitsuScoreOptions.firstOrNull { it.first == normalizedKitsuScore }?.second,
                                onClick = { showKitsuScoreDialog = true },
                                shapes = shapes,
                                highlighted = highlightedKey == "kitsu_score_type",
                            )
                        }
                    }
                    if (service === mangaBaka && mangaBakaLogged.isNotEmpty()) {
                        item { shapes ->
                            ListPreferenceRow(
                                title = stringResource(R.string.mangabaka_default_status),
                                summary = mangaBakaStatusOptions.firstOrNull { it.first == normalizedMangaBakaStatus }?.second,
                                onClick = { showMangaBakaStatusDialog = true },
                                shapes = shapes,
                                highlighted = highlightedKey == "mangabaka_default_status",
                            )
                        }
                    }
                }
            }
        }

        item(key = "tracking_info") {
            InfoBannerCard(text = stringResource(R.string.tracking_info))
        }

        item(key = "group_tracking_enhanced") {
            SegmentedPreferenceGroup(
                title = stringResource(R.string.enhanced_services),
                headerHighlighted = highlightedKey == "tracking_enhanced_header",
            ) {
                enhancedServices.forEach { service ->
                    val serviceKey = TrackPreferences.trackUsername(service.id)
                    item { shapes ->
                        TrackerServiceRow(
                            service = service,
                            preferences = preferences,
                            enhancedSourceAvailable = service.id in availableEnhancedIds,
                            shapes = shapes,
                            highlighted = highlightedKey == serviceKey,
                            onClick = { onServiceClick(service) },
                        )
                    }
                }
            }
        }

        item(key = "tracking_enhanced_info") {
            InfoBannerCard(text = stringResource(R.string.enhanced_tracking_info))
        }
    }

    if (showAutoTrackMarkReadDialog) {
        val options = AutoTrackState.entries.map { it to stringResource(it.titleRes) }
        SingleChoiceDialog(
            title = stringResource(R.string.update_tracking_marked_read),
            options = options,
            selectedValue = autoUpdateTrackOnMarkReadValue,
            onDismiss = { showAutoTrackMarkReadDialog = false },
            onSelect = { value ->
                autoUpdateTrackOnMarkRead.set(value)
                showAutoTrackMarkReadDialog = false
            },
        )
    }
    if (showKitsuScoreDialog) {
        SingleChoiceDialog(
            title = stringResource(R.string.kitsu_score_type),
            options = kitsuScoreOptions,
            selectedValue = normalizedKitsuScore,
            onDismiss = { showKitsuScoreDialog = false },
            onSelect = { value ->
                kitsuScorePref.set(value)
                showKitsuScoreDialog = false
            },
        )
    }
    if (showMangaBakaStatusDialog) {
        SingleChoiceDialog(
            title = stringResource(R.string.mangabaka_default_status),
            options = mangaBakaStatusOptions,
            selectedValue = normalizedMangaBakaStatus,
            onDismiss = { showMangaBakaStatusDialog = false },
            onSelect = { value ->
                mangaBakaStatusPref.set(value)
                showMangaBakaStatusDialog = false
            },
        )
    }
}

@Composable
private fun TrackerServiceRow(
    service: TrackService,
    preferences: PreferencesHelper,
    shapes: ListItemShapes,
    highlighted: Boolean,
    onClick: () -> Unit,
    enhancedSourceAvailable: Boolean = true,
) {
    val palette = rememberSettingsSurfacePalette()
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
    val iconPadding = if ((logoColor ushr 24) == 0) 0.dp else 5.dp
    val contentAlpha = if (showMissingSource && !isLogged) 0.55f else 1f

    SegmentedListItem(
        onClick = onClick,
        shapes = shapes,
        colors = expressiveSegmentedColors(highlighted = highlighted),
        modifier =
            Modifier
                .fillMaxWidth()
                .then(
                    palette.cardBorder?.let { borderColor ->
                        Modifier.border(1.dp, borderColor, shapes.shape)
                    } ?: Modifier,
                ),
        leadingContent = {
            Box(
                modifier =
                    Modifier
                        .size(40.dp)
                        .alpha(contentAlpha)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(logoColor)),
                contentAlignment = Alignment.Center,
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
        },
        supportingContent =
            if (!summaryText.isNullOrBlank()) {
                {
                    Text(
                        text = summaryText,
                        style = MaterialTheme.typography.bodyMedium,
                        color =
                            if (showExpired) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.alpha(contentAlpha),
                    )
                }
            } else {
                null
            },
        trailingContent =
            when {
                showExpired -> {
                    {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(32.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_warning_white_24dp),
                                    contentDescription = stringResource(R.string.tracker_session_expired),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
                isLogged -> {
                    {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(32.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_done_24dp),
                                    contentDescription = stringResource(R.string.successfully_logged_in),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
                else -> null
            },
        content = {
            Text(
                text = stringResource(service.nameRes()),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.alpha(contentAlpha),
            )
        },
    )
}

internal fun enhancedSourceLabel(service: TrackService): String? =
    when (service.id) {
        TrackManager.KOMGA -> "Komga"
        TrackManager.KAVITA -> "Kavita"
        TrackManager.SUWAYOMI -> "Suwayomi (Tachidesk)"
        else -> null
    }
