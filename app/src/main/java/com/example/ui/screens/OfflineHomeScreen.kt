package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.LocalSong
import com.example.model.PlaybackState
import com.example.model.formatBytes
import com.example.ui.components.BossDeeArtwork
import com.example.ui.components.LocalSongRowCard
import com.example.ui.theme.BossGold
import com.example.ui.theme.DangerPink
import com.example.ui.theme.DeepNeonContainer
import com.example.ui.theme.OutlinePurple

@Composable
fun OfflineHomeScreen(
    songs: List<LocalSong>,
    albumCount: Int,
    artistCount: Int,
    playlistCount: Int,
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
    onOpenSongsTab: () -> Unit,
    onOpenPlaylistsTab: () -> Unit,
    onOpenEqualizer: () -> Unit = {},
    eqEnabled: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(0.dp)
) {
    val totalBytes = remember(songs) { songs.sumOf { it.fileSizeBytes } }
    val recentlyPlayed = remember(songs) {
        songs.filter { it.lastPlayedMs > 0L }.sortedByDescending { it.lastPlayedMs }.take(8)
    }
    val recentlyAdded = remember(songs) {
        songs.sortedByDescending { it.addedAtMs }.take(10)
    }
    val favouriteSongs = remember(songs, favouriteIds) {
        songs.filter { it.id in favouriteIds }.take(6)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("offline_home_list"),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 12.dp,
            bottom = contentPadding.calculateBottomPadding() + 24.dp
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            HeroWelcomeCard(
                songCount = songs.size,
                hasFolders = hasFolders,
                isScanning = isScanning,
                onAddSongs = onAddSongs,
                onScanFolder = onScanFolder,
                onRescanFolders = onRescanFolders
            )
        }

        if (isScanning) {
            item {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp)),
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        if (songs.isEmpty()) {
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("home_empty_tip_card"),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, OutlinePurple)
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.empty_phone_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Use Add Songs or Scan Folder above to load MP3, M4A, WAV, or FLAC files. Everything stays on your phone and plays 100% offline.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            item {
                LibraryStatsRow(
                    songCount = songs.size,
                    albumCount = albumCount,
                    artistCount = artistCount,
                    playlistCount = playlistCount,
                    storageLabel = formatBytes(totalBytes),
                    onOpenSongsTab = onOpenSongsTab,
                    onOpenPlaylistsTab = onOpenPlaylistsTab
                )
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { onPlayAll(songs) },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("home_play_all_btn"),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                    ) {
                        Icon(Icons.Filled.PlayArrow, null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Play All", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = { onShuffleAll(songs) },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("home_shuffle_all_btn"),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                    ) {
                        Icon(Icons.Filled.Shuffle, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Shuffle All", fontWeight = FontWeight.Bold)
                    }
                    Surface(
                        modifier = Modifier
                            .size(48.dp)
                            .clickable(onClick = onOpenEqualizer)
                            .testTag("home_eq_btn"),
                        shape = RoundedCornerShape(14.dp),
                        color = if (eqEnabled) DeepNeonContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(1.dp, if (eqEnabled) BossGold else OutlinePurple)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.GraphicEq,
                                contentDescription = "Equalizer and Bass Boost",
                                tint = if (eqEnabled) BossGold else MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            if (recentlyPlayed.isNotEmpty()) {
                item {
                    SectionHeader(
                        title = "Recently Played",
                        actionLabel = "See all",
                        onAction = onOpenSongsTab
                    )
                }
                item {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(recentlyPlayed, key = { "rp_${it.id}" }) { song ->
                            QuickTrackCard(
                                song = song,
                                isCurrent = playbackState.currentSong?.id == song.id,
                                isPlaying = playbackState.playing && playbackState.currentSong?.id == song.id,
                                onClick = { onPlaySong(song, recentlyPlayed) }
                            )
                        }
                    }
                }
            }

            if (favouriteSongs.isNotEmpty()) {
                item {
                    SectionHeader(
                        title = "Favourites",
                        actionLabel = "Playlists",
                        onAction = onOpenPlaylistsTab
                    )
                }
                item {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(favouriteSongs, key = { "fav_${it.id}" }) { song ->
                            QuickTrackCard(
                                song = song,
                                isCurrent = playbackState.currentSong?.id == song.id,
                                isPlaying = playbackState.playing && playbackState.currentSong?.id == song.id,
                                showHeart = true,
                                onClick = { onPlaySong(song, favouriteSongs) }
                            )
                        }
                    }
                }
            }

            item {
                SectionHeader(
                    title = "Recently Added",
                    actionLabel = "All (${songs.size})",
                    onAction = onOpenSongsTab
                )
            }

            items(recentlyAdded, key = { "ra_${it.id}" }) { song ->
                LocalSongRowCard(
                    song = song,
                    isCurrent = playbackState.currentSong?.id == song.id,
                    isPlaying = playbackState.playing && playbackState.currentSong?.id == song.id,
                    isFavourite = song.id in favouriteIds,
                    onPlayClick = { onPlaySong(song, recentlyAdded) },
                    onFavouriteClick = { onToggleFavourite(song.id) },
                    onPlayNextClick = { onPlayNext(song) },
                    onAddToQueueClick = { onAddToQueue(song) },
                    onAddToPlaylistClick = { onAddToPlaylist(song) }
                )
            }
        }
    }
}

