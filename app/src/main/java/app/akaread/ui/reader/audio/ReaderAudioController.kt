package app.akaread.ui.reader.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import app.akaread.ui.reader.loader.HttpPageLoader
import app.akaread.ui.reader.loader.PageLoader
import app.akaread.ui.reader.model.ReaderChapter
import app.akaread.ui.reader.model.ReaderPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.io.IOException

class ReaderAudioController(
    context: Context,
) {
    private val audioManager = context.applicationContext.getSystemService(AudioManager::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val audioAttributes =
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()

    private val audioFocusListener =
        AudioManager.OnAudioFocusChangeListener { focusChange ->
            scope.launch {
                handleAudioFocusChange(focusChange)
            }
        }

    private val audioFocusRequest =
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(audioAttributes)
            .setWillPauseWhenDucked(false)
            .setOnAudioFocusChangeListener(audioFocusListener)
            .build()

    private var isEnabled = true
    private var isMuted = false
    private var masterVolume = DEFAULT_VOLUME
    private var isActivityPaused = false
    private var isReleased = false
    private var isDucked = false
    private var pausedForTransientFocusLoss = false
    private var hasAudioFocus = false

    private var currentTrackId: String? = null
    private var pendingTrackId: String? = null
    private var pendingTrackVolumeMultiplier = 1f
    private var pendingTrackLoop = true
    private var currentTrackVolumeMultiplier = 1f
    private var currentTrackLoop = true
    private var lastPage: ReaderPage? = null
    private var lastSfxPageKey: String? = null

    private var bgmPlayer: MediaPlayer? = null
    private val activeSfxPlayers = mutableSetOf<MediaPlayer>()
    private var bgmTransitionJob: Job? = null
    private var sfxJob: Job? = null

    fun onPageSelected(page: ReaderPage) {
        if (isReleased) return
        lastPage = page
        val loader = page.chapter.pageLoader
        val cue = resolvePageAudioState(page.index, page.pageFileName, page.musicKey, loader?.audioManifest)

        if (!isEnabled || isMuted || isActivityPaused) {
            if (cue.bgmKey == null) {
                currentTrackId = null
            }
            return
        }

        val nextTrackId = cue.bgmKey?.let { canonicalTrackId(loader, it) }
        if (nextTrackId != null && nextTrackId == pendingTrackId && bgmTransitionJob?.isActive == true) {
            pendingTrackVolumeMultiplier = cue.bgmVolumeMultiplier
            pendingTrackLoop = cue.bgmLoop
        } else {
            when (computeTrackTransition(currentTrackId, nextTrackId)) {
                TrackTransition.KeepPlaying -> {
                    if (pendingTrackId != null && pendingTrackId != nextTrackId) {
                        bgmTransitionJob?.cancel()
                        bgmTransitionJob = null
                        pendingTrackId = null
                    }
                    currentTrackVolumeMultiplier = cue.bgmVolumeMultiplier
                    currentTrackLoop = cue.bgmLoop
                    bgmPlayer?.let { player ->
                        runCatching { player.isLooping = cue.bgmLoop }
                        applyBgmVolume()
                        if (!pausedForTransientFocusLoss && !isPlayerPlaying(player) && requestAudioFocus()) {
                            safeStart(player)
                        }
                    } ?: run {
                        val key = cue.bgmKey
                        if (key != null && loader != null && nextTrackId != null) {
                            startTrackTransition(page, loader, key, nextTrackId, cue.bgmVolumeMultiplier, cue.bgmLoop)
                        }
                    }
                }
                is TrackTransition.Switch -> {
                    val key = cue.bgmKey
                    if (key != null && loader != null && nextTrackId != null) {
                        startTrackTransition(page, loader, key, nextTrackId, cue.bgmVolumeMultiplier, cue.bgmLoop)
                    }
                }
                TrackTransition.Stop -> {
                    fadeOutAndStopBgm()
                }
            }
        }

        val sfxPageKey = "${page.chapter.chapter.id ?: page.chapter.chapter.url}:${page.index}"
        if (cue.sfxKeys.isNotEmpty() && loader != null && sfxPageKey != lastSfxPageKey) {
            lastSfxPageKey = sfxPageKey
            playSfxCues(page, loader, cue.sfxKeys)
        } else if (cue.sfxKeys.isEmpty()) {
            lastSfxPageKey = sfxPageKey
        }
    }

    fun onChapterChanged(chapter: ReaderChapter?) {
        if (isReleased) return
        val hasAudio = chapter?.let { ch -> ch.pageLoader?.hasAudio(ch.pages.orEmpty()) == true } == true
        if (!hasAudio) {
            lastSfxPageKey = null
            fadeOutAndStopBgm()
        }
    }

    fun setEnabled(enabled: Boolean) {
        if (isReleased || isEnabled == enabled) return
        isEnabled = enabled
        if (!enabled) {
            stopAllImmediately()
            abandonAudioFocus()
        } else if (!isActivityPaused && !isMuted) {
            lastPage?.let(::onPageSelected)
        }
    }

    fun setMuted(muted: Boolean) {
        if (isReleased || isMuted == muted) return
        isMuted = muted
        if (muted) {
            pendingTrackId = null
            bgmTransitionJob?.cancel()
            bgmTransitionJob = null
            bgmPlayer?.let(::safePause)
            releaseAllSfx()
            abandonAudioFocus()
        } else if (!isActivityPaused && isEnabled) {
            val page = lastPage
            if (page != null) {
                onPageSelected(page)
            } else {
                val player = bgmPlayer
                if (player != null && currentTrackId != null && requestAudioFocus()) {
                    applyBgmVolume()
                    safeStart(player)
                }
            }
        }
    }

    fun setVolume(volume: Float) {
        if (isReleased) return
        masterVolume = volume.coerceIn(0f, 1f)
        applyBgmVolume()
    }

    fun onPause() {
        if (isReleased) return
        isActivityPaused = true
        pausedForTransientFocusLoss = false
        pendingTrackId = null
        bgmTransitionJob?.cancel()
        bgmTransitionJob = null
        bgmPlayer?.let(::safePause)
        releaseAllSfx()
        abandonAudioFocus()
    }

    fun onResume() {
        if (isReleased) return
        isActivityPaused = false
        pausedForTransientFocusLoss = false
        if (!isEnabled || isMuted) return
        val page = lastPage
        if (page != null) {
            onPageSelected(page)
        } else {
            val player = bgmPlayer
            if (player != null && currentTrackId != null && requestAudioFocus()) {
                applyBgmVolume()
                safeStart(player)
            }
        }
    }

    fun release() {
        if (isReleased) return
        isReleased = true
        bgmTransitionJob?.cancel()
        bgmTransitionJob = null
        sfxJob?.cancel()
        sfxJob = null
        stopAllImmediately()
        abandonAudioFocus()
        lastPage = null
        scope.cancel()
    }

    private fun startTrackTransition(
        page: ReaderPage,
        loader: PageLoader,
        trackKey: String,
        nextTrackId: String,
        volumeMultiplier: Float,
        loop: Boolean,
    ) {
        bgmTransitionJob?.cancel()
        pendingTrackId = nextTrackId
        pendingTrackVolumeMultiplier = volumeMultiplier
        pendingTrackLoop = loop

        bgmTransitionJob =
            scope.launch {
                try {
                    val audioFile = loader.resolveAudioFile(page, trackKey)
                    if (audioFile == null || !isEnabled || isMuted || isActivityPaused || isReleased) {
                        if (audioFile == null && isEnabled && !isMuted && !isActivityPaused && !isReleased) {
                            fadeOutAndStopBgmLocked()
                        }
                        return@launch
                    }

                    val nextPlayer = prepareMediaPlayer(audioFile, pendingTrackLoop) ?: return@launch

                    if (!isEnabled || isMuted || isActivityPaused || isReleased || pendingTrackId != nextTrackId) {
                        safeRelease(nextPlayer)
                        return@launch
                    }

                    if (!requestAudioFocus()) {
                        safeRelease(nextPlayer)
                        return@launch
                    }

                    nextPlayer.setOnErrorListener { mp, what, extra ->
                        Timber.w("Reader BGM MediaPlayer error: what=%d extra=%d", what, extra)
                        if (bgmPlayer === mp) {
                            bgmPlayer = null
                            currentTrackId = null
                        }
                        safeRelease(mp)
                        abandonAudioFocusIfIdle()
                        true
                    }
                    nextPlayer.setOnCompletionListener { mp ->
                        if (!currentTrackLoop && bgmPlayer === mp) {
                            abandonAudioFocusIfIdle()
                        }
                    }

                    safeSetVolume(nextPlayer, 0f)
                    runCatching { nextPlayer.isLooping = pendingTrackLoop }
                    if (!safeStart(nextPlayer)) {
                        safeRelease(nextPlayer)
                        abandonAudioFocusIfIdle()
                        return@launch
                    }

                    val outgoingPlayer = bgmPlayer
                    val outgoingStart = effectiveBgmVolume()
                    bgmPlayer = nextPlayer
                    currentTrackId = nextTrackId
                    currentTrackVolumeMultiplier = pendingTrackVolumeMultiplier
                    currentTrackLoop = pendingTrackLoop
                    pausedForTransientFocusLoss = false

                    if (outgoingPlayer != null) {
                        try {
                            val stepDelay = FADE_DURATION_MS / FADE_STEPS
                            for (step in 1..FADE_STEPS) {
                                delay(stepDelay)
                                val fraction = step.toFloat() / FADE_STEPS
                                safeSetVolume(outgoingPlayer, (outgoingStart * (1f - fraction)).coerceIn(0f, 1f))
                                safeSetVolume(nextPlayer, (effectiveBgmVolume() * fraction).coerceIn(0f, 1f))
                            }
                        } finally {
                            safeStopAndRelease(outgoingPlayer)
                        }
                    } else {
                        val stepDelay = FADE_DURATION_MS / FADE_STEPS
                        for (step in 1..FADE_STEPS) {
                            delay(stepDelay)
                            val fraction = step.toFloat() / FADE_STEPS
                            safeSetVolume(nextPlayer, (effectiveBgmVolume() * fraction).coerceIn(0f, 1f))
                        }
                    }
                    applyBgmVolume()
                } finally {
                    if (pendingTrackId == nextTrackId) {
                        pendingTrackId = null
                    }
                }
            }
    }

    private fun fadeOutAndStopBgm() {
        pendingTrackId = null
        bgmTransitionJob?.cancel()
        bgmTransitionJob =
            scope.launch {
                fadeOutAndStopBgmLocked()
            }
    }

    private suspend fun fadeOutAndStopBgmLocked() {
        currentTrackId = null
        pausedForTransientFocusLoss = false
        val player = bgmPlayer ?: run {
            abandonAudioFocusIfIdle()
            return
        }
        bgmPlayer = null
        val startVol = effectiveBgmVolume()
        try {
            if (isPlayerPlaying(player) && startVol > 0f) {
                val stepDelay = FADE_DURATION_MS / FADE_STEPS
                for (step in 1..FADE_STEPS) {
                    delay(stepDelay)
                    val remaining = 1f - (step.toFloat() / FADE_STEPS)
                    safeSetVolume(player, (startVol * remaining).coerceIn(0f, 1f))
                }
            }
        } finally {
            safeStopAndRelease(player)
            abandonAudioFocusIfIdle()
        }
    }

    private fun playSfxCues(
        page: ReaderPage,
        loader: PageLoader,
        sfxCues: List<SfxCue>,
    ) {
        sfxJob?.cancel()
        sfxJob =
            scope.launch {
                for (sfxCue in sfxCues) {
                    if (!isEnabled || isMuted || isActivityPaused || isReleased) break
                    val audioFile = loader.resolveAudioFile(page, sfxCue.trackPath) ?: continue
                    val player = prepareMediaPlayer(audioFile, looping = false) ?: continue
                    if (!isEnabled || isMuted || isActivityPaused || isReleased) {
                        safeRelease(player)
                        break
                    }
                    if (!requestAudioFocus()) {
                        safeRelease(player)
                        break
                    }
                    val duckFactor = if (isDucked) DUCK_VOLUME_FACTOR else 1f
                    val volume = (masterVolume * sfxCue.volume * duckFactor).coerceIn(0f, 1f)
                    safeSetVolume(player, volume)
                    activeSfxPlayers.add(player)
                    player.setOnCompletionListener { mp ->
                        activeSfxPlayers.remove(mp)
                        safeRelease(mp)
                        abandonAudioFocusIfIdle()
                    }
                    player.setOnErrorListener { mp, what, extra ->
                        Timber.w("Reader SFX MediaPlayer error: what=%d extra=%d", what, extra)
                        activeSfxPlayers.remove(mp)
                        safeRelease(mp)
                        abandonAudioFocusIfIdle()
                        true
                    }
                    if (!safeStart(player)) {
                        activeSfxPlayers.remove(player)
                        safeRelease(player)
                    }
                }
            }
    }

    private suspend fun prepareMediaPlayer(
        file: File,
        looping: Boolean,
    ): MediaPlayer? =
        withContext(Dispatchers.IO) {
            var player: MediaPlayer? = null
            try {
                val created = MediaPlayer()
                player = created
                created.setAudioAttributes(audioAttributes)
                created.isLooping = looping
                created.setDataSource(file.absolutePath)
                created.prepare()
                if (!isActive) {
                    safeRelease(created)
                    player = null
                    throw CancellationException()
                }
                created
            } catch (e: CancellationException) {
                player?.let(::safeRelease)
                throw e
            } catch (e: IOException) {
                Timber.w(e, "Failed to prepare reader audio file %s", file.name)
                player?.let(::safeRelease)
                null
            } catch (e: IllegalStateException) {
                Timber.w(e, "Illegal state preparing reader audio file %s", file.name)
                player?.let(::safeRelease)
                null
            } catch (e: Throwable) {
                if (e is VirtualMachineError) throw e
                Timber.w(e, "Unexpected error preparing reader audio file %s", file.name)
                player?.let(::safeRelease)
                null
            }
        }

    private fun handleAudioFocusChange(focusChange: Int) {
        if (isReleased) return
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                hasAudioFocus = false
                isDucked = false
                pausedForTransientFocusLoss = false
                pendingTrackId = null
                bgmTransitionJob?.cancel()
                bgmTransitionJob = null
                bgmPlayer?.let(::safePause)
                releaseAllSfx()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                isDucked = false
                val player = bgmPlayer
                if (player != null && isPlayerPlaying(player)) {
                    safePause(player)
                    pausedForTransientFocusLoss = true
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                isDucked = true
                applyBgmVolume()
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                hasAudioFocus = true
                isDucked = false
                applyBgmVolume()
                if (pausedForTransientFocusLoss && !isActivityPaused && isEnabled && !isMuted) {
                    pausedForTransientFocusLoss = false
                    bgmPlayer?.let(::safeStart)
                }
            }
        }
    }

    private fun requestAudioFocus(): Boolean {
        if (hasAudioFocus) return true
        val manager = audioManager ?: return true
        val granted =
            runCatching {
                manager.requestAudioFocus(audioFocusRequest) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            }.getOrDefault(false)
        hasAudioFocus = granted
        return granted
    }

    private fun abandonAudioFocus() {
        if (!hasAudioFocus) return
        hasAudioFocus = false
        isDucked = false
        runCatching {
            audioManager?.abandonAudioFocusRequest(audioFocusRequest)
        }
    }

    private fun abandonAudioFocusIfIdle() {
        val bgmPlaying = bgmPlayer?.let(::isPlayerPlaying) == true
        if (!bgmPlaying && activeSfxPlayers.isEmpty()) {
            abandonAudioFocus()
        }
    }

    private fun effectiveBgmVolume(): Float {
        if (!isEnabled || isMuted) return 0f
        val duckFactor = if (isDucked) DUCK_VOLUME_FACTOR else 1f
        return (masterVolume * currentTrackVolumeMultiplier * duckFactor).coerceIn(0f, 1f)
    }

    private fun applyBgmVolume() {
        val player = bgmPlayer ?: return
        safeSetVolume(player, effectiveBgmVolume())
    }

    private fun stopAllImmediately() {
        pendingTrackId = null
        bgmTransitionJob?.cancel()
        bgmTransitionJob = null
        sfxJob?.cancel()
        sfxJob = null
        bgmPlayer?.let(::safeStopAndRelease)
        bgmPlayer = null
        currentTrackId = null
        pausedForTransientFocusLoss = false
        releaseAllSfx()
    }

    private fun releaseAllSfx() {
        val players = activeSfxPlayers.toList()
        activeSfxPlayers.clear()
        players.forEach(::safeStopAndRelease)
    }

    private fun canonicalTrackId(
        loader: PageLoader?,
        trackKey: String,
    ): String =
        if (loader is HttpPageLoader) {
            "http:$trackKey"
        } else {
            "${System.identityHashCode(loader)}:$trackKey"
        }

    private fun isPlayerPlaying(player: MediaPlayer): Boolean =
        try {
            player.isPlaying
        } catch (_: IllegalStateException) {
            false
        }

    private fun safeStart(player: MediaPlayer): Boolean =
        try {
            player.start()
            true
        } catch (e: IllegalStateException) {
            Timber.w(e, "Failed to start reader MediaPlayer")
            false
        }

    private fun safePause(player: MediaPlayer) {
        try {
            if (player.isPlaying) {
                player.pause()
            }
        } catch (e: IllegalStateException) {
            Timber.w(e, "Failed to pause reader MediaPlayer")
        }
    }

    private fun safeSetVolume(
        player: MediaPlayer,
        volume: Float,
    ) {
        try {
            val clamped = volume.coerceIn(0f, 1f)
            player.setVolume(clamped, clamped)
        } catch (e: IllegalStateException) {
            Timber.w(e, "Failed to set volume on reader MediaPlayer")
        }
    }

    private fun safeStopAndRelease(player: MediaPlayer) {
        try {
            if (player.isPlaying) {
                player.stop()
            }
        } catch (_: IllegalStateException) {
        }
        safeRelease(player)
    }

    private fun safeRelease(player: MediaPlayer) {
        try {
            player.reset()
        } catch (_: Throwable) {
        }
        try {
            player.release()
        } catch (_: Throwable) {
        }
    }

    private companion object {
        const val DEFAULT_VOLUME = 0.8f
        const val DUCK_VOLUME_FACTOR = 0.25f
        const val FADE_DURATION_MS = 200L
        const val FADE_STEPS = 8
    }
}
