package com.example.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.AudioEffectsState
import com.example.audio.BossDeeAudioPlayer
import com.example.audio.EqPreset
import com.example.model.LocalAlbumGroup
import com.example.model.LocalArtistGroup
import com.example.model.LocalFolder
import com.example.model.LocalPlaylist
import com.example.model.LocalSong
import com.example.model.PlaybackState
import com.example.model.RepeatMode
import com.example.offline.PhoneMusicManager
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class BossDeeViewModel(application: Application) : AndroidViewModel(application) {

    private val phoneMusicManager = PhoneMusicManager(application.applicationContext)

    val songs: StateFlow<List<LocalSong>> = phoneMusicManager.songs
    val folders: StateFlow<List<LocalFolder>> = phoneMusicManager.folders
    val playlists: StateFlow<List<LocalPlaylist>> = phoneMusicManager.playlists
    val favouriteIds: StateFlow<Set<String>> = phoneMusicManager.favouriteIds
    val isScanning: StateFlow<Boolean> = phoneMusicManager.isScanning

    val albums: StateFlow<List<LocalAlbumGroup>> = songs.map { list ->
        list.groupBy { it.albumName.ifBlank { "Phone Storage" } }
            .map { (albumName, tracks) ->
                val sorted = tracks.sortedBy { it.title.lowercase() }
                LocalAlbumGroup(
                    name = albumName,
                    artist = sorted.firstOrNull()?.artist ?: "Unknown Artist",
                    coverPath = sorted.firstOrNull { it.localCoverPath.isNotBlank() }?.localCoverPath.orEmpty(),
                    songs = sorted
                )
            }
            .sortedBy { it.name.lowercase() }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val artists: StateFlow<List<LocalArtistGroup>> = songs.map { list ->
        list.groupBy { it.artist.ifBlank { "Unknown Artist" } }
            .map { (artistName, tracks) ->
                val sorted = tracks.sortedBy { it.title.lowercase() }
                LocalArtistGroup(
                    name = artistName,
                    coverPath = sorted.firstOrNull { it.localCoverPath.isNotBlank() }?.localCoverPath.orEmpty(),
                    songs = sorted
                )
            }
            .sortedBy { it.name.lowercase() }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _currentSong = MutableStateFlow<LocalSong?>(null)
    private val _queue = MutableStateFlow<List<LocalSong>>(emptyList())
    private val _shuffleEnabled = MutableStateFlow(false)
    private val _repeatMode = MutableStateFlow(RepeatMode.OFF)
    private val _sleepTimerEndMs = MutableStateFlow<Long?>(null)
    private var sleepTimerJob: Job? = null

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val audioPlayer = BossDeeAudioPlayer(
        appContext = application.applicationContext,
        onTrackCompleted = { handleTrackCompleted() },
        onSkipNext = { skipNext() },
        onSkipPrevious = { skipPrevious() },
        onStopRequested = { stopPlayback() }
    )

    private data class QueueMeta(
        val currentSong: LocalSong?,
        val queue: List<LocalSong>,
        val shuffleEnabled: Boolean,
        val repeatMode: RepeatMode,
        val sleepTimerEndMs: Long?
    )

    val playbackState: StateFlow<PlaybackState> = combine(
        combine(_currentSong, _queue, _shuffleEnabled, _repeatMode, _sleepTimerEndMs) { c, q, s, r, t ->
            QueueMeta(c, q, s, r, t)
        },
        audioPlayer.snapshot
    ) { meta, snap ->
        PlaybackState(
            currentSong = meta.currentSong,
            queue = meta.queue,
            playing = snap.playing,
            positionMs = snap.positionMs,
            durationMs = snap.durationMs,
            volume = snap.volume,
            playbackSpeed = snap.playbackSpeed,
            sleepTimerEndMs = meta.sleepTimerEndMs,
            shuffleEnabled = meta.shuffleEnabled,
            repeatMode = meta.repeatMode,
            errorMessage = snap.errorMessage
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), PlaybackState())

    val audioEffectsState: StateFlow<AudioEffectsState> = audioPlayer.effectsState

    fun setEqEnabled(enabled: Boolean) = audioPlayer.setEqEnabled(enabled)

    fun applyEqPreset(preset: EqPreset) = audioPlayer.applyEqPreset(preset)

    fun setEqBandLevel(bandIndex: Short, levelMb: Short) = audioPlayer.setEqBandLevel(bandIndex, levelMb)

    fun setBassBoostStrength(strength: Int) = audioPlayer.setBassBoostStrength(strength)

    fun setVirtualizerStrength(strength: Int) = audioPlayer.setVirtualizerStrength(strength)

    fun resetAudioEffects() = audioPlayer.resetAudioEffects()

    fun clearSnackbar() {
        _snackbarMessage.value = null
    }

    fun showMessage(message: String) {
        _snackbarMessage.value = message
    }

    fun playSong(song: LocalSong, queueContext: List<LocalSong> = songs.value) {
        val nextQueue = if (queueContext.any { it.id == song.id }) queueContext else listOf(song)
        _queue.value = nextQueue
        _currentSong.value = song
        audioPlayer.playSong(song)
        viewModelScope.launch {
            phoneMusicManager.recordPlay(song.id)
        }
    }

    fun playShuffled(list: List<LocalSong>) {
        if (list.isEmpty()) return
        val shuffled = list.shuffled()
        _shuffleEnabled.value = true
        playSong(shuffled.first(), shuffled)
    }

    fun togglePlayPause() {
        if (_currentSong.value == null) {
            songs.value.firstOrNull()?.let { playSong(it, songs.value) }
            return
        }
        audioPlayer.togglePlayPause()
    }

    fun seekTo(positionMs: Long) = audioPlayer.seekTo(positionMs)

    fun setVolume(volume: Float) = audioPlayer.setVolume(volume)

    fun setPlaybackSpeed(speed: Float) = audioPlayer.setPlaybackSpeed(speed)

    fun setSleepTimerMinutes(minutes: Int?) {
        sleepTimerJob?.cancel()
        if (minutes == null || minutes <= 0) {
            _sleepTimerEndMs.value = null
            showMessage("Sleep timer turned off.")
            return
        }
        val endMs = System.currentTimeMillis() + minutes * 60_000L
        _sleepTimerEndMs.value = endMs
        showMessage("Sleep timer set for $minutes min.")
        sleepTimerJob = viewModelScope.launch {
            delay(minutes * 60_000L)
            audioPlayer.pause()
            _sleepTimerEndMs.value = null
            showMessage("Sleep timer finished — playback paused.")
        }
    }

    fun stopPlayback() {
        sleepTimerJob?.cancel()
        _sleepTimerEndMs.value = null
        audioPlayer.stop()
        _currentSong.value = null
    }

    fun skipNext() {
        val currentQueue = _queue.value
        val active = _currentSong.value ?: return
        if (currentQueue.isEmpty()) return
        val idx = currentQueue.indexOfFirst { it.id == active.id }
        val nextSong = when {
            _shuffleEnabled.value && currentQueue.size > 1 -> {
                currentQueue.filter { it.id != active.id }.random()
            }
            idx in 0 until currentQueue.lastIndex -> currentQueue[idx + 1]
            _repeatMode.value == RepeatMode.ALL -> currentQueue.first()
            else -> currentQueue.first()
        }
        playSong(nextSong, currentQueue)
    }

    fun skipPrevious() {
        if (audioPlayer.snapshot.value.positionMs > 3000L) {
            audioPlayer.seekTo(0L)
            return
        }
        val currentQueue = _queue.value
        val active = _currentSong.value ?: return
        if (currentQueue.isEmpty()) return
        val idx = currentQueue.indexOfFirst { it.id == active.id }
        val prevSong = when {
            idx > 0 -> currentQueue[idx - 1]
            else -> currentQueue.last()
        }
        playSong(prevSong, currentQueue)
    }

    fun toggleShuffle() {
        _shuffleEnabled.value = !_shuffleEnabled.value
    }

    fun cycleRepeatMode() {
        _repeatMode.value = when (_repeatMode.value) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
    }

    fun addToQueue(song: LocalSong) {
        val q = _queue.value.toMutableList()
        if (q.none { it.id == song.id }) {
            q.add(song)
            _queue.value = q
            showMessage("Added \"${song.title}\" to queue.")
        } else {
            showMessage("\"${song.title}\" is already in the queue.")
        }
    }

    fun playNextInQueue(song: LocalSong) {
        val active = _currentSong.value
        if (active == null) {
            playSong(song, listOf(song))
            return
        }
        val q = _queue.value.filterNot { it.id == song.id }.toMutableList()
        val idx = q.indexOfFirst { it.id == active.id }
        if (idx >= 0) q.add(idx + 1, song) else q.add(0, song)
        _queue.value = q
        showMessage("\"${song.title}\" will play next.")
    }

    fun removeFromQueue(songId: String) {
        val q = _queue.value.filterNot { it.id == songId }
        _queue.value = q
        if (_currentSong.value?.id == songId) {
            if (q.isNotEmpty()) playSong(q.first(), q) else stopPlayback()
        }
    }

    private fun handleTrackCompleted() {
        val active = _currentSong.value ?: return
        val currentQueue = _queue.value
        if (_repeatMode.value == RepeatMode.ONE) {
            playSong(active, currentQueue)
            return
        }
        if (currentQueue.isEmpty()) return
        if (_shuffleEnabled.value && currentQueue.size > 1) {
            val next = currentQueue.filter { it.id != active.id }.random()
            playSong(next, currentQueue)
            return
        }
        val idx = currentQueue.indexOfFirst { it.id == active.id }
        if (idx in 0 until currentQueue.lastIndex) {
            playSong(currentQueue[idx + 1], currentQueue)
        } else if (_repeatMode.value == RepeatMode.ALL) {
            playSong(currentQueue.first(), currentQueue)
        }
    }

    fun importAudioUris(uris: List<Uri>) {
        viewModelScope.launch {
            val added = phoneMusicManager.importAudioUris(uris)
            _snackbarMessage.value = if (added > 0) {
                "Added $added song${if (added == 1) "" else "s"} to your offline library."
            } else {
                "No new audio files added."
            }
        }
    }

    fun addAndScanFolder(treeUri: Uri) {
        viewModelScope.launch {
            val added = phoneMusicManager.addAndScanFolder(treeUri)
            _snackbarMessage.value = if (added > 0) {
                "Folder linked — found $added new song${if (added == 1) "" else "s"}."
            } else {
                "Folder linked. No new audio files found."
            }
        }
    }

    fun rescanAllFolders() {
        viewModelScope.launch {
            val added = phoneMusicManager.rescanAllFolders()
            _snackbarMessage.value = if (added > 0) {
                "Found $added new song${if (added == 1) "" else "s"}."
            } else {
                "All linked folders are up to date."
            }
        }
    }

    fun playIncomingAudioUri(uri: Uri) {
        viewModelScope.launch {
            val song = phoneMusicManager.importOrBuildSingleUri(uri)
            if (song != null) {
                playSong(song, songs.value)
            } else {
                _snackbarMessage.value = "Could not open this audio file."
            }
        }
    }

    fun removeSong(songId: String) {
        viewModelScope.launch {
            if (_currentSong.value?.id == songId) {
                stopPlayback()
            }
            _queue.value = _queue.value.filterNot { it.id == songId }
            phoneMusicManager.removeSong(songId)
            _snackbarMessage.value = "Removed song from library (file stays on your phone)."
        }
    }

    fun removeFolder(folderUri: String) {
        viewModelScope.launch {
            val activeFolder = _currentSong.value?.folderUri
            if (activeFolder == folderUri) {
                stopPlayback()
            }
            phoneMusicManager.removeFolder(folderUri)
            _snackbarMessage.value = "Folder removed from library."
        }
    }

    fun toggleFavourite(songId: String) {
        viewModelScope.launch {
            val nowFav = phoneMusicManager.toggleFavourite(songId)
            _snackbarMessage.value = if (nowFav) "Added to Favourites" else "Removed from Favourites"
        }
    }

    fun createPlaylist(name: String) {
        viewModelScope.launch {
            val pl = phoneMusicManager.createPlaylist(name)
            _snackbarMessage.value = if (pl != null) {
                "Created playlist \"${pl.name}\"."
            } else {
                "Please enter a playlist name."
            }
        }
    }

    fun createPlaylistWithSong(name: String, songId: String) {
        viewModelScope.launch {
            val pl = phoneMusicManager.createPlaylist(name)
            if (pl != null) {
                phoneMusicManager.addSongToPlaylist(pl.id, songId)
                _snackbarMessage.value = "Created \"${pl.name}\" and added song."
            } else {
                _snackbarMessage.value = "Please enter a playlist name."
            }
        }
    }

    fun renamePlaylist(playlistId: String, newName: String) {
        viewModelScope.launch {
            val ok = phoneMusicManager.renamePlaylist(playlistId, newName)
            if (ok) _snackbarMessage.value = "Playlist renamed."
        }
    }

    fun deletePlaylist(playlistId: String) {
        viewModelScope.launch {
            phoneMusicManager.deletePlaylist(playlistId)
            _snackbarMessage.value = "Playlist deleted."
        }
    }

    fun addSongToPlaylist(playlistId: String, songId: String) {
        viewModelScope.launch {
            val added = phoneMusicManager.addSongToPlaylist(playlistId, songId)
            _snackbarMessage.value = if (added) "Added to playlist." else "Song is already in that playlist."
        }
    }

    fun removeSongFromPlaylist(playlistId: String, songId: String) {
        viewModelScope.launch {
            phoneMusicManager.removeSongFromPlaylist(playlistId, songId)
            _snackbarMessage.value = "Removed from playlist."
        }
    }

    fun clearLibrary() {
        viewModelScope.launch {
            stopPlayback()
            _queue.value = emptyList()
            phoneMusicManager.clearLibrary()
            _snackbarMessage.value = "Library cleared. Your audio files remain safe on your phone."
        }
    }

    override fun onCleared() {
        sleepTimerJob?.cancel()
        audioPlayer.release()
        super.onCleared()
    }
}
