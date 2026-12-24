package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.LocalAlbumGroup
import com.example.model.LocalArtistGroup
import com.example.model.LocalSong
import com.example.model.PlaybackState
import com.example.ui.components.BossDeeArtwork
import com.example.ui.components.EmptyLibraryState
import com.example.ui.components.LocalSongRowCard
import com.example.ui.theme.OutlinePurple

private enum class GroupMode { ALBUMS, ARTISTS }

@Composable
fun LibraryGroupsScreen(
    albums: List<LocalAlbumGroup>,
    artists: List<LocalArtistGroup>,
    favouriteIds: Set<String>,
    playbackState: PlaybackState,
    onAddSongs: () -> Unit,
    onScanFolder: () -> Unit,
    onPlaySong: (LocalSong, List<LocalSong>) -> Unit,
    onPlayAll: (List<LocalSong>) -> Unit,
    onShuffleAll: (List<LocalSong>) -> Unit,
    onToggleFavourite: (String) -> Unit,
    onPlayNext: (LocalSong) -> Unit,
    onAddToQueue: (LocalSong) -> Unit,
    onAddToPlaylist: (LocalSong) -> Unit,
    contentPadding: PaddingValues = PaddingValues(0.dp)
) {
    var mode by remember { mutableStateOf(GroupMode.ALBUMS) }
    var selectedAlbumName by remember { mutableStateOf<String?>(null) }
    var selectedArtistName by remember { mutableStateOf<String?>(null) }

    val selectedAlbum = selectedAlbumName?.let { name -> albums.firstOrNull { it.name == name } }
    val selectedArtist = selectedArtistName?.let { name -> artists.firstOrNull { it.name == name } }

    if (selectedAlbum != null || selectedArtist != null) {
        BackHandler {
            selectedAlbumName = null
            selectedArtistName = null
        }
        val title = selectedAlbum?.name ?: selectedArtist?.name.orEmpty()
        val subtitle = selectedAlbum?.artist ?: "Artist"
        val cover = selectedAlbum?.coverPath ?: selectedArtist?.coverPath.orEmpty()
        val tracks = selectedAlbum?.songs ?: selectedArtist?.songs.orEmpty()

        Column(modifier = Modifier.fillMaxSize().padding(top = 8.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        selectedAlbumName = null
                        selectedArtistName = null
                    },
                    modifier = Modifier.testTag("group_back_btn")
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                BossDeeArtwork(
                    coverPath = cover,
                    contentDescription = title,
                    modifier = Modifier.size(48.dp),
                    shape = RoundedCornerShape(12.dp)
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "$subtitle • ${tracks.size} track${if (tracks.size == 1) "" else "s"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { onPlayAll(tracks) },
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Icon(Icons.Filled.PlayArrow, null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Play All")
                }
                OutlinedButton(
                    onClick = { onShuffleAll(tracks) },
                    modifier = Modifier.weight(1f).height(48.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                ) {
                    Icon(Icons.Filled.Shuffle, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Shuffle")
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
                items(tracks, key = { it.id }) { song ->
                    LocalSongRowCard(
                        song = song,
                        isCurrent = playbackState.currentSong?.id == song.id,
                        isPlaying = playbackState.playing && playbackState.currentSong?.id == song.id,
                        isFavourite = song.id in favouriteIds,
                        onPlayClick = { onPlaySong(song, tracks) },
                        onFavouriteClick = { onToggleFavourite(song.id) },
                        onPlayNextClick = { onPlayNext(song) },
                        onAddToQueueClick = { onAddToQueue(song) },
                        onAddToPlaylistClick = { onAddToPlaylist(song) }
                    )
                }
            }
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 12.dp)
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
            Text(
                text = "Albums & Artists",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Auto-grouped from your audio file tags",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilterChip(
                    selected = mode == GroupMode.ALBUMS,
                    onClick = { mode = GroupMode.ALBUMS },
                    leadingIcon = { Icon(Icons.Filled.Album, null, modifier = Modifier.size(18.dp)) },
                    label = { Text("Albums (${albums.size})") },
                    modifier = Modifier.testTag("mode_albums_chip")
                )
                FilterChip(
                    selected = mode == GroupMode.ARTISTS,
                    onClick = { mode = GroupMode.ARTISTS },
                    leadingIcon = { Icon(Icons.Filled.Person, null, modifier = Modifier.size(18.dp)) },
                    label = { Text("Artists (${artists.size})") },
                    modifier = Modifier.testTag("mode_artists_chip")
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        if (albums.isEmpty() && artists.isEmpty()) {
            BoxLikePadding(contentPadding) {
                EmptyLibraryState(
                    title = stringResource(R.string.empty_phone_title),
                    body = stringResource(R.string.empty_phone_body),
                    onAddSongs = onAddSongs,
                    onScanFolder = onScanFolder
                )
            }
        } else if (mode == GroupMode.ALBUMS) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 152.dp),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 4.dp,
                    bottom = contentPadding.calculateBottomPadding() + 24.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(albums, key = { it.name }) { album ->
                    GroupCard(
                        title = album.name,
                        subtitle = "${album.artist} • ${album.songs.size} track${if (album.songs.size == 1) "" else "s"}",
                        coverPath = album.coverPath,
                        onClick = { selectedAlbumName = album.name }
                    )
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 152.dp),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 4.dp,
                    bottom = contentPadding.calculateBottomPadding() + 24.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(artists, key = { it.name }) { artist ->
                    GroupCard(
                        title = artist.name,
                        subtitle = "${artist.songs.size} track${if (artist.songs.size == 1) "" else "s"}",
                        coverPath = artist.coverPath,
                        onClick = { selectedArtistName = artist.name }
                    )
                }
            }
        }
    }
}

@Composable
private fun BoxLikePadding(
    contentPadding: PaddingValues,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = 16.dp,
                end = 16.dp,
                bottom = contentPadding.calculateBottomPadding()
            )
    ) {
        content()
    }
}

@Composable
private fun GroupCard(
    title: String,
    subtitle: String,
    coverPath: String,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, OutlinePurple.copy(alpha = 0.65f))
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            BossDeeArtwork(
                coverPath = coverPath,
                contentDescription = title,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(132.dp),
                shape = RoundedCornerShape(14.dp)
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
