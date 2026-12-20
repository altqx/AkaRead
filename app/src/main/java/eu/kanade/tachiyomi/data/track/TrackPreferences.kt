package eu.kanade.tachiyomi.data.track

import eu.kanade.tachiyomi.data.preference.Preference
import eu.kanade.tachiyomi.data.preference.PreferenceKeys
import eu.kanade.tachiyomi.data.preference.PreferenceStore
import eu.kanade.tachiyomi.data.preference.getEnum
import eu.kanade.tachiyomi.data.track.anilist.Anilist
import eu.kanade.tachiyomi.data.track.kitsu.Kitsu
import eu.kanade.tachiyomi.data.track.mangabaka.MangaBaka
import eu.kanade.tachiyomi.data.track.model.AutoTrackState

class TrackPreferences(
    private val preferenceStore: PreferenceStore,
) {
    fun trackUsername(sync: TrackService) = preferenceStore.getString(trackUsername(sync.id), "")

    fun trackDisplayUsername(sync: TrackService) = preferenceStore.getString(trackDisplayUsername(sync.id), "")

    fun trackAuthExpired(sync: TrackService) = preferenceStore.getBoolean(trackAuthExpired(sync.id), false)

    fun trackPassword(sync: TrackService) = preferenceStore.getString(trackPassword(sync.id), "")

    fun setCredentials(
        sync: TrackService,
        username: String,
        password: String,
    ) {
        trackUsername(sync).set(username)
        trackPassword(sync).set(password)
        trackAuthExpired(sync).set(false)
        if (username.isEmpty() && password.isEmpty()) {
            trackDisplayUsername(sync).delete()
        }
    }

    fun trackToken(sync: TrackService) = preferenceStore.getString(trackToken(sync.id), "")

    fun anilistScoreType() = preferenceStore.getString("anilist_score_type", Anilist.POINT_10)

    fun kitsuScoreType() = preferenceStore.getString("kitsu_score_type", Kitsu.RATING_ADVANCED)

    fun mangabakaDefaultStatus() = preferenceStore.getString("mangabaka_default_status", MangaBaka.PREF_PTR)

    fun mangabakaScoreType() = preferenceStore.getString("mangabaka_score_type", MangaBaka.STEP_1)

    fun autoUpdateTrack() = preferenceStore.getBoolean("pref_auto_update_manga_sync_key", true)

    fun autoUpdateTrackOnMarkRead() = preferenceStore.getEnum(PreferenceKeys.autoUpdateTrackOnMarkRead, AutoTrackState.NEVER)

    companion object {
        fun trackUsername(syncId: Int) = Preference.privateKey("pref_mangasync_username_$syncId")

        fun trackDisplayUsername(syncId: Int) = Preference.privateKey("pref_mangasync_display_username_$syncId")

        fun trackAuthExpired(syncId: Int) = Preference.privateKey("pref_mangasync_auth_expired_$syncId")

        private fun trackPassword(syncId: Int) = Preference.privateKey("pref_mangasync_password_$syncId")

        private fun trackToken(syncId: Int) = Preference.privateKey("track_token_$syncId")
    }
}