@Composable
private fun HeroWelcomeCard(
    songCount: Int,
    hasFolders: Boolean,
    isScanning: Boolean,
    onAddSongs: () -> Unit,
    onScanFolder: () -> Unit,
    onRescanFolders: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        listOf(
                            DeepNeonContainer,
                            MaterialTheme.colorScheme.surfaceContainer,
                            MaterialTheme.colorScheme.background
                        )
                    )
                )
                .padding(18.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_boss_dee_logo),
                        contentDescription = stringResource(R.string.logo_cd),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(58.dp)
                            .clip(RoundedCornerShape(16.dp))
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.welcome_title),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(R.string.tagline),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = BossGold
                        )
                    }
                }

                Text(
                    text = if (songCount > 0) {
                        "100% offline • $songCount track${if (songCount == 1) "" else "s"} ready on your phone. No internet required."
                    } else {
                        "Play MP3, M4A, WAV & FLAC directly from your phone storage. Zero internet, zero accounts."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onAddSongs,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("home_add_songs_btn"),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        contentPadding = PaddingValues(horizontal = 12.dp)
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
                            .testTag("home_scan_folder_btn"),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                        contentPadding = PaddingValues(horizontal = 12.dp)
                    ) {
                        Icon(Icons.Filled.CreateNewFolder, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Scan Folder", maxLines = 1)
                    }
                    if (hasFolders) {
                        Surface(
                            modifier = Modifier
                                .size(48.dp)
                                .clickable(enabled = !isScanning, onClick = onRescanFolders)
                                .testTag("home_rescan_btn"),
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(1.dp, OutlinePurple)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = "Rescan folders",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryStatsRow(
    songCount: Int,
    albumCount: Int,
    artistCount: Int,
    playlistCount: Int,
    storageLabel: String,
    onOpenSongsTab: () -> Unit,
    onOpenPlaylistsTab: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        StatChip(
            value = "$songCount",
            label = "Songs",
            icon = Icons.Filled.LibraryMusic,
            modifier = Modifier
                .weight(1f)
                .clickable(onClick = onOpenSongsTab)
        )
        StatChip(
            value = "$albumCount",
            label = "Albums",
            icon = Icons.Filled.Album,
            modifier = Modifier.weight(1f)
        )
        StatChip(
            value = "$playlistCount",
            label = "Lists",
            icon = Icons.Filled.Favorite,
            modifier = Modifier
                .weight(1f)
                .clickable(onClick = onOpenPlaylistsTab)
        )
        StatChip(
            value = storageLabel,
            label = "$artistCount art.",
            icon = Icons.Filled.GraphicEq,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun StatChip(
    value: String,
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, OutlinePurple.copy(alpha = 0.65f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun SectionHeader(
    title: String,
    actionLabel: String,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        TextButton(onClick = onAction) {
            Text(actionLabel, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun QuickTrackCard(
    song: LocalSong,
    isCurrent: Boolean,
    isPlaying: Boolean,
    showHeart: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .width(138.dp)
            .clickable(onClick = onClick)
            .testTag("quick_card_${song.id}"),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            width = if (isCurrent) 1.5.dp else 1.dp,
            color = if (isCurrent) MaterialTheme.colorScheme.primary else OutlinePurple.copy(alpha = 0.6f)
        )
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(114.dp)
            ) {
                BossDeeArtwork(
                    coverPath = song.localCoverPath,
                    contentDescription = song.title,
                    modifier = Modifier.fillMaxSize(),
                    shape = RoundedCornerShape(12.dp)
                )
                if (showHeart) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.72f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Favorite,
                            contentDescription = "Favourite",
                            tint = DangerPink,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Filled.GraphicEq else Icons.Filled.PlayArrow,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = song.title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = song.artist,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
