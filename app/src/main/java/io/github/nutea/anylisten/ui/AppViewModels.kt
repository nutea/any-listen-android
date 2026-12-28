package io.github.nutea.anylisten.ui

import io.github.nutea.anylisten.core.playback.playbackOrderKeys
import kotlinx.coroutines.flow.debounce
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import io.github.nutea.anylisten.AnyListenApp
import io.github.nutea.anylisten.BuildConfig
import io.github.nutea.anylisten.R
import io.github.nutea.anylisten.core.data.AppContainer
import io.github.nutea.anylisten.core.data.AppScopes
import io.github.nutea.anylisten.core.data.connection.ConnectionState
import io.github.nutea.anylisten.core.data.gateway.UrlNormalizer
import io.github.nutea.anylisten.core.data.session.PersistedPlayback
import io.github.nutea.anylisten.core.data.session.StoredSession
import io.github.nutea.anylisten.core.model.AppError
import io.github.nutea.anylisten.core.model.DownloadRecord
import io.github.nutea.anylisten.core.model.DownloadStatus
import io.github.nutea.anylisten.core.model.ErrorKind
import io.github.nutea.anylisten.core.model.LibrarySnapshot
import io.github.nutea.anylisten.core.model.LibraryBrowse
import io.github.nutea.anylisten.core.model.LocalAssetItem
import io.github.nutea.anylisten.core.model.LocalInventory
import io.github.nutea.anylisten.core.model.Lyrics
import io.github.nutea.anylisten.core.model.PlayLater
import io.github.nutea.anylisten.core.model.PlaybackMode
import io.github.nutea.anylisten.core.model.Playlist
import io.github.nutea.anylisten.core.model.PlaylistEdit
import io.github.nutea.anylisten.core.model.LyricTiming
import io.github.nutea.anylisten.core.model.TrackSort
import io.github.nutea.anylisten.core.model.TrackSortField
import io.github.nutea.anylisten.core.model.ProtocolConstants
import io.github.nutea.anylisten.core.model.RepeatMode
import io.github.nutea.anylisten.core.model.ServerProfile
import io.github.nutea.anylisten.core.model.StorageSummary
import io.github.nutea.anylisten.core.model.Track
import io.github.nutea.anylisten.core.model.ThemeMode
import io.github.nutea.anylisten.ui.screens.LocalBatchAction
import io.github.nutea.anylisten.core.model.TrackIdentity
import io.github.nutea.anylisten.core.playback.PendingPlayback
import io.github.nutea.anylisten.core.playback.PlaybackService
import io.github.nutea.anylisten.core.playback.removeQueuedTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.stateIn
import io.github.nutea.anylisten.core.model.PlayerStyle
import io.github.nutea.anylisten.core.model.SleepTimerState
import io.github.nutea.anylisten.core.model.AudioInfo
import io.github.nutea.anylisten.core.model.QueueReorder
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

data class ConnectUiState(
    val url: String = "",
    val password: String = "",
    val busy: Boolean = false,
    val error: String? = null,
    val helloOk: Boolean? = null,
)

data class LibraryUiState(
    val snapshot: LibrarySnapshot = LibrarySnapshot(emptyList(), emptyMap(), 0L, offline = false),
    val error: String? = null,
    val query: String = "",
    val selected: Playlist? = null,
    val filtered: List<Track> = emptyList(),
    val playlistBusy: Boolean = false,
    val playlistError: String? = null,
    val playlistEditSuccess: Int = 0,
    val pendingAdd: List<Track>? = null,
    val pendingMoveFrom: String? = null,
    val pendingDownload: List<Track>? = null,
    val status: String? = null,
    val sort: TrackSortField = TrackSortField.TITLE,
    val sortAscending: Boolean = true,
    val loaded: Boolean = false,
)

internal data class LocalInventoryUiState(
    val downloaded: List<LocalAssetItem>,
    val cached: List<LocalAssetItem>,
    val verifiedKeys: Set<String>,
) {
    // Build this once on the inventory worker. Checking each result against
    // the filesystem while composing or starting a large queue blocks scrolling.
    val playableKeys = (downloaded.asSequence() + cached.asSequence())
        .filter { it.completeness.audioReady }.map { it.cacheKey }.toSet()
}

data class PlayerUiState(
    val track: Track? = null,
    val lyrics: Lyrics? = null,
    val lyricOffsetMs: Long = 0,
    val showTranslation: Boolean = true,
    val showRomanization: Boolean = true,
    val karaokeEnabled: Boolean = true,
    val positionSampleTimeMs: Long = 0,
    val playbackSpeed: Float = 1f,
    val queue: List<Track> = emptyList(),
    val error: String? = null,
    val isPlaying: Boolean = false,
    val playWhenReady: Boolean = false,
    val isBuffering: Boolean = false,
    val availableOffline: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffled: Boolean = false,
    val playbackOrder: List<String> = emptyList(),
    val repeat: RepeatMode = RepeatMode.ALL,
    val laterKeys: List<String> = emptyList(),
    val sleepTimer: SleepTimerState = SleepTimerState(),
    val audioInfo: AudioInfo = AudioInfo(),
    val queueReady: Boolean = false,
)

