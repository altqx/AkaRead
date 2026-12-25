package app.akaread.ui.setting

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.preference.PreferenceGroup
import androidx.preference.PreferenceManager
import androidx.preference.PreferenceScreen
import com.fredporciuncula.flow.preferences.FlowSharedPreferences
import app.akaread.R
import app.akaread.data.preference.TypeSafeSharedPreferences
import app.akaread.data.preference.asImmediateFlowIn
import app.akaread.data.track.EnhancedTrackService
import app.akaread.data.track.TrackManager
import app.akaread.data.track.TrackPreferences
import app.akaread.data.track.TrackService
import app.akaread.data.track.anilist.AnilistApi
import app.akaread.data.track.bangumi.BangumiApi
import app.akaread.data.track.comick.ComickApi
import app.akaread.data.track.hikka.HikkaApi
import app.akaread.data.track.kitsu.Kitsu
import app.akaread.data.track.mangabaka.MangaBaka
import app.akaread.data.track.mangabaka.MangaBakaApi
import app.akaread.data.track.model.AutoTrackState
import app.akaread.data.track.myanimelist.MyAnimeListApi
import app.akaread.data.track.shikimori.ShikimoriApi
import app.akaread.source.SourceManager
import app.akaread.di.AppGraph
import app.akaread.di.fromAppGraph
import app.akaread.ui.setting.compose.ComposeSettingsController
import app.akaread.ui.setting.compose.trackingsettings.TrackingScreen
import app.akaread.ui.setting.compose.trackingsettings.enhancedSourceLabel
import app.akaread.util.system.launchIO
import app.akaread.util.system.openInBrowser
import app.akaread.util.system.toast
import app.akaread.util.view.snack
import app.akaread.widget.preference.TrackLoginDialog
import app.akaread.widget.preference.TrackLogoutDialog
import app.akaread.widget.preference.TrackerPreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.akaread.data.preference.PreferenceKeys as Keys

