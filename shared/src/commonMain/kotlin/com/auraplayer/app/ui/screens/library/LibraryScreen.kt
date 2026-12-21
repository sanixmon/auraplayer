package com.auraplayer.app.ui.screens.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.auraplayer.app.data.model.Track
import com.auraplayer.app.data.repository.LibrarySortOrder
import com.auraplayer.app.platform.rememberPlatformMediaActions
import com.auraplayer.app.ui.components.TrackListItem
import com.auraplayer.app.ui.desktop.DesktopLibraryContent
import com.auraplayer.app.ui.navigation.LocalIsDesktopLayout

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    activeTrackId: Long?,
    playbackNotice: String? = null,
    onPlayTracks: (List<Track>, Int) -> Unit,
    onNavigateToPlaylists: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()

    val mediaActions = rememberPlatformMediaActions(
        onPermissionResult = { granted ->
            if (granted) {
                viewModel.syncLibrary(silent = true)
            }
        }
    )

    LaunchedEffect(mediaActions.hasLibraryPermission) {
        if (mediaActions.hasLibraryPermission && state.tracks.isEmpty()) {
            viewModel.syncLibrary(silent = true)
        }
    }

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearStatusMessage()
    }

    if (LocalIsDesktopLayout.current) {
        DesktopLibraryContent(
            state = state,
            viewModel = viewModel,
            activeTrackId = activeTrackId,
            playbackNotice = playbackNotice,
            mediaActions = mediaActions,
            snackbarHostState = snackbarHostState,
            onPlayTracks = onPlayTracks,
            onNavigateToPlaylists = onNavigateToPlaylists,
            modifier = modifier
        )
        return
    }

    var sortMenuExpanded by remember { mutableStateOf(false) }
    var showAddSheet by remember { mutableStateOf(false) }
    var trackPendingPlaylist by remember { mutableStateOf<Track?>(null) }

    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .statusBarsPadding()
            ) {
                TopAppBar(
                    title = {
                        Column {
                            Text("Songs", style = MaterialTheme.typography.titleLarge)
                            if (state.tracks.isNotEmpty()) {
                                Text(
                                    text = "${state.tracks.size} songs",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    },
                    windowInsets = WindowInsets(0, 0, 0, 0),
                    scrollBehavior = scrollBehavior,
                    actions = {
                        IconButton(onClick = { showAddSheet = true }) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = "Add music"
                            )
                        }
                        Box {
                            IconButton(onClick = { sortMenuExpanded = true }) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Sort,
                                    contentDescription = "Sort"
                                )
                            }
                            DropdownMenu(
                                expanded = sortMenuExpanded,
                                onDismissRequest = { sortMenuExpanded = false }
                            ) {
                                LibrarySortOrder.entries.forEach { order ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = if (order == state.sortOrder) {
                                                    "• ${order.displayName}"
                                                } else {
                                                    order.displayName
                                                }
                                            )
                                        },
                                        onClick = {
                                            viewModel.onSortOrderSelected(order)
                                            sortMenuExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                        IconButton(
                            onClick = {
                                if (mediaActions.hasLibraryPermission) {
                                    viewModel.syncLibrary(silent = false)
                                } else {
                                    mediaActions.requestLibraryPermission()
                                }
                            }
                        ) {
                            if (state.isScanning) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "Rescan"
                                )
                            }
                        }
                    }
                )

                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = viewModel::onSearchQueryChange,
                    placeholder = { Text("Search songs, artists, albums") },
                    leadingIcon = {
                        Icon(Icons.Rounded.Search, contentDescription = null)
                    },
                    trailingIcon = {
                        if (state.searchQuery.isNotEmpty()) {
                            IconButton(onClick = { viewModel.onSearchQueryChange("") }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 10.dp)
                )

                if (!playbackNotice.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
                    ) {
                        Text(
                            text = playbackNotice,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        if (state.tracks.isEmpty()) {
            EmptyLibraryState(
                hasPermission = mediaActions.hasLibraryPermission,
                supportsPermissionPrompt = mediaActions.supportsSystemMediaPermission,
                hasFilter = state.searchQuery.isNotBlank(),
                onRequestPermission = mediaActions::requestLibraryPermission,
                onAddMusic = { showAddSheet = true },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 6.dp,
                    bottom = 168.dp
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(
                    items = state.tracks,
                    key = { it.id }
                ) { track ->
                    TrackListItem(
                        track = track,
                        isActive = track.id == activeTrackId,
                        onClick = {
                            viewModel.playLibrarySelection(
                                startTrackId = track.id,
                                shuffle = false,
                                onReady = onPlayTracks
                            )
                        },
                        onLongClick = { trackPendingPlaylist = track }
                    )
                }
            }
        }
    }

    if (showAddSheet) {
        ModalBottomSheet(onDismissRequest = { showAddSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Add Music", style = MaterialTheme.typography.titleLarge)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = {
                            showAddSheet = false
                            mediaActions.pickFolder { uri ->
                                viewModel.addWatchedFolder(uri)
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.CreateNewFolder, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Add Folder")
                    }
                    OutlinedButton(
                        onClick = {
                            showAddSheet = false
                            mediaActions.pickAudioFiles { uris ->
                                viewModel.importExternalUris(uris)
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.AudioFile, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Add Files")
                    }
                }

                if (state.watchedFolders.isNotEmpty()) {
                    HorizontalDivider()
                    Text("Folders", style = MaterialTheme.typography.titleMedium)
                    state.watchedFolders.forEach { folder ->
                        ListItem(
                            headlineContent = { Text(folder.displayName) },
                            leadingContent = {
                                Icon(Icons.Rounded.Folder, contentDescription = null)
                            },
                            trailingContent = {
                                IconButton(
                                    onClick = { viewModel.removeWatchedFolder(folder.uri) }
                                ) {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        contentDescription = "Remove folder"
                                    )
                                }
                            }
                        )
                    }
                }
                Spacer(Modifier.height(20.dp))
            }
        }
    }

    trackPendingPlaylist?.let { selectedTrack ->
        ModalBottomSheet(onDismissRequest = { trackPendingPlaylist = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Text(
                    text = "Add \"${selectedTrack.title}\" to playlist",
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(Modifier.height(12.dp))
                if (state.playlists.isEmpty()) {
                    Button(
                        onClick = {
                            trackPendingPlaylist = null
                            onNavigateToPlaylists()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("New Playlist")
                    }
                } else {
                    state.playlists.forEach { playlist ->
                        ListItem(
                            headlineContent = { Text(playlist.name) },
                            supportingContent = { Text("${playlist.trackCount} songs") },
                            leadingContent = {
                                Icon(Icons.Rounded.AddCircleOutline, contentDescription = null)
                            },
                            trailingContent = {
                                OutlinedButton(
                                    onClick = {
                                        viewModel.addTrackToPlaylist(playlist.id, selectedTrack.id)
                                        trackPendingPlaylist = null
                                    }
                                ) {
                                    Text("Add")
                                }
                            }
                        )
                    }
                }
                Spacer(Modifier.height(20.dp))
            }
        }
    }
}

@Composable
private fun EmptyLibraryState(
    hasPermission: Boolean,
    supportsPermissionPrompt: Boolean,
    hasFilter: Boolean,
    onRequestPermission: () -> Unit,
    onAddMusic: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.LibraryMusic,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(64.dp)
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = when {
                hasFilter -> "No matching songs"
                !hasPermission && supportsPermissionPrompt -> "Find your music"
                else -> "No songs yet"
            },
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(16.dp))
        if (!hasPermission && supportsPermissionPrompt && !hasFilter) {
            Button(onClick = onRequestPermission) {
                Text("Allow Music Access")
            }
            Spacer(Modifier.height(8.dp))
        }
        if (!hasFilter) {
            OutlinedButton(onClick = onAddMusic) {
                Text("Add Folder or Files")
            }
        }
    }
}
