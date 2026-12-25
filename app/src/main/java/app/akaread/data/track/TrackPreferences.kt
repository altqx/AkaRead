package app.akaread.data.track

import app.akaread.data.preference.Preference
import app.akaread.data.preference.PreferenceKeys
import app.akaread.data.preference.PreferenceStore
import app.akaread.data.preference.getEnum
import app.akaread.data.track.anilist.Anilist
import app.akaread.data.track.kitsu.Kitsu
import app.akaread.data.track.mangabaka.MangaBaka
import app.akaread.data.track.model.AutoTrackState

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

        internal fun trackPassword(syncId: Int) = Preference.privateKey("pref_mangasync_password_$syncId")

        private fun trackToken(syncId: Int) = Preference.privateKey("track_token_$syncId")
    }
}
