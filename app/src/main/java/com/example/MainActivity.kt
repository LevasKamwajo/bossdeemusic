package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.LocalSong
import com.example.ui.components.AddToPlaylistDialog
import com.example.ui.components.MiniPlayerBar
import com.example.ui.screens.EqualizerSheet
import com.example.ui.screens.LibraryGroupsScreen
import com.example.ui.screens.MusicPlayerSheet
import com.example.ui.screens.OfflineAboutScreen
import com.example.ui.screens.OfflineHomeScreen
import com.example.ui.screens.OfflineSongsScreen
import com.example.ui.screens.PlaylistsScreen
import com.example.ui.theme.BossDeeTheme
import com.example.ui.theme.DeepPurpleBg
import com.example.viewmodel.BossDeeViewModel

private enum class OfflineTab(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    HOME(R.string.nav_home, Icons.Filled.Home, Icons.Outlined.Home, "nav_home"),
    SONGS(R.string.nav_songs, Icons.Filled.LibraryMusic, Icons.Outlined.LibraryMusic, "nav_songs"),
    PLAYLISTS(
        R.string.nav_playlists,
        Icons.AutoMirrored.Filled.QueueMusic,
        Icons.AutoMirrored.Outlined.QueueMusic,
        "nav_playlists"
    ),
    ALBUMS(R.string.nav_albums, Icons.Filled.Album, Icons.Outlined.Album, "nav_albums"),
    ABOUT(R.string.nav_about, Icons.Filled.Info, Icons.Outlined.Info, "nav_about")
}

class MainActivity : ComponentActivity() {

    private val viewModel: BossDeeViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        handleIncomingAudioIntent(intent)

        setContent {
            BossDeeTheme {
                BossDeeOfflineApp(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingAudioIntent(intent)
    }

    private fun handleIncomingAudioIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        val uri = intent.data ?: return
        viewModel.playIncomingAudioUri(uri)
    }
}

@Composable
private fun BossDeeOfflineApp(viewModel: BossDeeViewModel) {
    val context = LocalContext.current
    val songs by viewModel.songs.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val albums by viewModel.albums.collectAsStateWithLifecycle()
    val artists by viewModel.artists.collectAsStateWithLifecycle()
    val favouriteIds by viewModel.favouriteIds.collectAsStateWithLifecycle()
    val isScanning by viewModel.isScanning.collectAsStateWithLifecycle()
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
    val audioEffectsState by viewModel.audioEffectsState.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()

    var currentTab by rememberSaveable { mutableStateOf(OfflineTab.HOME) }
    var isPlayerExpanded by rememberSaveable { mutableStateOf(false) }
    var isEqualizerOpen by rememberSaveable { mutableStateOf(false) }
    var songForPlaylistPicker by remember { mutableStateOf<LocalSong?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(snackbarMessage) {
        val msg = snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearSnackbar()
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { }

    LaunchedEffect(playbackState.playing) {
        if (playbackState.playing && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    val addSongsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importAudioUris(uris)
        }
    }

    val scanFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            viewModel.addAndScanFolder(treeUri)
        }
    }

    val onAddSongs: () -> Unit = { addSongsLauncher.launch(arrayOf("audio/*")) }
    val onScanFolder: () -> Unit = { scanFolderLauncher.launch(null) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                Column {
                    if (playbackState.currentSong != null) {
                        MiniPlayerBar(
                            playbackState = playbackState,
                            onExpand = { isPlayerExpanded = true },
                            onTogglePlayPause = viewModel::togglePlayPause,
                            onSkipPrevious = viewModel::skipPrevious,
                            onSkipNext = viewModel::skipNext
                        )
                    }
                    if (!useRail) {
                        NavigationBar(
                            containerColor = DeepPurpleBg,
                            tonalElevation = 8.dp
                        ) {
                            OfflineTab.entries.forEach { tab ->
                                val selected = currentTab == tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { currentTab = tab },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = stringResource(tab.labelRes)
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = stringResource(tab.labelRes),
                                            maxLines = 1
                                        )
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    modifier = Modifier.testTag(tab.testTag)
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = innerPadding.calculateTopPadding())
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = DeepPurpleBg,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        OfflineTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                modifier = Modifier.testTag("${tab.testTag}_rail")
                            )
                        }
                    }
                }