@OptIn(kotlinx.coroutines.FlowPreview::class)
class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val container: AppContainer = (application as AnyListenApp).container

    val lyricRepair get() = container.gateway.lyricRepair
    val effects = container.settings.audioEffects.stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.Eagerly,
        io.github.nutea.anylisten.core.model.AudioEffectsSettings())
    val effectsState = PlaybackService.audioEffects
    val searchHistory = container.settings.searchHistory.stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.Eagerly, emptyList())
    val listeningStats = container.listening.stats.stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.WhileSubscribed(5000), null)
    fun rememberSearch(query: String) { safeLaunch { container.settings.rememberSearch(query) } }
    fun clearSearchHistory() { safeLaunch { container.settings.clearSearchHistory() } }
    fun setAudioEffects(value: io.github.nutea.anylisten.core.model.AudioEffectsSettings) { safeLaunch { container.settings.setAudioEffects(value) } }
    suspend fun applyLyrics(track: Track, lyrics: Lyrics, server: Boolean) {
        if (server) {
            lyricRepair.save(track, lyrics)
            container.offlineAssets.storeServerLyrics(track, lyrics)
            container.offlineAssets.setLocalLyrics(track, null)
        } else container.offlineAssets.setLocalLyrics(track, lyrics)
        if (_player.value.track?.cacheKey == track.cacheKey) {
            lyricsJob?.cancel()
            _player.update { it.copy(lyrics = lyrics) }
        }
    }
    suspend fun resetLyrics(track: Track, server: Boolean) {
        if (server) lyricRepair.remove(track)
        container.offlineAssets.setLocalLyrics(track, null)
        val lyrics = if (server) {
            val original = container.gateway.resolveLyrics(track)
            container.offlineAssets.storeServerLyrics(track, original)
            original
        } else withContext(Dispatchers.IO) {
            container.offlineAssets.cachedLyrics(track) ?: Lyrics(emptyList(), "")
        }
        if (_player.value.track?.cacheKey == track.cacheKey) _player.update { it.copy(lyrics = lyrics) }
    }
    fun hasLocalLyrics(track: Track) = container.offlineAssets.localLyrics(track) != null
    val musicComments get() = container.comments
    private val _connect = MutableStateFlow(ConnectUiState())
    val connect: StateFlow<ConnectUiState> = _connect.asStateFlow()
    private val _library = MutableStateFlow(LibraryUiState())
    val library: StateFlow<LibraryUiState> = _library.asStateFlow()
    val catalog = library.filter { it.loaded }.map { it.snapshot }
        .distinctUntilChanged { old, new -> old.tracksByPlaylist == new.tracksByPlaylist }
        .map { snapshot -> kotlinx.coroutines.withContext(Dispatchers.Default) {
            io.github.nutea.anylisten.core.model.MusicCatalog.build(snapshot)
        } }.stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.WhileSubscribed(5_000),
            null)
    private val _player = MutableStateFlow(PlayerUiState())
    val player: StateFlow<PlayerUiState> = _player.asStateFlow()
    private val _downloads = MutableStateFlow<List<DownloadRecord>>(emptyList())
    val downloads: StateFlow<List<DownloadRecord>> = _downloads.asStateFlow()
    @Volatile private var downloadsLoaded = false
    private val inventoryLock = Mutex()
    private val _inventory = MutableStateFlow<LocalInventoryUiState?>(null)
    internal val inventory = _inventory.asStateFlow()
    private val _storage = MutableStateFlow(StorageSummary(0, 0, 0))
    val storage: StateFlow<StorageSummary> = _storage.asStateFlow()
    private val _themeMode = MutableStateFlow(ThemeMode.SYSTEM)
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()
    val playerStyle = container.settings.playerStyle.stateIn(viewModelScope,
        kotlinx.coroutines.flow.SharingStarted.Eagerly, PlayerStyle.CLASSIC)
    private val _autoCacheAudio = MutableStateFlow(true)
    val autoCacheAudio: StateFlow<Boolean> = _autoCacheAudio.asStateFlow()
    private val _signedIn = MutableStateFlow(false)
    val signedIn: StateFlow<Boolean> = _signedIn.asStateFlow()
    private val _playerSheet = MutableStateFlow<String?>(null)
    val playerSheet: StateFlow<String?> = _playerSheet.asStateFlow()
    private val _profile = MutableStateFlow<ServerProfile?>(null)
    val profile: StateFlow<ServerProfile?> = _profile.asStateFlow()

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var lyricsForKey: String? = null
    private var lyricsJob: kotlinx.coroutines.Job? = null
    private var lyricsAttemptAt = 0L
    private var lastPersistAt = 0L

    private val playerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            publishController(player)
        }

        override fun onPlayerError(error: PlaybackException) {
            _player.update { it.copy(error = applicationContext.getString(R.string.error_track), isBuffering = false, playWhenReady = false) }
        }
    }

    init {
        applyStoredSession(container.sessionStore.current())
        safeLaunch {
            combine(PlaybackService.sleepTimerState, PlaybackService.audioInfo) { timer, audio -> timer to audio }
                .collect { (timer, audio) -> _player.update { it.copy(sleepTimer = timer,
                    audioInfo = audio.takeIf { info -> info.trackKey == it.track?.cacheKey } ?: AudioInfo()) } }
        }
        safeLaunch {
            container.library.observeLibrary().collect { snap ->
                _library.update { state ->
                    val selected = state.selected?.let { current -> snap.playlists.find { it.id == current.id } }
                        ?: snap.playlists.firstOrNull()
                    state.copy(
                        snapshot = snap,
                        loaded = true,
                        selected = selected,
                        filtered = filter(snap, selected, state.query, state.sort, state.sortAscending),
                    )
                }
                val freshTracks = snap.tracksByPlaylist.values.flatten().associateBy { it.cacheKey }
                _player.update { state ->
                    state.copy(
                        track = state.track?.let { old -> freshTracks[old.cacheKey]?.let { old.copy(coverUrl = it.coverUrl) } ?: old },
                        queue = state.queue.map { old -> freshTracks[old.cacheKey]?.let { old.copy(coverUrl = it.coverUrl) } ?: old },
                    )
                }
                if (_player.value.queue.isEmpty()) restorePlayback()
            }
        }
        safeLaunch {
            combine(container.downloads.observe(), library.filter { it.loaded }.map { it.snapshot.tracksByPlaylist }
                .distinctUntilChanged()) { records, _ -> records }.collect { records ->
                _downloads.value = records
                downloadsLoaded = true
                rebuildLocalInventory()
            }
        }
        safeLaunch {
            container.offlineAssets.updates.debounce(150).collect {
                val candidates = _library.value.snapshot.tracksByPlaylist.values.flatten() + _player.value.queue
                val covers = withContext(Dispatchers.IO) {
                    candidates.distinctBy { it.cacheKey }.associate { it.cacheKey to container.offlineAssets.savedCoverUrl(it.cacheKey) }
                }
                fun updatedCover(track: Track): Track = covers[track.cacheKey]?.takeIf { it != track.coverUrl }
                    ?.let { track.copy(coverUrl = it) } ?: track
                val before = _library.value.snapshot.tracksByPlaylist
                _library.update { state -> state.copy(
                    snapshot = state.snapshot.copy(tracksByPlaylist = state.snapshot.tracksByPlaylist.mapValues { (_, tracks) -> tracks.map(::updatedCover) }),
                    filtered = state.filtered.map(::updatedCover),
                ) }
                val track = _player.value.track
                val lyrics = withContext(Dispatchers.IO) { track?.let { container.offlineAssets.cachedLyrics(it) } }
                _player.update { state -> state.copy(
                    track = state.track?.let(::updatedCover), queue = state.queue.map(::updatedCover),
                    lyrics = if (state.track?.cacheKey == track?.cacheKey) lyrics else state.lyrics,
                    availableOffline = state.track?.let { isAvailableOffline(it) } == true,
                ) }
                // Changed library tracks already trigger the combined collector.
                if (before === _library.value.snapshot.tracksByPlaylist) rebuildLocalInventory()
            }
        }
        safeLaunch {
            while (isActive) {
                delay(io.github.nutea.anylisten.core.data.CACHE_CHECK_INTERVAL_MS)
                container.refreshCachedResources()
            }
        }
        safeLaunch {
            combine(_player.map { it.track?.identity?.cacheKey(null) }.distinctUntilChanged(), container.settings.lyricSettings) { key, prefs ->
                key to prefs
            }.collect { (key, prefs) ->
                _player.update { state ->
                    if (state.track?.identity?.cacheKey(null) == key) state.copy(
                        lyricOffsetMs = LyricTiming.clamp(prefs.offsets[key] ?: 0L), showTranslation = prefs.showTranslation,
                        showRomanization = prefs.showRomanization, karaokeEnabled = prefs.karaokeEnabled,
                    ) else state
                }
            }
        }
        safeLaunch { container.settings.themeMode.collect { _themeMode.value = it } }
        safeLaunch { container.settings.autoCacheAudio.collect { _autoCacheAudio.value = it } }
        observeConnection()
        safeLaunch {
            restoreSession()
            refreshStorage()
            restorePlayback()
        }
        safeLaunch {
            while (isActive) {
                controller?.let { publishController(it) }
                delay(if (controller?.isPlaying == true) 400L else 1_000L)
            }
        }
    }

    fun updateUrl(value: String) = _connect.update { it.copy(url = value, error = null) }
    fun updatePassword(value: String) = _connect.update { it.copy(password = value, error = null) }
    fun updateQuery(value: String) {
        _library.update { state ->
            if (state.query == value) state else state.copy(query = value, filtered = filter(state.snapshot, state.selected, value, state.sort, state.sortAscending))
        }
    }

    fun clearPlaylistError() { _library.update { it.copy(playlistError = null) } }

    fun editPlaylist(edit: PlaylistEdit) {
        if (_library.value.playlistBusy) return
        _library.update { it.copy(playlistBusy = true, playlistError = null) }
        safeLaunch {
            try {
                container.library.editPlaylist(edit)
                _library.update { it.copy(playlistEditSuccess = it.playlistEditSuccess + 1) }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _library.update { it.copy(playlistError = message(error)) }
            } finally {
                _library.update { it.copy(playlistBusy = false) }
            }
        }
    }

    fun setShowTranslation(show: Boolean) = safeLaunch { container.settings.setShowTranslation(show) }

    fun setShowRomanization(show: Boolean) = safeLaunch { container.settings.setShowRomanization(show) }
    fun setKaraokeEnabled(enabled: Boolean) = safeLaunch { container.settings.setKaraokeEnabled(enabled) }

    fun setLyricOffset(offsetMs: Long) {
        val key = _player.value.track?.identity?.cacheKey(null) ?: return
        val offset = LyricTiming.clamp(offsetMs)
        _player.update { it.copy(lyricOffsetMs = offset) }
        safeLaunch { container.settings.setLyricOffset(key, offset) }
    }

    fun selectPlaylist(playlist: Playlist) {
        _library.update { state ->
            if (state.selected == playlist) state
            else {
                val (sort, ascending) = LibraryBrowse.sortForPlaylist(playlist, state.sort, state.sortAscending)
                state.copy(
                    selected = playlist,
                    sort = sort,
                    sortAscending = ascending,
                    filtered = filter(state.snapshot, playlist, state.query, sort, ascending),
                )
            }
        }
    }

    fun openPlaylist(playlist: Playlist) {
        _library.update { state ->
            val (sort, ascending) = LibraryBrowse.sortForPlaylist(playlist, state.sort, state.sortAscending)
            if (state.selected == playlist && state.query.isEmpty() && state.sort == sort && state.sortAscending == ascending) state
            else state.copy(
                selected = playlist,
                query = "",
                sort = sort,
                sortAscending = ascending,
                filtered = filter(state.snapshot, playlist, "", sort, ascending),
            )
        }
    }

    fun testHello() {
        safeLaunch {
            _connect.update { it.copy(busy = true, error = null, helloOk = null) }
            runCatching {
                val client = io.github.nutea.anylisten.core.data.gateway.IpcAuthClient(container.http)
                val body = withContext(Dispatchers.IO) { client.readHello(_connect.value.url) }
                client.isHello(body)
            }.onSuccess { ok ->
                _connect.update { it.copy(busy = false, helloOk = ok) }
            }.onFailure { error ->
                _connect.update { it.copy(busy = false, helloOk = false, error = message(error)) }
            }
        }
    }

    fun login() {
        safeLaunch {
            _connect.update { it.copy(busy = true, error = null) }
            runCatching { container.session.login(_connect.value.url, _connect.value.password) }
                .onSuccess {
                    _signedIn.value = true
                    _profile.value = container.sessionStore.current()?.profile
                    _connect.update { it.copy(busy = false, password = "") }
                    bindPlayer()
                    resumeDownloads()
                }.onFailure { error ->
                    _connect.update { it.copy(busy = false, error = message(error)) }
                }
        }
    }

    fun play(tracks: List<Track>, start: Track? = tracks.firstOrNull(), startPositionMs: Long = 0L, laterKeys: List<String> = emptyList(), sourceListId: String? = null,
        playbackOrder: List<String> = emptyList()) {
        if (tracks.isEmpty()) return
        val current = _player.value
        _player.update {
            it.copy(track = start, queue = tracks, error = null, lyrics = null, positionMs = startPositionMs, laterKeys = laterKeys, isPlaying = false, playWhenReady = true, isBuffering = true)
        }
        lyricsForKey = null
        val pending = PendingPlayback(tracks, start, current.shuffled, current.repeat, startPositionMs, laterKeys, sourceListId, playbackOrder)
        PlaybackService.pendingPlay.set(pending)
        val service = PlaybackService.service
        if (service != null) {
            PlaybackService.pendingPlay.set(null)
            service.playTracks(pending.tracks, pending.start, pending.shuffled, pending.repeat, pending.startPositionMs, pending.laterKeys, pending.sourceListId, pending.playbackOrder)
        } else {
            applicationContext.startService(Intent(applicationContext, PlaybackService::class.java))
        }
        bindPlayer()
        persistPlayback(force = true)
        start?.let { loadLyrics(it) }
        start?.let { track ->
            safeLaunch(Dispatchers.IO) { container.recentlyPlayed.onTrackStarted(track, sourceListId) }
        }
    }

    fun playLast() {
        safeLaunch {
            restorePlayback()
            val state = _player.value
            if (state.queue.isNotEmpty()) {
                play(state.queue, state.track, state.positionMs, state.laterKeys, playbackOrder = state.playbackOrder)
                return@safeLaunch
            }
            val completed = _downloads.value.firstOrNull { it.status == DownloadStatus.COMPLETED }
            if (completed != null) playDownload(completed)
        }
    }

    fun playDownload(record: DownloadRecord) {
        val known = _library.value.snapshot.tracksByPlaylist.values.flatten()
            .firstOrNull { it.cacheKey == record.cacheKey }
        val track = known ?: Track(
            identity = record.identity,
            title = record.title,
            artist = record.artist,
            album = "",
            durationMs = null,
            fingerprint = record.fingerprint,
        )
        play(listOf(track), track)
    }

    fun playLocal(item: LocalAssetItem) {
        if (!item.completeness.audioReady) return
        play(listOf(item.track), item.track)
    }

    fun acknowledgeStatus() {
        _library.update { it.copy(status = null) }
    }

    fun togglePlayPause() {
        val c = controller
        val state = _player.value
        if (c == null || c.mediaItemCount == 0) {
            if (state.queue.isNotEmpty()) {
                play(state.queue, state.track, state.positionMs, state.laterKeys, playbackOrder = state.playbackOrder)
            } else {
                playLast()
            }
            return
        }
        if (c.playWhenReady && c.playerError == null && c.playbackState != Player.STATE_ENDED) c.pause()
        else if (c.playerError != null || c.playbackState == Player.STATE_IDLE) {
            PlaybackService.service?.recoverConnection(playRequested = true)
        } else c.play()
    }

    fun skipNext() {
        val c = controller
        if (c == null || c.mediaItemCount == 0) {
            togglePlayPause()
            return
        }
        c.seekToNextMediaItem()
        c.play()
    }

    fun skipPrevious() {
        val c = controller
        if (c == null || c.mediaItemCount == 0) {
            togglePlayPause()
            return
        }
        c.seekToPreviousMediaItem()
        c.play()
    }

    fun seekTo(positionMs: Long) {
        val position = positionMs.coerceAtLeast(0L)
        if (controller?.mediaItemCount?.let { it > 0 } == true) controller?.seekTo(position)
        else {
            _player.update { it.copy(positionMs = position) }
            persistPlayback(force = true)
        }
    }

    fun setSort(field: TrackSortField) {
        _library.update { state ->
            val ascending = if (state.sort == field) !state.sortAscending else TrackSort.defaultAscending(field)
            state.copy(
                sort = field,
                sortAscending = ascending,
                filtered = filter(state.snapshot, state.selected, state.query, field, ascending),
            )
        }
    }

    fun playLater(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        val state = _player.value
        val result = PlayLater.insert(state.queue, state.track?.cacheKey, state.laterKeys, tracks)
        _player.update { it.copy(queue = result.queue, laterKeys = result.laterKeys) }
        PlaybackService.pendingPlay.updateAndGet { pending ->
            pending?.copy(tracks = result.queue, laterKeys = result.laterKeys)
        }
        PlaybackService.service?.applyQueuePreservingCurrent(result.queue, result.laterKeys)
        persistPlayback(force = true)
        _library.update { it.copy(status = applicationContext.getString(R.string.play_later_added, tracks.size)) }
    }

    fun cyclePlayMode() {
        applyPlayMode(PlaybackMode.from(_player.value.repeat, _player.value.shuffled).next())
    }

    fun startSleepTimer(durationMs: Long) { PlaybackService.service?.startSleepTimer(durationMs) }
    fun stopAfterCurrentTrack() { PlaybackService.service?.stopAfterCurrentTrack() }
    fun cancelSleepTimer() { PlaybackService.service?.cancelSleepTimer() }

    fun moveQueueItem(from: String, to: String) {
        val service = PlaybackService.service
        if (service?.hasPlaybackQueue() == true) {
            service.moveQueueTrack(from, to)
            controller?.let(::publishController)
            return
        }
        val state = _player.value
        val byKey = state.queue.associateBy { it.cacheKey }
        val displayed = if (state.shuffled && state.playbackOrder.isNotEmpty()) state.playbackOrder.mapNotNull(byKey::get) else state.queue
        val moved = QueueReorder.move(displayed, state.track?.cacheKey, state.laterKeys, from, to) ?: return
        val order = if (state.shuffled) moved.queue.map { it.cacheKey } else emptyList()
        _player.update { it.copy(queue = moved.queue, laterKeys = moved.laterKeys, playbackOrder = order) }
        PlaybackService.pendingPlay.updateAndGet { it?.copy(tracks = moved.queue, laterKeys = moved.laterKeys, playbackOrder = order) }
        persistPlayback(force = true)
    }

    fun setPlayMode(mode: PlaybackMode) {
        applyPlayMode(mode)
        persistPlayback(force = true)
    }

    fun removeQueueItem(track: Track) {
        val state = _player.value
        val index = state.queue.indexOfFirst { it.cacheKey == track.cacheKey }
        if (index < 0) return
        val remaining = state.queue.toMutableList().apply { removeAt(index) }
        val removingCurrent = state.track?.cacheKey == track.cacheKey
        val next = if (removingCurrent) remaining.getOrNull(index.coerceAtMost(remaining.lastIndex)) else state.track
        _player.update { it.copy(queue = remaining, track = next, lyrics = if (removingCurrent) null else it.lyrics,
            positionMs = if (removingCurrent) 0 else it.positionMs,
            durationMs = if (removingCurrent) next?.durationMs ?: 0L else it.durationMs,
            laterKeys = it.laterKeys.filter { key -> key != track.cacheKey }) }
        PlaybackService.pendingPlay.updateAndGet { pending ->
            pending?.let { request ->
                val kept = request.tracks.filterNot { it.cacheKey == track.cacheKey }
                if (kept.isEmpty()) null else request.copy(tracks = kept, start = next, startPositionMs = if (removingCurrent) 0 else request.startPositionMs)
            }
        }
        val c = controller
        if (PlaybackService.service?.removeQueueTrack(track.cacheKey) != true) c?.removeQueuedTrack(track.cacheKey)
        if (remaining.isEmpty()) {
            c?.stop()
            c?.clearMediaItems()
            _player.value = PlayerUiState(shuffled = state.shuffled, repeat = state.repeat)
            safeLaunch { container.settings.setPlayback(PersistedPlayback()) }
        } else {
            persistPlayback(force = true)
        }
    }

    private fun applyPlayMode(mode: PlaybackMode) {
        PlaybackService.pendingPlay.updateAndGet { it?.copy(shuffled = mode.shuffled, repeat = mode.repeat) }
        PlaybackService.service?.setPlaybackMode(mode)
        controller?.shuffleModeEnabled = mode.shuffled
        controller?.repeatMode = when (mode.repeat) {
            RepeatMode.OFF -> Player.REPEAT_MODE_OFF
            RepeatMode.ALL -> Player.REPEAT_MODE_ALL
            RepeatMode.ONE -> Player.REPEAT_MODE_ONE
        }
        _player.update { it.copy(shuffled = mode.shuffled, repeat = mode.repeat) }
    }

    fun playQueueItem(track: Track) {
        val index = _player.value.queue.indexOfFirst { it.cacheKey == track.cacheKey }
        val c = controller
        if (c != null && index >= 0 && index < c.mediaItemCount) {
            c.seekToDefaultPosition(index)
            c.play()
        } else {
            play(_player.value.queue.ifEmpty { listOf(track) }, track)
        }
    }

    fun requestDownload(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        if (tracks.size >= DOWNLOAD_CONFIRM_COUNT) {
            _library.update { it.copy(pendingDownload = tracks, error = null) }
        } else {
            download(tracks)
        }
    }

    fun confirmPendingDownload() {
        val tracks = _library.value.pendingDownload ?: return
        _library.update { it.copy(pendingDownload = null) }
        download(tracks)
    }

    fun cancelPendingDownload() {
        _library.update { it.copy(pendingDownload = null) }
    }

    fun download(tracks: List<Track>) {
        safeLaunch {
            runCatching { container.downloads.enqueue(tracks) }
                .onSuccess {
                    _library.update {
                        it.copy(error = null, status = applicationContext.getString(R.string.download_queued, tracks.size))
                    }
                }
                .onFailure { error -> _library.update { it.copy(error = message(error), status = null) } }
            refreshStorage()
        }
    }

    fun openQueueSheet() { _playerSheet.value = "queue" }
    fun consumePlayerSheet() { _playerSheet.value = null }

    fun isAvailableOffline(track: Track): Boolean =
        container.offlineAssets.audioFile(track.cacheKey) != null ||
            _downloads.value.any { it.cacheKey == track.cacheKey && it.status == DownloadStatus.COMPLETED && it.filePath?.let(::File)?.isFile == true }

    fun isFavorite(track: Track): Boolean {
        val love = _library.value.snapshot.tracksByPlaylist[ProtocolConstants.LIST_LOVE].orEmpty()
        return love.any { it.identity.remoteTrackId == track.identity.remoteTrackId }
    }

    fun toggleFavorite(track: Track) {
        if (isFavorite(track)) {
            removeFromPlaylist(ProtocolConstants.LIST_LOVE, track)
        } else {
            favorite(track)
        }
    }

    fun favorite(track: Track) {
        safeLaunch {
            runCatching { container.library.addToPlaylist(ProtocolConstants.LIST_LOVE, track) }
                .onSuccess {
                    _library.update { it.copy(error = null, status = applicationContext.getString(R.string.added_to_favorites)) }
                }
                .onFailure { error -> _library.update { it.copy(error = message(error), status = null) } }
        }
    }

    fun removeFromSelected(track: Track) = removeFromSelected(listOf(track))

    fun removeFromSelected(tracks: List<Track>) {
        val playlist = _library.value.selected ?: return
        if (!playlist.canMutateOnline || tracks.isEmpty()) return
        if (tracks.size == 1) {
            removeFromPlaylist(playlist.id, tracks.first())
            return
        }
        safeLaunch {
            var ok = 0
            var fail = 0
            var lastError: Throwable? = null
            tracks.forEach { track ->
                runCatching { container.library.removeFromPlaylist(playlist.id, track) }
                    .onSuccess { ok++ }
                    .onFailure { error -> fail++; lastError = error }
            }
            _library.update {
                it.copy(
                    error = if (ok == 0) lastError?.let(::message) else null,
                    status = applicationContext.getString(R.string.batch_result, ok, fail),
                )
            }
        }
    }

    fun startAddToPlaylist(track: Track) = startAddToPlaylist(listOf(track))

    fun startMoveToPlaylist(tracks: List<Track>) {
        val source = _library.value.selected ?: return
        if (!io.github.nutea.anylisten.core.model.canManagePlaylist(source) || tracks.isEmpty()) return
        _library.update { it.copy(pendingAdd = tracks, pendingMoveFrom = source.id, error = null, status = null) }
    }
    fun savePlaylistOrder(listId: String, original: List<Track>, ordered: List<Track>) {
        playlistToolMutation {
            container.library.setPlaylistOrder(listId, original.map { it.identity.remoteTrackId }, ordered.map { it.identity.remoteTrackId })
            _library.update { state -> state.copy(sort = TrackSortField.SERVER_ORDER, sortAscending = true,
                filtered = filter(state.snapshot, state.selected, state.query, TrackSortField.SERVER_ORDER, true)) }
        }
    }
    fun copySelectedPlaylist(name: String, newId: String) {
        val source = _library.value.selected ?: return
        playlistToolMutation { container.library.copyPlaylist(source.id, newId, name) }
    }
    private fun playlistToolMutation(block: suspend () -> Unit) {
        if (_library.value.playlistBusy) return
        _library.update { it.copy(playlistBusy = true, playlistError = null) }
        safeLaunch {
            try {
                block()
                _library.update { it.copy(playlistBusy = false, playlistEditSuccess = it.playlistEditSuccess + 1,
                    status = applicationContext.getString(R.string.playlist_tools_saved)) }
            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (e: Exception) {
                runCatching { container.library.refresh() }
                _library.update { it.copy(playlistBusy = false, playlistError = applicationContext.getString(R.string.playlist_tools_failed)) }
            }
        }
    }
    fun startAddToPlaylist(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        _library.update { it.copy(pendingAdd = tracks, pendingMoveFrom = null, error = null, status = null) }
    }

    fun cancelAddToPlaylist() {
        _library.update { it.copy(pendingAdd = null, pendingMoveFrom = null) }
    }

    fun confirmAddToPlaylist(playlist: Playlist) {
        val tracks = _library.value.pendingAdd ?: return
        val moveFrom = _library.value.pendingMoveFrom
        if (moveFrom != null) {
            _library.update { it.copy(pendingAdd = null, pendingMoveFrom = null) }
            playlistToolMutation { container.library.movePlaylistTracks(moveFrom, playlist.id, tracks) }
            return
        }
        val duplicates = tracks.count { track -> _library.value.snapshot.tracksByPlaylist[playlist.id].orEmpty().any { it.identity.remoteTrackId == track.identity.remoteTrackId } }
        _library.update { it.copy(pendingAdd = null, pendingMoveFrom = null) }
        safeLaunch {
            var ok = 0
            var fail = 0
            var lastError: Throwable? = null
            tracks.forEach { track ->
                runCatching { container.library.addToPlaylist(playlist.id, track) }
                    .onSuccess { ok++ }
                    .onFailure { error -> fail++; lastError = error }
            }
            _library.update {
                it.copy(
                    error = if (ok == 0) lastError?.let(::message) else null,
                    status = if (fail == 0 && duplicates > 0) applicationContext.getString(R.string.playlist_duplicates_skipped, duplicates) else if (tracks.size == 1 && fail == 0) {
                        applicationContext.getString(R.string.added_to_playlist, playlistLabel(playlist))
                    } else applicationContext.getString(R.string.batch_result, ok, fail),
                )
            }
        }
    }

    fun addTargets(): List<Playlist> = _library.value.let { state -> state.snapshot.playlists.filter {
        it.canMutateOnline && (state.pendingMoveFrom == null || (io.github.nutea.anylisten.core.model.canManagePlaylist(it) && it.id != state.pendingMoveFrom))
    } }

    fun playlistLabel(playlist: Playlist): String {
        val ctx = applicationContext
        return when (playlist.id) {
            ProtocolConstants.LIST_DEFAULT -> ctx.getString(R.string.list_default)
            ProtocolConstants.LIST_LOVE -> ctx.getString(R.string.list_love)
            ProtocolConstants.LIST_LAST_PLAYED -> ctx.getString(R.string.list_last_played)
            else -> playlist.name.ifBlank { playlist.id }
        }
    }

    fun batchLocal(tab: Int, keys: List<String>, action: LocalBatchAction) = safeLaunch {
        val keySet = keys.toSet()
        val inventory = _inventory.value ?: return@safeLaunch
        val assets = (if (tab == 0) inventory.downloaded else inventory.cached).filter { it.cacheKey in keySet }
        val tracks = assets.filter { it.completeness.audioReady }.map { it.track }
        when (action) {
            LocalBatchAction.PLAY -> if (tracks.isNotEmpty()) play(tracks)
            LocalBatchAction.LATER -> if (tracks.isNotEmpty()) playLater(tracks)
            LocalBatchAction.DELETE -> assets.forEach { if (tab == 0) container.downloads.deleteLocal(it.cacheKey) else container.offlineAssets.clearTrack(it.cacheKey) }
            LocalBatchAction.RETRY -> _downloads.value.filter { it.cacheKey in keySet && it.status in setOf(DownloadStatus.FAILED, DownloadStatus.CANCELLED, DownloadStatus.PAUSED) }.forEach { container.downloads.retry(it.cacheKey) }
            LocalBatchAction.CANCEL -> _downloads.value.filter { it.cacheKey in keySet && it.status in setOf(DownloadStatus.QUEUED, DownloadStatus.DOWNLOADING) }.forEach { container.downloads.cancel(it.cacheKey) }
            LocalBatchAction.REMOVE -> keys.forEach { container.downloads.removeTask(it) }
        }
        refreshStorage()
    }

    fun retryDownload(cacheKey: String) = safeLaunch { container.downloads.retry(cacheKey) }
    fun removeDownloadTask(cacheKey: String) = safeLaunch {
        container.downloads.removeTask(cacheKey)
        refreshStorage()
    }

    fun cancelDownload(cacheKey: String) = safeLaunch { container.downloads.cancel(cacheKey) }
    fun deleteDownload(cacheKey: String) = safeLaunch {
        container.downloads.deleteLocal(cacheKey)
        refreshStorage()
    }

    fun deleteCache(cacheKey: String) = safeLaunch {
        container.offlineAssets.clearTrack(cacheKey)
        refreshStorage()
    }

    fun resumeDownloads() = safeLaunch { container.downloads.resumePaused(); container.refreshCachedResources() }

    fun setThemeMode(value: ThemeMode) = safeLaunch { container.settings.setThemeMode(value) }
    fun setPlayerStyle(value: PlayerStyle) = safeLaunch { container.settings.setPlayerStyle(value) }

    fun setAutoCacheAudio(value: Boolean) = safeLaunch {
        container.settings.setAutoCacheAudio(value)
        container.offlineAssets.setAutomaticAudioCaching(value)
    }

    fun logout() {
        safeLaunch {
            container.session.logout()
            _signedIn.value = false
            _profile.value = null
            releasePlayer()
        }
    }

    fun lastRefreshLabel(): String {
        val ts = _library.value.snapshot.refreshedAtEpochMs
        if (ts <= 0L) return "—"
        return DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(ts))
    }

    fun artworkUrl(track: Track?): String? {
        if (track != null && track.coverUrl.isNullOrBlank()) container.offlineAssets.requestCover(track)
        val raw = track?.let { container.offlineAssets.peekCoverUrl(it.cacheKey) } ?: track?.coverUrl?.takeIf { it.isNotBlank() } ?: return null
        return resolveArtworkUrl(raw)
    }

    fun playlistArtworkUrl(playlist: Playlist): String? = playlist.coverUrl?.takeIf { it.isNotBlank() }?.let(::resolveArtworkUrl)

    private fun resolveArtworkUrl(raw: String): String? {
        if (raw.startsWith("https://") || raw.startsWith("http://") || raw.startsWith("file:")) return raw
        val base = _profile.value?.baseUrl ?: container.sessionStore.current()?.profile?.baseUrl ?: return null
        return runCatching { UrlNormalizer.resolveArtwork(base, raw) }.getOrNull()
    }

    fun currentLyricIndex(): Int {
        val lines = _player.value.lyrics?.displayLines(_player.value.karaokeEnabled).orEmpty()
        if (lines.isEmpty()) return -1
        val pos = LyricTiming.position(_player.value.positionMs, _player.value.lyricOffsetMs)
        return lines.indexOfLast { it.timeMs <= pos }.coerceAtLeast(0)
    }

    fun clearPlaybackCache() {
        safeLaunch(Dispatchers.IO) {
            container.offlineAssets.clearAudio()
            container.cacheDir.deleteRecursively()
            container.cacheDir.mkdirs()
            File(applicationContext.cacheDir, "exoplayer").deleteRecursively()
            refreshStorage()
            _library.update { it.copy(status = applicationContext.getString(R.string.cache_cleared)) }
        }
    }

    fun shareDiagnostics(context: Context) {
        safeLaunch(Dispatchers.IO) {
            val dir = File(applicationContext.filesDir, "diagnostics").apply { mkdirs() }
            val file = File(dir, "anylisten-diagnostics.txt")
            file.writeText(diagnosticsText())
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
            withContext(Dispatchers.Main) {
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, "Any Listen diagnostics")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    clipData = android.content.ClipData.newRawUri("diagnostics", uri)
                }
                context.startActivity(Intent.createChooser(send, context.getString(R.string.settings_export_diagnostics)))
            }
        }
    }

    private fun applyStoredSession(stored: StoredSession?) {
        if (stored == null) return
        _signedIn.value = true
        _profile.value = stored.profile
        _connect.update { it.copy(url = stored.profile.baseUrl) }
    }

    private suspend fun restoreSession() {
        val stored = container.sessionStore.current()
        applyStoredSession(stored)
        runCatching { container.session.restore() }
            .onSuccess { info ->
                val current = container.sessionStore.current()
                _signedIn.value = info != null || current != null
                _profile.value = current?.profile ?: info?.profile ?: stored?.profile
                if (_signedIn.value) {
                    bindPlayer()
                    resumeDownloads()
                }
            }
            .onFailure { error ->
                val current = container.sessionStore.current()
                val kind = (error as? AppError)?.kind
                val passwordRejected = kind == ErrorKind.AUTH_FAILED && current == null
                val needsPassword = kind == ErrorKind.AUTH_FAILED && current?.password.isNullOrBlank()
                if (passwordRejected || needsPassword) {
                    _signedIn.value = false
                    _profile.value = null
                    _connect.update {
                        it.copy(error = message(error), url = stored?.profile?.baseUrl.orEmpty())
                    }
                } else {
                    applyStoredSession(current ?: stored)
                    if (_signedIn.value) bindPlayer()
                }
            }
    }

    private fun bindPlayer() {
        if (controller != null || controllerFuture != null) return
        val token = SessionToken(applicationContext, ComponentName(applicationContext, PlaybackService::class.java))
        val future = MediaController.Builder(applicationContext, token).buildAsync()
        controllerFuture = future
        future.addListener({
            runCatching {
                val bound = future.get()
                controller = bound
                bound.addListener(playerListener)
                publishController(bound)
            }
        }, ContextCompat.getMainExecutor(applicationContext))
    }

    private fun releasePlayer() {
        controller?.removeListener(playerListener)
        controller = null
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        _player.update { it.copy(queueReady = false) }
    }

    private fun publishController(player: Player) {
        // A newly bound service has no timeline; keep the restored queue and position.
        if (player.mediaItemCount == 0) {
            _player.update { it.copy(queueReady = false) }
            return
        }
        val mediaId = player.currentMediaItem?.mediaId
        val queued = _player.value.queue.firstOrNull { it.cacheKey == mediaId }
        val meta = player.currentMediaItem?.mediaMetadata
        val track = PlaybackService.service?.trackForKey(mediaId) ?: queued
            ?: _library.value.snapshot.tracksByPlaylist.values.asSequence().flatten().firstOrNull { it.cacheKey == mediaId }
            ?: _player.value.track?.takeIf { it.cacheKey == mediaId } ?: meta?.let { metadata ->
            if (mediaId.isNullOrBlank() && metadata.title.isNullOrBlank()) return@let null
            Track(
                identity = TrackIdentity("session", mediaId ?: metadata.title?.toString().orEmpty()),
                title = metadata.title?.toString().orEmpty(),
                artist = metadata.artist?.toString().orEmpty(),
                album = metadata.albumTitle?.toString().orEmpty(),
                durationMs = player.duration.takeIf { it > 0 },
                coverUrl = metadata.artworkUri?.toString(),
            )
        }
        val duration = player.duration.takeIf { it > 0 } ?: track?.durationMs ?: 0L
        val repeat = when (PlaybackService.service?.logicalRepeatMode() ?: player.repeatMode) {
            Player.REPEAT_MODE_ONE -> RepeatMode.ONE
            Player.REPEAT_MODE_OFF -> RepeatMode.OFF
            else -> RepeatMode.ALL
        }
        _player.update {
            it.copy(
                track = track ?: it.track,
                queue = PlaybackService.service?.tracksInQueue()?.takeIf { items -> items.isNotEmpty() } ?: it.queue,
                queueReady = true,
                audioInfo = PlaybackService.audioInfo.value.takeIf { info -> info.trackKey == track?.cacheKey } ?: AudioInfo(),
                laterKeys = PlaybackService.service?.laterQueueKeys() ?: it.laterKeys.filter { key -> key != track?.cacheKey },
                isPlaying = player.isPlaying,
                playWhenReady = player.playWhenReady && player.playerError == null && player.playbackState != Player.STATE_ENDED,
                isBuffering = player.playWhenReady && player.playbackState == Player.STATE_BUFFERING && player.playerError == null,
                error = if (player.playerError == null) null else it.error,
                positionMs = player.currentPosition.coerceAtLeast(0L),
                positionSampleTimeMs = android.os.SystemClock.elapsedRealtime(),
                playbackSpeed = player.playbackParameters.speed,
                durationMs = duration,
                availableOffline = track?.let { isAvailableOffline(it) } == true,
                shuffled = player.shuffleModeEnabled,
                playbackOrder = PlaybackService.service?.playbackOrderKeys()
                    ?: player.playbackOrderKeys(),
                repeat = repeat,
            )
        }
        track?.let { loadLyrics(it) }
        persistPlayback()
    }

    private fun persistPlayback(force: Boolean = false) {
        // The service owns persistence while its timeline is active, including background playback.
        if (PlaybackService.service?.hasPlaybackQueue() == true) return
        val state = _player.value
        if (state.queue.isEmpty()) return
        val now = System.currentTimeMillis()
        if (!force && now - lastPersistAt < 1_500L) return
        lastPersistAt = now
        safeLaunch {
            container.settings.setPlayback(
                PersistedPlayback(
                    cacheKeys = state.queue.map { it.cacheKey },
                    currentKey = state.track?.cacheKey,
                    shuffled = state.shuffled,
                    repeat = state.repeat.name,
                    positionMs = state.positionMs,
                    laterKeys = state.laterKeys,
                    playbackOrder = if (state.shuffled) state.playbackOrder else emptyList(),
                ),
            )
        }
    }

    private suspend fun restorePlayback() {
        if (_player.value.queue.isNotEmpty()) return
        PlaybackService.awaitPlaybackPersistence()
        val saved = container.settings.playback.first()
        if (saved.cacheKeys.isEmpty()) return
        val library = _library.value.snapshot.tracksByPlaylist.values.flatten().ifEmpty {
            runCatching { container.library.cached() }.getOrNull()
                ?.tracksByPlaylist?.values?.flatten()
                .orEmpty()
        }
        val fromLib = library.associateBy { it.cacheKey }
        val downloads = _downloads.value.ifEmpty {
            runCatching { container.downloads.observe().first() }.getOrDefault(emptyList())
        }
        val fromDl = downloads.associate { it.cacheKey to it.toTrack() }
        val tracks = saved.cacheKeys.mapNotNull { fromLib[it] ?: fromDl[it] }
        if (tracks.isEmpty() || _player.value.queue.isNotEmpty() || PlaybackService.service?.hasPlaybackQueue() == true) return
        val restoredTrack = tracks.firstOrNull { it.cacheKey == saved.currentKey } ?: tracks.first()
        _player.update {
            it.copy(
                queue = tracks,
                track = restoredTrack,
                durationMs = restoredTrack.durationMs ?: 0L,
                availableOffline = isAvailableOffline(restoredTrack),
                shuffled = saved.shuffled,
                repeat = saved.repeatMode(),
                positionMs = saved.positionMs,
                isPlaying = false, playWhenReady = false, isBuffering = false,
                laterKeys = saved.laterKeys,
                playbackOrder = saved.playbackOrder,
            )
        }
        loadLyrics(restoredTrack)
    }

    private fun DownloadRecord.toTrack(): Track = Track(
        identity = identity,
        title = title,
        artist = artist,
        album = "",
        durationMs = null,
        fingerprint = fingerprint,
    )

    private fun loadLyrics(track: Track) {
        val now = android.os.SystemClock.elapsedRealtime()
        if (lyricsForKey == track.cacheKey && (lyricsJob?.isActive == true ||
            _player.value.lyrics?.lines?.isNotEmpty() == true || now - lyricsAttemptAt < 30_000L)) return
        lyricsJob?.cancel()
        if (lyricsForKey != track.cacheKey) _player.update { it.copy(lyrics = null) }
        lyricsForKey = track.cacheKey
        lyricsAttemptAt = now
        lyricsJob = safeLaunch {
            // Restored/download-only queue metadata may omit isLocal, filePath and deviceId.
            val fullTrack = container.library.cachedTrack(track.cacheKey) ?: track
            val lyrics = try { container.offlineAssets.lyrics(fullTrack) }
                catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                catch (_: Exception) { null }
            if (lyricsForKey == track.cacheKey) _player.update { it.copy(lyrics = lyrics) }
        }
    }

    private fun removeFromPlaylist(playlistId: String, track: Track) {
        safeLaunch {
            runCatching { container.library.removeFromPlaylist(playlistId, track) }
                .onSuccess {
                    val name = _library.value.snapshot.playlists.find { it.id == playlistId }
                        ?.let { playlistLabel(it) } ?: playlistId
                    _library.update {
                        it.copy(error = null, status = applicationContext.getString(R.string.removed_from_playlist, name))
                    }
                }
                .onFailure { error -> _library.update { it.copy(error = message(error), status = null) } }
        }
    }

    private fun diagnosticsText(): String {
        val snap = _library.value.snapshot
        val downloads = _downloads.value
        val profile = _profile.value
        return buildString {
            appendLine("Any Listen diagnostics")
            appendLine("client=${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("compatible_server=${ProtocolConstants.TARGET_SERVER_VERSION}")
            appendLine("server_name=${profile?.serverName.orEmpty()}")
            appendLine("server_version=${profile?.reportedVersion.orEmpty()}")
            appendLine("server_host=${runCatching { Uri.parse(profile?.baseUrl.orEmpty()).host }.getOrNull().orEmpty()}")
            appendLine("signed_in=${_signedIn.value}")
            appendLine("offline=${snap.offline}")
            appendLine("playlists=${snap.playlists.size}")
            appendLine("tracks=${snap.tracksByPlaylist.values.sumOf { it.size }}")
            appendLine("last_refresh=${lastRefreshLabel()}")
            appendLine("downloads_total=${downloads.size}")
            downloads.groupingBy { it.status.name }.eachCount().forEach { (status, count) ->
                appendLine("downloads_$status=$count")
            }
            appendLine("download_bytes=${_storage.value.downloadBytes}")
            appendLine("cache_bytes=${_storage.value.cacheBytes}")
            appendLine("usable_bytes=${_storage.value.usableBytes}")
        }
    }

    /**
     * The view model no longer registers its own `ConnectivityManager` callback and no longer
     * runs its own restore. The connection manager owns both; this only reacts to each new
     * session so downloads resume and the sign-in state stays truthful.
     */
    private fun observeConnection() {
        safeLaunch {
            container.connection.state
                .map { (it as? ConnectionState.Online)?.generation ?: 0L }
                .distinctUntilChanged()
                .collect { generation ->
                    if (generation == 0L) return@collect
                    _signedIn.value = true
                    _profile.value = container.sessionStore.current()?.profile ?: _profile.value
                    _connect.update { it.copy(busy = false, error = null) }
                    bindPlayer()
                    PlaybackService.service?.recoverConnection()
                    resumeDownloads()
                }
        }
    }

    suspend fun refreshStorage() {
        _storage.value = container.downloads.storage()
        rebuildLocalInventory()
    }

    fun refreshLocal() {
        safeLaunch { rebuildLocalInventory() }
    }

    // Re-read the current inputs inside the lock. A slower scan started by a
    // cover update must not replace a newer download or deletion with old rows.
    private suspend fun rebuildLocalInventory() = inventoryLock.withLock {
        if (!downloadsLoaded) return@withLock
        val records = _downloads.value
        val snap = _library.value.snapshot
        _inventory.value = withContext(Dispatchers.IO) {
            val libraryTracks = snap.tracksByPlaylist.values.flatten().associateBy { it.cacheKey }
            val completed = records.filter { it.status == DownloadStatus.COMPLETED }
            val verifiedKeys = completed.filter { it.filePath?.let(::File)?.isFile == true }
                .mapTo(mutableSetOf()) { it.cacheKey }
            val downloaded = LocalInventory.downloaded(
                records = records,
                inspect = { container.offlineAssets.inspect(it) },
                fileReady = { it.cacheKey in verifiedKeys },
                libraryTracks = libraryTracks,
            )
            val cached = LocalInventory.cached(
                catalog = container.offlineAssets.catalog(),
                inspect = { container.offlineAssets.inspect(it) },
                completedDownloadKeys = completed.mapTo(mutableSetOf()) { it.cacheKey },
                libraryTracks = libraryTracks,
                audioBytes = { container.offlineAssets.audioFile(it)?.length() ?: 0L },
            )
            LocalInventoryUiState(downloaded, cached, verifiedKeys)
        }
    }

    private fun filter(
        snapshot: LibrarySnapshot,
        playlist: Playlist?,
        query: String,
        sort: TrackSortField,
        ascending: Boolean,
    ): List<Track> {
        return LibraryBrowse.visibleTracks(snapshot, playlist, query, sort, ascending)
    }

    private fun message(error: Throwable): String {
        val app = error as? AppError ?: AppError.fromThrowable(error)
        val ctx = applicationContext
        return when (app.kind) {
            ErrorKind.AUTH_FAILED -> ctx.getString(R.string.error_auth)
            ErrorKind.SESSION_EXPIRED -> ctx.getString(R.string.error_session)
            ErrorKind.RATE_LIMITED -> ctx.getString(R.string.error_rate_limited)
            ErrorKind.CERT_INVALID -> ctx.getString(R.string.error_cert)
            ErrorKind.NETWORK_UNREACHABLE -> ctx.getString(R.string.error_network)
            ErrorKind.TRACK_UNAVAILABLE -> ctx.getString(R.string.error_track)
            ErrorKind.WRITE_UNCONFIRMED -> ctx.getString(R.string.error_write)
            ErrorKind.OFFLINE_MUTATION -> ctx.getString(R.string.error_offline_write)
            ErrorKind.DISK_FULL -> ctx.getString(R.string.error_disk)
            else -> app.message.ifBlank { ctx.getString(R.string.error_generic) }
        }
    }

    override fun onCleared() {
        releasePlayer()
        super.onCleared()
    }

    /**
     * `viewModelScope` has no exception handler of its own, so an unhandled failure in any of
     * these background collectors would reach the thread's default handler and kill the app.
     */
    private fun safeLaunch(
        context: CoroutineContext = EmptyCoroutineContext,
        block: suspend CoroutineScope.() -> Unit,
    ): Job = viewModelScope.launch(context + AppScopes.handler("viewmodel"), block = block)

    private val applicationContext: Context
        get() = getApplication<Application>().applicationContext

    companion object {
        const val DOWNLOAD_CONFIRM_COUNT = 20
    }
}
