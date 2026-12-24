package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.LocalSong
import com.example.model.PlaybackState
import com.example.model.SongSortOrder
import com.example.ui.components.EmptyLibraryState
import com.example.ui.components.LocalSongRowCard
import com.example.ui.components.OfflineBadge
import com.example.ui.theme.DangerPink

private enum class SongFilterTab(val label: String) {
    ALL("All"),
    FAVOURITES("Favourites"),
    MOST_PLAYED("Most Played")
}

@Composable
fun OfflineSongsScreen(
    songs: List<LocalSong>,
    favouriteIds: Set<String>,
    isScanning: Boolean,
    hasFolders: Boolean,
    playbackState: PlaybackState,
    onAddSongs: () -> Unit,
    onScanFolder: () -> Unit,
    onRescanFolders: () -> Unit,
    onPlaySong: (LocalSong, List<LocalSong>) -> Unit,
    onPlayAll: (List<LocalSong>) -> Unit,
    onShuffleAll: (List<LocalSong>) -> Unit,
    onToggleFavourite: (String) -> Unit,
    onPlayNext: (LocalSong) -> Unit,
    onAddToQueue: (LocalSong) -> Unit,
    onAddToPlaylist: (LocalSong) -> Unit,
    onRemoveSong: (String) -> Unit,
    contentPadding: PaddingValues = PaddingValues(0.dp)
) {
    var query by remember { mutableStateOf("") }
    var filterTab by remember { mutableStateOf(SongFilterTab.ALL) }
    var sortOrder by remember { mutableStateOf(SongSortOrder.RECENT) }
    var pendingDelete by remember { mutableStateOf<LocalSong?>(null) }

    val visibleSongs = remember(songs, favouriteIds, query, filterTab, sortOrder) {
        val trimmed = query.trim().lowercase()
        val filtered = songs.filter { song ->
            val matchesFilter = when (filterTab) {
                SongFilterTab.ALL -> true
                SongFilterTab.FAVOURITES -> song.id in favouriteIds
                SongFilterTab.MOST_PLAYED -> song.playCount > 0
            }
            val matchesQuery = trimmed.isEmpty() ||
                song.title.lowercase().contains(trimmed) ||
                song.artist.lowercase().contains(trimmed) ||
                song.albumName.lowercase().contains(trimmed)
            matchesFilter && matchesQuery
        }
        when (sortOrder) {
            SongSortOrder.RECENT -> filtered.sortedByDescending { it.addedAtMs }
            SongSortOrder.TITLE -> filtered.sortedBy { it.title.lowercase() }
            SongSortOrder.ARTIST -> filtered.sortedBy { it.artist.lowercase() }
            SongSortOrder.ALBUM -> filtered.sortedBy { it.albumName.lowercase() }
            SongSortOrder.DURATION -> filtered.sortedByDescending { it.durationMs }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = "All Songs",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "${visibleSongs.size} of ${songs.size} offline tracks",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (hasFolders) {
                    IconButton(
                        onClick = onRescanFolders,
                        enabled = !isScanning,
                        modifier = Modifier.testTag("songs_rescan_btn")
                    ) {
                        Icon(
                            Icons.Filled.Refresh,
                            contentDescription = "Rescan folders",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                OfflineBadge()
            }
        }

        if (isScanning) {
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                color = MaterialTheme.colorScheme.primary
            )
        }

        Spacer(Modifier.height(10.dp))

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Search songs, artists, albums...") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = "" }) {
                        Icon(Icons.Filled.Clear, contentDescription = "Clear search")
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .testTag("songs_search_input")
        )

        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SongFilterTab.entries.forEach { tab ->
                FilterChip(
                    selected = filterTab == tab,
                    onClick = { filterTab = tab },
                    label = { Text(tab.label) },
                    modifier = Modifier.testTag("filter_${tab.name.lowercase()}")
                )
            }
            SongSortOrder.entries.forEach { order ->
                FilterChip(
                    selected = sortOrder == order,
                    onClick = { sortOrder = order },
                    label = { Text("Sort: ${order.label}") },
                    modifier = Modifier.testTag("sort_${order.name.lowercase()}")
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onAddSongs,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("songs_add_btn"),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                contentPadding = PaddingValues(horizontal = 10.dp)
            ) {
                Icon(Icons.Filled.Add, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Add Songs", maxLines = 1)
            }
            OutlinedButton(
                onClick = onScanFolder,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("songs_scan_folder_btn"),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                contentPadding = PaddingValues(horizontal = 10.dp)
            ) {
                Icon(Icons.Filled.CreateNewFolder, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Scan Folder", maxLines = 1)
            }
        }

        if (visibleSongs.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("songs_play_all_btn"),
                    onClick = { onPlayAll(visibleSongs) },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            Icons.Filled.PlayArrow,
                            null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "Play All",
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("songs_shuffle_btn"),
                    onClick = { onShuffleAll(visibleSongs) },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            Icons.Filled.Shuffle,
                            null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "Shuffle",
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("offline_songs_list"),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 4.dp,
                bottom = contentPadding.calculateBottomPadding() + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (songs.isEmpty()) {
                item {
                    EmptyLibraryState(
                        title = stringResource(R.string.empty_phone_title),
                        body = stringResource(R.string.empty_phone_body),
                        onAddSongs = onAddSongs,
                        onScanFolder = onScanFolder
                    )
                }
            } else if (visibleSongs.isEmpty()) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer
                    ) {
                        Text(
                            text = "No tracks match your current search or filter.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(24.dp)
                        )
                    }
                }
            } else {
                items(visibleSongs, key = { it.id }) { song ->
                    LocalSongRowCard(
                        song = song,
                        isCurrent = playbackState.currentSong?.id == song.id,
                        isPlaying = playbackState.playing && playbackState.currentSong?.id == song.id,
                        isFavourite = song.id in favouriteIds,
                        onPlayClick = { onPlaySong(song, visibleSongs) },
                        onFavouriteClick = { onToggleFavourite(song.id) },
                        onPlayNextClick = { onPlayNext(song) },
                        onAddToQueueClick = { onAddToQueue(song) },
                        onAddToPlaylistClick = { onAddToPlaylist(song) },
                        onRemoveClick = { pendingDelete = song }
                    )
                }
            }
        }
    }

    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Remove from Library?") },
            text = {
                Text("\"${target.title}\" will be removed from BossDee Music only. Your original audio file will remain untouched on your phone.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRemoveSong(target.id)
                        pendingDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerPink)
                ) {
                    Text("Remove")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}
