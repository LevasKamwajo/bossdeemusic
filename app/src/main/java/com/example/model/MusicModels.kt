package com.example.model

enum class RepeatMode {
    OFF,
    ALL,
    ONE
}

enum class SongSortOrder(val label: String) {
    RECENT("Recent"),
    TITLE("Title"),
    ARTIST("Artist"),
    ALBUM("Album"),
    DURATION("Duration")
}

data class LocalSong(
    val id: String,
    val title: String,
    val artist: String = "Unknown Artist",
    val albumName: String = "Phone Storage",
    val uriString: String,
    val localCoverPath: String = "",
    val durationMs: Long = 0L,
    val fileSizeBytes: Long = 0L,
    val folderUri: String = "",
    val addedAtMs: Long = 0L,
    val lastPlayedMs: Long = 0L,
    val playCount: Int = 0
)

data class LocalFolder(
    val uriString: String,
    val displayName: String,
    val addedAtMs: Long = 0L
)

data class LocalPlaylist(
    val id: String,
    val name: String,
    val songIds: List<String> = emptyList(),
    val createdAtMs: Long = 0L
)

data class LocalAlbumGroup(
    val name: String,
    val artist: String,
    val coverPath: String,
    val songs: List<LocalSong>
)

data class LocalArtistGroup(
    val name: String,
    val coverPath: String,
    val songs: List<LocalSong>
)

data class PlaybackState(
    val currentSong: LocalSong? = null,
    val queue: List<LocalSong> = emptyList(),
    val playing: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val volume: Float = 1.0f,
    val playbackSpeed: Float = 1.0f,
    val sleepTimerEndMs: Long? = null,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val errorMessage: String? = null
)

fun formatDurationMs(durationMs: Long): String {
    val totalSeconds = durationMs.coerceAtLeast(0L) / 1000L
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return "%d:%02d".format(minutes, seconds)
}

fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    return if (mb >= 1.0) "%.1f MB".format(mb) else "%.0f KB".format(kb.coerceAtLeast(1.0))
}