                val screenPadding = PaddingValues(bottom = innerPadding.calculateBottomPadding())
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when (currentTab) {
                        OfflineTab.HOME -> OfflineHomeScreen(
                            songs = songs,
                            albumCount = albums.size,
                            artistCount = artists.size,
                            playlistCount = playlists.size,
                            favouriteIds = favouriteIds,
                            isScanning = isScanning,
                            hasFolders = folders.isNotEmpty(),
                            playbackState = playbackState,
                            onAddSongs = onAddSongs,
                            onScanFolder = onScanFolder,
                            onRescanFolders = viewModel::rescanAllFolders,
                            onPlaySong = viewModel::playSong,
                            onPlayAll = { list -> list.firstOrNull()?.let { viewModel.playSong(it, list) } },
                            onShuffleAll = viewModel::playShuffled,
                            onToggleFavourite = viewModel::toggleFavourite,
                            onPlayNext = viewModel::playNextInQueue,
                            onAddToQueue = viewModel::addToQueue,
                            onAddToPlaylist = { songForPlaylistPicker = it },
                            onOpenSongsTab = { currentTab = OfflineTab.SONGS },
                            onOpenPlaylistsTab = { currentTab = OfflineTab.PLAYLISTS },
                            onOpenEqualizer = { isEqualizerOpen = true },
                            eqEnabled = audioEffectsState.enabled,
                            contentPadding = screenPadding
                        )
                        OfflineTab.SONGS -> OfflineSongsScreen(
                            songs = songs,
                            favouriteIds = favouriteIds,
                            isScanning = isScanning,
                            hasFolders = folders.isNotEmpty(),
                            playbackState = playbackState,
                            onAddSongs = onAddSongs,
                            onScanFolder = onScanFolder,
                            onRescanFolders = viewModel::rescanAllFolders,
                            onPlaySong = viewModel::playSong,
                            onPlayAll = { list -> list.firstOrNull()?.let { viewModel.playSong(it, list) } },
                            onShuffleAll = viewModel::playShuffled,
                            onToggleFavourite = viewModel::toggleFavourite,
                            onPlayNext = viewModel::playNextInQueue,
                            onAddToQueue = viewModel::addToQueue,
                            onAddToPlaylist = { songForPlaylistPicker = it },
                            onRemoveSong = viewModel::removeSong,
                            contentPadding = screenPadding
                        )
                        OfflineTab.PLAYLISTS -> PlaylistsScreen(
                            songs = songs,
                            playlists = playlists,
                            favouriteIds = favouriteIds,
                            playbackState = playbackState,
                            onCreatePlaylist = viewModel::createPlaylist,
                            onRenamePlaylist = viewModel::renamePlaylist,
                            onDeletePlaylist = viewModel::deletePlaylist,
                            onAddSongToPlaylist = viewModel::addSongToPlaylist,
                            onRemoveSongFromPlaylist = viewModel::removeSongFromPlaylist,
                            onPlaySong = viewModel::playSong,
                            onPlayAll = { list -> list.firstOrNull()?.let { viewModel.playSong(it, list) } },
                            onShuffleAll = viewModel::playShuffled,
                            onToggleFavourite = viewModel::toggleFavourite,
                            onPlayNext = viewModel::playNextInQueue,
                            onAddToQueue = viewModel::addToQueue,
                            onAddToOtherPlaylist = { songForPlaylistPicker = it },
                            contentPadding = screenPadding
                        )
                        OfflineTab.ALBUMS -> LibraryGroupsScreen(
                            albums = albums,
                            artists = artists,
                            favouriteIds = favouriteIds,
                            playbackState = playbackState,
                            onAddSongs = onAddSongs,
                            onScanFolder = onScanFolder,
                            onPlaySong = viewModel::playSong,
                            onPlayAll = { list -> list.firstOrNull()?.let { viewModel.playSong(it, list) } },
                            onShuffleAll = viewModel::playShuffled,
                            onToggleFavourite = viewModel::toggleFavourite,
                            onPlayNext = viewModel::playNextInQueue,
                            onAddToQueue = viewModel::addToQueue,
                            onAddToPlaylist = { songForPlaylistPicker = it },
                            contentPadding = screenPadding
                        )
                        OfflineTab.ABOUT -> OfflineAboutScreen(
                            songs = songs,
                            folders = folders,
                            albumCount = albums.size,
                            artistCount = artists.size,
                            playlistCount = playlists.size,
                            isScanning = isScanning,
                            onAddSongs = onAddSongs,
                            onScanFolder = onScanFolder,
                            onRescanFolders = viewModel::rescanAllFolders,
                            onRemoveFolder = viewModel::removeFolder,
                            onClearLibrary = viewModel::clearLibrary,
                            onShowMessage = viewModel::showMessage,
                            contentPadding = screenPadding
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = isPlayerExpanded && playbackState.currentSong != null,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut()
        ) {
            MusicPlayerSheet(
                playbackState = playbackState,
                isFavourite = playbackState.currentSong?.id in favouriteIds,
                onDismiss = { isPlayerExpanded = false },
                onTogglePlayPause = viewModel::togglePlayPause,
                onSkipNext = viewModel::skipNext,
                onSkipPrevious = viewModel::skipPrevious,
                onSeekTo = viewModel::seekTo,
                onVolumeChange = viewModel::setVolume,
                onSpeedChange = viewModel::setPlaybackSpeed,
                onSleepTimerSelect = viewModel::setSleepTimerMinutes,
                onToggleShuffle = viewModel::toggleShuffle,
                onCycleRepeat = viewModel::cycleRepeatMode,
                onToggleFavourite = viewModel::toggleFavourite,
                onAddToPlaylist = { songForPlaylistPicker = it },
                onPlayFromQueue = { s -> viewModel.playSong(s, playbackState.queue) },
                onRemoveFromQueue = viewModel::removeFromQueue,
                eqEnabled = audioEffectsState.enabled,
                onOpenEqualizer = { isEqualizerOpen = true }
            )
        }

        AnimatedVisibility(
            visible = isEqualizerOpen,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut()
        ) {
            EqualizerSheet(
                effectsState = audioEffectsState,
                onDismiss = { isEqualizerOpen = false },
                onToggleEnabled = viewModel::setEqEnabled,
                onSelectPreset = viewModel::applyEqPreset,
                onBandLevelChange = viewModel::setEqBandLevel,
                onBassBoostChange = viewModel::setBassBoostStrength,
                onVirtualizerChange = viewModel::setVirtualizerStrength,
                onReset = viewModel::resetAudioEffects
            )
        }
    }

    songForPlaylistPicker?.let { song ->
        AddToPlaylistDialog(
            song = song,
            playlists = playlists,
            onDismiss = { songForPlaylistPicker = null },
            onSelectPlaylist = { playlistId -> viewModel.addSongToPlaylist(playlistId, song.id) },
            onCreateAndAdd = { name -> viewModel.createPlaylistWithSong(name, song.id) }
        )
    }
}
