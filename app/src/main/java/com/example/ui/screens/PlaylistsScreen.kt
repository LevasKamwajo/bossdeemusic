package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.LocalPlaylist
import com.example.model.LocalSong
import com.example.model.PlaybackState
import com.example.ui.components.BossDeeArtwork
import com.example.ui.components.LocalSongRowCard
import com.example.ui.theme.BossGold
import com.example.ui.theme.DangerPink
import com.example.ui.theme.DeepNeonContainer
import com.example.ui.theme.OutlinePurple

private sealed class ActivePlaylistSelection {
    data object Favourites : ActivePlaylistSelection()
    data object RecentlyPlayed : ActivePlaylistSelection()
    data object MostPlayed : ActivePlaylistSelection()
    data class Custom(val playlistId: String) : ActivePlaylistSelection()
}

@Composable
fun PlaylistsScreen(
    songs: List<LocalSong>,
    playlists: List<LocalPlaylist>,
    favouriteIds: Set<String>,
    playbackState: PlaybackState,
    onCreatePlaylist: (String) -> Unit,
    onRenamePlaylist: (String, String) -> Unit,
    onDeletePlaylist: (String) -> Unit,
    onAddSongToPlaylist: (String, String) -> Unit,
    onRemoveSongFromPlaylist: (String, String) -> Unit,
    onPlaySong: (LocalSong, List<LocalSong>) -> Unit,
    onPlayAll: (List<LocalSong>) -> Unit,
    onShuffleAll: (List<LocalSong>) -> Unit,
    onToggleFavourite: (String) -> Unit,
    onPlayNext: (LocalSong) -> Unit,
    onAddToQueue: (LocalSong) -> Unit,
    onAddToOtherPlaylist: (LocalSong) -> Unit,
    contentPadding: PaddingValues = PaddingValues(0.dp)
) {
    var selection by remember { mutableStateOf<ActivePlaylistSelection?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var renamingPlaylist by remember { mutableStateOf<LocalPlaylist?>(null) }
    var deletingPlaylist by remember { mutableStateOf<LocalPlaylist?>(null) }
    var showAddTracksDialog by remember { mutableStateOf<LocalPlaylist?>(null) }

    val songMap = remember(songs) { songs.associateBy { it.id } }
    val favSongs = remember(songs, favouriteIds) { songs.filter { it.id in favouriteIds } }
    val recentSongs = remember(songs) {
        songs.filter { it.lastPlayedMs > 0L }.sortedByDescending { it.lastPlayedMs }
    }
    val mostPlayedSongs = remember(songs) {
        songs.filter { it.playCount > 0 }.sortedByDescending { it.playCount }
    }

    val currentSelection = selection
    if (currentSelection != null) {
        BackHandler { selection = null }
        val customPl = (currentSelection as? ActivePlaylistSelection.Custom)?.let { c ->
            playlists.firstOrNull { it.id == c.playlistId }
        }
        if (currentSelection is ActivePlaylistSelection.Custom && customPl == null) {
            selection = null
        } else {
            val detailTitle = when (currentSelection) {
                ActivePlaylistSelection.Favourites -> "Favourites"
                ActivePlaylistSelection.RecentlyPlayed -> "Recently Played"
                ActivePlaylistSelection.MostPlayed -> "Most Played"
                is ActivePlaylistSelection.Custom -> customPl?.name ?: "Playlist"
            }
            val detailSongs = when (currentSelection) {
                ActivePlaylistSelection.Favourites -> favSongs
                ActivePlaylistSelection.RecentlyPlayed -> recentSongs
                ActivePlaylistSelection.MostPlayed -> mostPlayedSongs
                is ActivePlaylistSelection.Custom -> customPl?.songIds?.mapNotNull { songMap[it] }.orEmpty()
            }

            Column(modifier = Modifier.fillMaxSize().padding(top = 8.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { selection = null },
                        modifier = Modifier.testTag("playlist_back_btn")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to playlists",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = detailTitle,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${detailSongs.size} track${if (detailSongs.size == 1) "" else "s"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (customPl != null) {
                        IconButton(onClick = { showAddTracksDialog = customPl }) {
                            Icon(Icons.Filled.Add, contentDescription = "Add songs to playlist", tint = MaterialTheme.colorScheme.primary)
                        }
                        IconButton(onClick = { renamingPlaylist = customPl }) {
                            Icon(Icons.Filled.Edit, contentDescription = "Rename playlist", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { deletingPlaylist = customPl }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Delete playlist", tint = DangerPink)
                        }
                    }
                }

                if (detailSongs.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { onPlayAll(detailSongs) },
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) {
                            Icon(Icons.Filled.PlayArrow, null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Play All")
                        }
                        OutlinedButton(
                            onClick = { onShuffleAll(detailSongs) },
                            modifier = Modifier.weight(1f).height(48.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                        ) {
                            Icon(Icons.Filled.Shuffle, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Shuffle")
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 4.dp,
                        bottom = contentPadding.calculateBottomPadding() + 24.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (detailSongs.isEmpty()) {
                        item {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(1.dp, OutlinePurple)
                            ) {
                                Column(
                                    modifier = Modifier.padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = "No tracks in this playlist yet.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (customPl != null && songs.isNotEmpty()) {
                                        Button(onClick = { showAddTracksDialog = customPl }) {
                                            Icon(Icons.Filled.Add, null)
                                            Spacer(Modifier.width(6.dp))
                                            Text("Add Songs")
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        items(detailSongs, key = { it.id }) { song ->
                            LocalSongRowCard(
                                song = song,
                                isCurrent = playbackState.currentSong?.id == song.id,
                                isPlaying = playbackState.playing && playbackState.currentSong?.id == song.id,
                                isFavourite = song.id in favouriteIds,
                                onPlayClick = { onPlaySong(song, detailSongs) },
                                onFavouriteClick = { onToggleFavourite(song.id) },
                                onPlayNextClick = { onPlayNext(song) },
                                onAddToQueueClick = { onAddToQueue(song) },
                                onAddToPlaylistClick = { onAddToOtherPlaylist(song) },
                                onRemoveClick = if (customPl != null) {
                                    { onRemoveSongFromPlaylist(customPl.id, song.id) }
                                } else null,
                                removeLabel = "Remove from Playlist"
                            )
                        }
                    }
                }
            }
        }
    } else {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("playlists_list"),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 12.dp,
                bottom = contentPadding.calculateBottomPadding() + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = "Playlists",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Smart lists & your saved offline mixes",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Button(
                        onClick = { showCreateDialog = true },
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("create_playlist_btn"),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                    ) {
                        Icon(Icons.Filled.Add, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("New")
                    }
                }
            }

            item {
                Text(
                    text = "Smart Playlists",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            item {
                SmartPlaylistCard(
                    title = "Favourites",
                    subtitle = "${favSongs.size} track${if (favSongs.size == 1) "" else "s"}",
                    icon = Icons.Filled.Favorite,
                    tint = DangerPink,
                    onClick = { selection = ActivePlaylistSelection.Favourites }
                )
            }
            item {
                SmartPlaylistCard(
                    title = "Recently Played",
                    subtitle = "${recentSongs.size} track${if (recentSongs.size == 1) "" else "s"}",
                    icon = Icons.Filled.History,
                    tint = MaterialTheme.colorScheme.primary,
                    onClick = { selection = ActivePlaylistSelection.RecentlyPlayed }
                )
            }
            item {
                SmartPlaylistCard(
                    title = "Most Played",
                    subtitle = "${mostPlayedSongs.size} track${if (mostPlayedSongs.size == 1) "" else "s"}",
                    icon = Icons.Filled.TrendingUp,
                    tint = BossGold,
                    onClick = { selection = ActivePlaylistSelection.MostPlayed }
                )
            }

            item {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Your Playlists (${playlists.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            if (playlists.isEmpty()) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, OutlinePurple)
                    ) {
                        Column(
                            modifier = Modifier.padding(22.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.QueueMusic,
                                null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(34.dp)
                            )
                            Text(
                                text = "Create your own offline mixtapes and workout playlists.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(playlists, key = { it.id }) { pl ->
                    val plSongs = pl.songIds.mapNotNull { songMap[it] }
                    val cover = plSongs.firstOrNull { it.localCoverPath.isNotBlank() }?.localCoverPath.orEmpty()
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selection = ActivePlaylistSelection.Custom(pl.id) }
                            .testTag("playlist_card_${pl.id}"),
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, OutlinePurple.copy(alpha = 0.7f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            BossDeeArtwork(
                                coverPath = cover,
                                contentDescription = pl.name,
                                modifier = Modifier.size(54.dp),
                                shape = RoundedCornerShape(12.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = pl.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${plSongs.size} track${if (plSongs.size == 1) "" else "s"}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { renamingPlaylist = pl }) {
                                Icon(Icons.Filled.Edit, contentDescription = "Rename", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { deletingPlaylist = pl }) {
                                Icon(Icons.Filled.Delete, contentDescription = "Delete", tint = DangerPink)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        PlaylistNameDialog(
            title = "Create Playlist",
            initialName = "",
            confirmLabel = "Create",
            onDismiss = { showCreateDialog = false },
            onConfirm = { name ->
                onCreatePlaylist(name)
                showCreateDialog = false
            }
        )
    }

    renamingPlaylist?.let { pl ->
        PlaylistNameDialog(
            title = "Rename Playlist",
            initialName = pl.name,
            confirmLabel = "Save",
            onDismiss = { renamingPlaylist = null },
            onConfirm = { name ->
                onRenamePlaylist(pl.id, name)
                renamingPlaylist = null
            }
        )
    }

    deletingPlaylist?.let { pl ->
        AlertDialog(
            onDismissRequest = { deletingPlaylist = null },
            title = { Text("Delete Playlist?") },
            text = { Text("Delete \"${pl.name}\"? Your songs will remain in your library and on your phone.") },
            confirmButton = {
                Button(
                    onClick = {
                        onDeletePlaylist(pl.id)
                        deletingPlaylist = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerPink)
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingPlaylist = null }) { Text("Cancel") }
            }
        )
    }

    showAddTracksDialog?.let { pl ->
        val candidates = songs.filterNot { it.id in pl.songIds }
        AlertDialog(
            onDismissRequest = { showAddTracksDialog = null },
            title = { Text("Add Songs to ${pl.name}") },
            text = {
                if (candidates.isEmpty()) {
                    Text("All songs from your library are already in this playlist.")
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height((candidates.size * 58).coerceAtMost(280).dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(candidates, key = { it.id }) { s ->
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onAddSongToPlaylist(pl.id, s.id)
                                        showAddTracksDialog = pl.copy(songIds = pl.songIds + s.id)
                                    },
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            s.title,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            s.artist,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1
                                        )
                                    }
                                    Icon(Icons.Filled.Add, contentDescription = "Add", tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAddTracksDialog = null }) { Text("Done") }
            }
        )
    }
}

@Composable
private fun SmartPlaylistCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    tint: Color,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("smart_${title.lowercase().replace(' ', '_')}"),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, OutlinePurple.copy(alpha = 0.7f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clickable(onClick = onClick),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    shape = RoundedCornerShape(14.dp),
                    color = DeepNeonContainer
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
                    }
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                imageVector = Icons.Filled.PlayArrow,
                contentDescription = "Open $title",
                tint = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun PlaylistNameDialog(
    title: String,
    initialName: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Playlist name") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("playlist_name_input")
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(name.trim()) },
                enabled = name.trim().isNotEmpty(),
                modifier = Modifier.testTag("playlist_confirm_btn")
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