class SettingsTrackingController :
    ComposeSettingsController(),
    TrackLoginDialog.Listener,
    TrackLogoutDialog.Listener {
    override val settingsTitleRes: Int = R.string.tracking

    private val trackManager: TrackManager by fromAppGraph { it.trackManager }
    val trackPreferences: TrackPreferences by fromAppGraph { it.trackPreferences }
    private val sourceManager: SourceManager by fromAppGraph { it.sourceManager }

    private val flowPrefs by lazy {
        FlowSharedPreferences(
            TypeSafeSharedPreferences(PreferenceManager.getDefaultSharedPreferences(preferences.context)),
        )
    }
    private val autoUpdateTrackPref by lazy { flowPrefs.getBoolean(Keys.autoUpdateTrack, true) }
    private val autoUpdateTrackOnMarkReadPref by lazy { preferences.autoUpdateTrackOnMarkRead() }
    private val twowaySyncTrackingPref by lazy { flowPrefs.getBoolean(Keys.twowaySyncTracking, false) }
    private val autoBindTrackersPref by lazy { preferences.autoBindTrackers() }

    @Composable
    override fun ComposeContent() {
        LaunchedEffect(Unit) {
            refreshLoggedInUsers()
        }
        val catalogueSources by
            sourceManager.catalogueSources.collectAsState(initial = sourceManager.getCatalogueSources())
        val enhancedServices =
            remember {
                trackManager.services.filter { it is EnhancedTrackService }
            }
        val availableEnhancedIds =
            remember(catalogueSources, enhancedServices) {
                enhancedServices
                    .filter { service ->
                        service is EnhancedTrackService && catalogueSources.any { service.accept(it) }
                    }.map { it.id }
                    .toSet()
            }
        TrackingScreen(
            autoUpdateTrack = autoUpdateTrackPref,
            autoUpdateTrackOnMarkRead = autoUpdateTrackOnMarkReadPref,
            twowaySyncTracking = twowaySyncTrackingPref,
            autoBindTrackers = autoBindTrackersPref,
            services =
                listOf(
                    trackManager.myAnimeList,
                    trackManager.aniList,
                    trackManager.kitsu,
                    trackManager.mangaUpdates,
                    trackManager.shikimori,
                    trackManager.bangumi,
                    trackManager.hikka,
                    trackManager.mangaBaka,
                    trackManager.comick,
                    trackManager.yamtrack,
                ),
            aniList = trackManager.aniList,
            kitsu = trackManager.kitsu,
            mangaBaka = trackManager.mangaBaka,
            enhancedServices = enhancedServices,
            availableEnhancedIds = availableEnhancedIds,
            preferences = preferences,
            onServiceClick = ::onServiceClick,
            onAniListScoringClick = ::onAniListScoringClick,
            contentPadding = contentPaddingValues(),
        )
    }

    private fun refreshLoggedInUsers() {
        viewScope.launchIO {
            trackManager.services
                .filter { it.isLogged && it !is EnhancedTrackService }
                .forEach { service ->
                    launch { service.refreshUser() }
                }
        }
    }

    private fun onServiceClick(service: TrackService) {
        if (service is EnhancedTrackService) {
            if (service.isLogged) {
                service.logout()
            } else if (sourceManager.getCatalogueSources().any { service.accept(it) }) {
                service.loginNoop()
            } else {
                val sourceLabel = enhancedSourceLabel(service) ?: return
                activity?.toast(
                    activity?.getString(R.string.enhanced_tracker_source_required, sourceLabel),
                )
            }
            return
        }

        if (service.isAuthExpired) {
            login(service)
        } else if (service.isLogged) {
            val dialog = TrackLogoutDialog(service)
            dialog.targetController = this@SettingsTrackingController
            dialog.showDialog(hostRouter)
        } else {
            login(service)
        }
    }

    private fun login(service: TrackService) {
        when (service) {
            trackManager.myAnimeList ->
                activity?.openInBrowser(
                    MyAnimeListApi.authUrl(),
                    trackManager.myAnimeList.getLogoColor(),
                    true,
                )
            trackManager.aniList ->
                activity?.openInBrowser(
                    AnilistApi.authUrl(),
                    trackManager.aniList.getLogoColor(),
                    true,
                )
            trackManager.kitsu -> {
                val dialog = TrackLoginDialog(trackManager.kitsu, R.string.email)
                dialog.targetController = this@SettingsTrackingController
                dialog.showDialog(hostRouter)
            }
            trackManager.mangaUpdates -> {
                val dialog = TrackLoginDialog(trackManager.mangaUpdates, R.string.username)
                dialog.targetController = this@SettingsTrackingController
                dialog.showDialog(hostRouter)
            }
            trackManager.shikimori ->
                activity?.openInBrowser(
                    ShikimoriApi.authUrl(),
                    trackManager.shikimori.getLogoColor(),
                    true,
                )
            trackManager.bangumi ->
                activity?.openInBrowser(
                    BangumiApi.authUrl(),
                    trackManager.bangumi.getLogoColor(),
                    true,
                )
            trackManager.hikka ->
                activity?.openInBrowser(
                    HikkaApi.authUrl(),
                    trackManager.hikka.getLogoColor(),
                    true,
                )
            trackManager.mangaBaka ->
                activity?.openInBrowser(
                    MangaBakaApi.authUrl(),
                    trackManager.mangaBaka.getLogoColor(),
                    true,
                )
            trackManager.comick ->
                activity?.openInBrowser(
                    ComickApi.authUrl(),
                    trackManager.comick.getLogoColor(),
                    true,
                )
            trackManager.yamtrack -> {
                val dialog =
                    TrackLoginDialog(
                        service = trackManager.yamtrack,
                        usernameLabelRes = R.string.couch_yamtrack_host_url,
                        passwordLabelRes = R.string.couch_yamtrack_api_token,
                    )
                dialog.targetController = this@SettingsTrackingController
                dialog.showDialog(hostRouter)
            }
            else -> Unit
        }
    }

    private fun onAniListScoringClick() {
        viewScope.launchIO {
            val (result, error) = trackManager.aniList.updatingScoring()
            withContext(Dispatchers.Main) {
                val hostView = view ?: return@withContext
                if (result) {
                    hostView.snack(R.string.scoring_type_updated)
                } else {
                    hostView.snack(
                        hostView.context.getString(
                            R.string.could_not_update_scoring_,
                            error?.localizedMessage.orEmpty(),
                        ),
                    )
                }
            }
        }
    }

    // SettingsSearchHelper indexes this preference tree; the Compose UI above does not build it.
    override fun setupPreferenceScreen(screen: PreferenceScreen) =
        screen.apply {
            titleRes = R.string.tracking

            switchPreference {
                key = Keys.autoUpdateTrack
                titleRes = R.string.update_tracking_after_reading
                defaultValue = true
            }
            listPreference(activity) {
                key = Keys.autoUpdateTrackOnMarkRead
                titleRes = R.string.update_tracking_marked_read
                entriesRes = AutoTrackState.entries.map { it.titleRes }.toTypedArray()
                entryValues = AutoTrackState.entries.map { it.name }
                defaultValue = AutoTrackState.NEVER.name
            }
            switchPreference {
                key = Keys.twowaySyncTracking
                titleRes = R.string.two_way_sync_tracking
                defaultValue = false
            }
            switchPreference {
                key = Keys.autoBindTrackers
                titleRes = R.string.auto_bind_trackers
                summaryRes = R.string.auto_bind_trackers_summary
                defaultValue = true
            }
            preferenceCategory {
                titleRes = R.string.services

                trackPreference(trackManager.myAnimeList) {
                    activity?.openInBrowser(MyAnimeListApi.authUrl(), trackManager.myAnimeList.getLogoColor(), true)
                }
                trackPreference(trackManager.aniList) {
                    activity?.openInBrowser(AnilistApi.authUrl(), trackManager.aniList.getLogoColor(), true)
                }
                preference {
                    key = "update_anilist_scoring"
                    isPersistent = false
                    isIconSpaceReserved = true
                    title = context.getString(R.string.update_tracking_scoring_type, context.getString(R.string.anilist))

                    preferences
                        .getStringPref(trackManager.aniList.getUsername())
                        .asImmediateFlowIn(viewScope) {
                            isVisible = it.isNotEmpty()
                        }

                    onClick {
                        viewScope.launchIO {
                            val (result, error) = trackManager.aniList.updatingScoring()
                            withContext(Dispatchers.Main) {
                                if (result) {
                                    view?.snack(R.string.scoring_type_updated)
                                } else {
                                    view?.snack(
                                        context.getString(
                                            R.string.could_not_update_scoring_,
                                            error?.localizedMessage.orEmpty(),
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }
                trackPreference(trackManager.kitsu) {
                    val dialog = TrackLoginDialog(trackManager.kitsu, R.string.email)
                    dialog.targetController = this@SettingsTrackingController
                    dialog.showDialog(router)
                }
                listPreference(activity) {
                    key = "kitsu_score_type"
                    titleRes = R.string.kitsu_score_type
                    entriesRes =
                        arrayOf(
                            R.string.kitsu_score_simple,
                            R.string.kitsu_score_regular,
                            R.string.kitsu_score_advanced,
                        )
                    entryValues =
                        listOf(
                            Kitsu.RATING_SIMPLE,
                            Kitsu.RATING_REGULAR,
                            Kitsu.RATING_ADVANCED,
                        )
                    defaultValue = Kitsu.RATING_ADVANCED

                    preferences
                        .getStringPref(TrackPreferences.trackUsername(trackManager.kitsu.id))
                        .asImmediateFlowIn(viewScope) {
                            isVisible = it.isNotEmpty()
                        }
                }
                trackPreference(trackManager.mangaUpdates) {
                    val dialog = TrackLoginDialog(trackManager.mangaUpdates, R.string.username)
                    dialog.targetController = this@SettingsTrackingController
                    dialog.showDialog(router)
                }
                trackPreference(trackManager.shikimori) {
                    activity?.openInBrowser(ShikimoriApi.authUrl(), trackManager.shikimori.getLogoColor(), true)
                }
                trackPreference(trackManager.bangumi) {
                    activity?.openInBrowser(BangumiApi.authUrl(), trackManager.bangumi.getLogoColor(), true)
                }
                trackPreference(trackManager.hikka) {
                    activity?.openInBrowser(HikkaApi.authUrl(), trackManager.hikka.getLogoColor(), true)
                }
                trackPreference(trackManager.mangaBaka) {
                    activity?.openInBrowser(MangaBakaApi.authUrl(), trackManager.mangaBaka.getLogoColor(), true)
                }
                trackPreference(trackManager.comick) {
                    activity?.openInBrowser(ComickApi.authUrl(), trackManager.comick.getLogoColor(), true)
                }
                trackPreference(trackManager.yamtrack) {
                    val dialog =
                        TrackLoginDialog(
                            service = trackManager.yamtrack,
                            usernameLabelRes = R.string.couch_yamtrack_host_url,
                            passwordLabelRes = R.string.couch_yamtrack_api_token,
                        )
                    dialog.targetController = this@SettingsTrackingController
                    dialog.showDialog(router)
                }
                listPreference(activity) {
                    key = "mangabaka_default_status"
                    titleRes = R.string.mangabaka_default_status
                    entriesRes =
                        arrayOf(
                            R.string.plan_to_read,
                            R.string.considering,
                        )
                    entryValues =
                        listOf(
                            MangaBaka.PREF_PTR,
                            MangaBaka.PREF_CONSIDERING,
                        )
                    defaultValue = MangaBaka.PREF_PTR

                    preferences
                        .getStringPref(TrackPreferences.trackUsername(trackManager.mangaBaka.id))
                        .asImmediateFlowIn(viewScope) {
                            isVisible = it.isNotEmpty()
                        }
                }
                infoPreference(R.string.tracking_info)
            }
            preferenceCategory {
                titleRes = R.string.enhanced_services
                val sourceManager = AppGraph.get().sourceManager
                val enhancedTrackers =
                    trackManager.services
                        .filter { service ->
                            if (service !is EnhancedTrackService) return@filter false
                            sourceManager.getCatalogueSources().any { service.accept(it) }
                        }
                enhancedTrackers.forEach { trackPreference(it) }
                infoPreference(R.string.enhanced_tracking_info)
            }
        }

    private inline fun PreferenceGroup.trackPreference(
        service: TrackService,
        crossinline login: () -> Unit = { },
    ): TrackerPreference =
        add(
            TrackerPreference(context).apply {
                key = trackPreferences.trackUsername(service).key()
                title = context.getString(service.nameRes())
                iconRes = service.getLogo()
                iconColor = service.getLogoColor()
                onClick {
                    if (service.isLogged) {
                        if (service is EnhancedTrackService) {
                            service.logout()
                            updatePreference(service)
                        } else {
                            val dialog = TrackLogoutDialog(service)
                            dialog.targetController = this@SettingsTrackingController
                            dialog.showDialog(router)
                        }
                    } else {
                        if (service is EnhancedTrackService) {
                            service.loginNoop()
                            updatePreference(service)
                        } else {
                            login()
                        }
                    }
                }
            },
        )

    private fun updatePreference(service: TrackService) {
        val pref = findPreference(trackPreferences.trackUsername(service).key()) as? TrackerPreference
        pref?.notifyChanged()
    }

    override fun trackLoginDialogClosed(service: TrackService) = Unit

    override fun trackLogoutDialogClosed(service: TrackService) = Unit
}
