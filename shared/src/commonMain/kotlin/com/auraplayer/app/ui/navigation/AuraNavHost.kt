package com.auraplayer.app.ui.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.auraplayer.app.data.model.Playlist
import com.auraplayer.app.data.model.VisualizerConfig
import com.auraplayer.app.di.AuraAppContainer
import com.auraplayer.app.platform.PlatformBackHandler
import com.auraplayer.app.ui.components.GlassInnerControl
import com.auraplayer.app.ui.components.LiquidGlassMaterial
import com.auraplayer.app.ui.components.LiquidGlassSurface
import com.auraplayer.app.ui.components.MiniPlayerBar
import com.auraplayer.app.ui.components.concentricInnerShape
import com.auraplayer.app.ui.desktop.DesktopPlaybackDock
import com.auraplayer.app.ui.desktop.DesktopStagePanel
import com.auraplayer.app.ui.screens.library.LibraryScreen
import com.auraplayer.app.ui.screens.library.LibraryViewModel
import com.auraplayer.app.ui.screens.nowplaying.NowPlayingScreen
import com.auraplayer.app.ui.screens.nowplaying.NowPlayingViewModel
import com.auraplayer.app.ui.screens.playlists.PlaylistDetailScreen
import com.auraplayer.app.ui.screens.playlists.PlaylistDetailViewModel
import com.auraplayer.app.ui.screens.playlists.PlaylistsScreen
import com.auraplayer.app.ui.screens.playlists.PlaylistsViewModel
import com.auraplayer.app.ui.screens.settings.SettingsScreen
import com.auraplayer.app.ui.screens.settings.SettingsViewModel
import com.auraplayer.app.ui.theme.AuraPlayerTheme
import com.auraplayer.app.ui.theme.LocalAlbumAccentColors
import com.auraplayer.app.ui.theme.rememberExtractedAlbumColors
import com.auraplayer.app.ui.theme.resolveAppAccentColors
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

enum class AuraWindowWidthClass {
    Compact,
    Medium,
    Expanded
}

val LocalIsDesktopLayout = compositionLocalOf { false }

private data class TopLevelDestination(
    val route: AuraRoute,
    val label: String,
    val icon: ImageVector
)

private val topLevelDestinations = listOf(
    TopLevelDestination(AuraRoute.Library, "Songs", Icons.Rounded.LibraryMusic),
    TopLevelDestination(AuraRoute.Playlists, "Playlists", Icons.AutoMirrored.Rounded.QueueMusic),
    TopLevelDestination(AuraRoute.Settings, "Settings", Icons.Rounded.Tune)
)

@Composable
fun AuraApp(
    appContainer: AuraAppContainer,
    widthClassOverride: AuraWindowWidthClass? = null,
    navController: NavHostController = rememberNavController()
) {
    val playbackState by appContainer.playbackController.state.collectAsStateWithLifecycle()
    val visualizerConfig by appContainer.visualizerPreferences.configFlow
        .collectAsStateWithLifecycle(initialValue = VisualizerConfig())
    val albumAccent = rememberExtractedAlbumColors(currentTrack = playbackState.currentTrack)
    val appAccent = resolveAppAccentColors(albumAccent = albumAccent, config = visualizerConfig)

    AuraPlayerTheme(accentColors = appAccent) {
        CompositionLocalProvider(LocalAlbumAccentColors provides albumAccent) {
            AuraAppRoot(
                appContainer = appContainer,
                widthClassOverride = widthClassOverride,
                navController = navController
            )
        }
    }
}

@Composable
fun AuraAppRoot(
    appContainer: AuraAppContainer,
    widthClassOverride: AuraWindowWidthClass? = null,
    navController: NavHostController = rememberNavController()
) {
    val playbackState by appContainer.playbackController.state.collectAsStateWithLifecycle()
    val visualizerFrame by appContainer.visualizerBus.frames.collectAsStateWithLifecycle()
    val visualizerConfig by appContainer.visualizerPreferences.configFlow
        .collectAsStateWithLifecycle(initialValue = VisualizerConfig())
    val sidebarPlaylists by appContainer.playlistRepository.observePlaylists()
        .collectAsStateWithLifecycle(initialValue = emptyList())

    appContainer.visualizerBus.targetBandCount = visualizerConfig.density.bandCount
    appContainer.visualizerBus.beatSensitivity = visualizerConfig.beatSensitivity
    appContainer.visualizerBus.bassBoost = visualizerConfig.bassBoost
    appContainer.visualizerBus.freqMinHz = visualizerConfig.freqMinHz
    appContainer.visualizerBus.freqMaxHz = visualizerConfig.freqMaxHz

    val backStackEntry by navController.currentBackStackEntryAsState()

    val scope = rememberCoroutineScope()
    val expandAnim = remember { Animatable(0f) }
    val expandProgress = expandAnim.value
    var isDesktopCinemaOpen by remember { mutableStateOf(false) }
    var isDesktopStagePanelOpen by remember { mutableStateOf(true) }

    val springSpec = spring<Float>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow
    )

    fun expandPlayer() {
        scope.launch { expandAnim.animateTo(1f, springSpec) }
    }

    fun collapsePlayer() {
        scope.launch { expandAnim.animateTo(0f, springSpec) }
    }

    fun navigateTopLevel(route: AuraRoute) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        val windowWidth = maxWidth
        val widthClass = widthClassOverride ?: when {
            windowWidth >= 900.dp -> AuraWindowWidthClass.Expanded
            windowWidth >= 600.dp -> AuraWindowWidthClass.Medium
            else -> AuraWindowWidthClass.Compact
        }
        val isDesktopShell = widthClass == AuraWindowWidthClass.Expanded
        val useFloatingSidebar = widthClass != AuraWindowWidthClass.Compact
        val useWideSidebar = windowWidth >= 1020.dp
        val isOnSettings = backStackEntry?.destination?.hasRoute(AuraRoute.Settings::class) == true

        PlatformBackHandler(enabled = (isDesktopShell && isDesktopCinemaOpen) || (!isDesktopShell && expandProgress > 0.1f)) {
            if (isDesktopShell) {
                isDesktopCinemaOpen = false
            } else {
                collapsePlayer()
            }
        }

        CompositionLocalProvider(LocalIsDesktopLayout provides isDesktopShell) {
            if (isDesktopShell) {
                // =========================================================================
                // LARGE-SCREEN DESKTOP STUDIO WORKSPACE (macOS Tahoe / Windows / Linux)
                // =========================================================================
                Box(modifier = Modifier.fillMaxSize()) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        LiquidGlassFloatingSidebar(
                            destinations = topLevelDestinations,
                            playlists = sidebarPlaylists,
                            isSelected = { dest ->
                                backStackEntry?.destination?.hasRoute(dest.route::class) == true
                            },
                            onSelect = ::navigateTopLevel,
                            onSelectPlaylist = { id ->
                                navController.navigate(AuraRoute.PlaylistDetail(id))
                            },
                            expandedLabels = useWideSidebar,
                            modifier = Modifier
                                .padding(start = 14.dp, top = 14.dp, bottom = 104.dp, end = 6.dp)
                                .fillMaxHeight()
                        )

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        ) {
                            AuraNavHostContent(
                                navController = navController,
                                appContainer = appContainer,
                                activeTrackId = playbackState.currentTrack?.id,
                                playbackNotice = playbackState.playbackNotice,
                                onNavigateTopLevel = ::navigateTopLevel
                            )
                        }

                        // Collapsible Right Stage & Queue Panel (hidden on Settings since Settings has its own live preview)
                        val showRightStage = isDesktopStagePanelOpen && !isOnSettings && windowWidth >= 1120.dp
                        if (showRightStage) {
                            VerticalDivider(
                                modifier = Modifier.width(1.dp).fillMaxHeight(),
                                color = MaterialTheme.colorScheme.outlineVariant
                            )
                            val stageVm: NowPlayingViewModel = viewModel(key = "desktop_stage_vm") {
                                NowPlayingViewModel(
                                    playbackController = appContainer.playbackController,
                                    visualizerBus = appContainer.visualizerBus,
                                    visualizerPreferences = appContainer.visualizerPreferences
                                )
                            }
                            DesktopStagePanel(
                                viewModel = stageVm,
                                onExpandCinema = {
                                    if (playbackState.currentTrack != null) {
                                        isDesktopCinemaOpen = true
                                    }
                                },
                                modifier = Modifier.width(340.dp)
                            )
                        }
                    }

                    // Bottom Floating Liquid Glass Desktop Playback Dock
                    DesktopPlaybackDock(
                        playbackState = playbackState,
                        isStagePanelOpen = isDesktopStagePanelOpen && !isOnSettings,
                        onTogglePlayPause = appContainer.playbackController::togglePlayPause,
                        onSkipPrevious = appContainer.playbackController::skipToPrevious,
                        onSkipNext = appContainer.playbackController::skipToNext,
                        onSeekTo = appContainer.playbackController::seekTo,
                        onToggleShuffle = appContainer.playbackController::toggleShuffle,
                        onCycleRepeat = appContainer.playbackController::cycleRepeatMode,
                        onVolumeChange = appContainer.playbackController::setVolume,
                        onToggleMute = appContainer.playbackController::toggleMute,
                        onToggleStagePanel = { isDesktopStagePanelOpen = !isDesktopStagePanelOpen },
                        onExpandCinema = {
                            if (playbackState.currentTrack != null) {
                                isDesktopCinemaOpen = true
                            }
                        },
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )

                    // Full-Screen Cinema Visualizer Overlay
                    AnimatedVisibility(
                        visible = isDesktopCinemaOpen && playbackState.currentTrack != null,
                        enter = fadeIn(tween(240)),
                        exit = fadeOut(tween(200))
                    ) {
                        val cinemaVm: NowPlayingViewModel = viewModel(key = "desktop_cinema_vm") {
                            NowPlayingViewModel(
                                playbackController = appContainer.playbackController,
                                visualizerBus = appContainer.visualizerBus,
                                visualizerPreferences = appContainer.visualizerPreferences
                            )
                        }
                        Surface(
                            modifier = Modifier.fillMaxSize(),
                            color = MaterialTheme.colorScheme.background
                        ) {
                            NowPlayingScreen(
                                viewModel = cinemaVm,
                                onBack = { isDesktopCinemaOpen = false },
                                isPlayerExpanded = true
                            )
                        }
                    }
                }
            } else {
                // =========================================================================
                // COMPACT & MEDIUM LAYOUT (Android Phones / Small Windows — iOS 26 Style)
                // =========================================================================
                val density = LocalDensity.current
                val totalHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
                val floatingTabBarHeightDp = 66.dp
                val floatingTabBarHeightPx = with(density) { floatingTabBarHeightDp.toPx() }
                val navBarInsetBottomPx = WindowInsets.navigationBars.getBottom(density).toFloat()
                val miniBarHeightDp = 78.dp
                val miniBarHeightPx = with(density) { miniBarHeightDp.toPx() }

                Row(modifier = Modifier.fillMaxSize()) {
                    if (useFloatingSidebar) {
                        LiquidGlassFloatingSidebar(
                            destinations = topLevelDestinations,
                            playlists = emptyList(),
                            isSelected = { dest ->
                                backStackEntry?.destination?.hasRoute(dest.route::class) == true
                            },
                            onSelect = ::navigateTopLevel,
                            onSelectPlaylist = {},
                            expandedLabels = false,
                            modifier = Modifier
                                .padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 4.dp)
                                .fillMaxHeight()
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        AuraNavHostContent(
                            navController = navController,
                            appContainer = appContainer,
                            activeTrackId = playbackState.currentTrack?.id,
                            playbackNotice = playbackState.playbackNotice,
                            onNavigateTopLevel = ::navigateTopLevel
                        )
                    }
                }

                if (!useFloatingSidebar) {
                    val navSlidePx = expandProgress * (floatingTabBarHeightPx + navBarInsetBottomPx + with(density) { 24.dp.toPx() })
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                            .offset { IntOffset(0, navSlidePx.roundToInt()) }
                            .alpha((1f - expandProgress * 1.6f).coerceIn(0f, 1f)),
                        contentAlignment = Alignment.Center
                    ) {
                        LiquidGlassFloatingTabBar(
                            destinations = topLevelDestinations,
                            isSelected = { dest ->
                                backStackEntry?.destination?.hasRoute(dest.route::class) == true
                            },
                            onSelect = ::navigateTopLevel
                        )
                    }
                }

                val showOverlay = playbackState.currentTrack != null
                if (showOverlay) {
                    val collapsedBottomOffsetPx = if (useFloatingSidebar) {
                        navBarInsetBottomPx + with(density) { 12.dp.toPx() }
                    } else {
                        floatingTabBarHeightPx + navBarInsetBottomPx + with(density) { 14.dp.toPx() }
                    }
                    val collapsedTopPx = (totalHeightPx - miniBarHeightPx - collapsedBottomOffsetPx)
                        .coerceAtLeast(0f)

                    val currentTopPx = (collapsedTopPx * (1f - expandProgress)).roundToInt()
                    val currentHeightDp = with(density) {
                        (totalHeightPx - currentTopPx).toDp()
                    }
                    val cornerRadius = lerp(28.dp, 0.dp, expandProgress)
                    val startPad = lerp(if (useFloatingSidebar) 94.dp else 0.dp, 0.dp, expandProgress)
                    val endPad = lerp(if (useFloatingSidebar) 16.dp else 0.dp, 0.dp, expandProgress)

                    val nowPlayingVm: NowPlayingViewModel = viewModel(key = "overlay_now_playing") {
                        NowPlayingViewModel(
                            playbackController = appContainer.playbackController,
                            visualizerBus = appContainer.visualizerBus,
                            visualizerPreferences = appContainer.visualizerPreferences
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(currentHeightDp)
                            .offset { IntOffset(0, currentTopPx) }
                            .padding(start = startPad, end = endPad)
                            .clip(RoundedCornerShape(topStart = cornerRadius, topEnd = cornerRadius))
                    ) {
                        if (expandProgress > 0.05f) {
                            Surface(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .alpha(((expandProgress - 0.08f) / 0.92f).coerceIn(0f, 1f)),
                                color = MaterialTheme.colorScheme.background
                            ) {
                                NowPlayingScreen(
                                    viewModel = nowPlayingVm,
                                    onBack = { collapsePlayer() },
                                    isPlayerExpanded = expandProgress > 0.95f,
                                    onDragCollapseDelta = { dy ->
                                        scope.launch {
                                            val deltaProgress = -dy / collapsedTopPx.coerceAtLeast(1f)
                                            expandAnim.snapTo((expandAnim.value + deltaProgress).coerceIn(0f, 1f))
                                        }
                                    },
                                    onDragCollapseEnd = { lastDy ->
                                        scope.launch {
                                            if (lastDy > 14f || expandAnim.value < 0.72f) {
                                                expandAnim.animateTo(0f, springSpec)
                                            } else {
                                                expandAnim.animateTo(1f, springSpec)
                                            }
                                        }
                                    }
                                )
                            }
                        }

                        if (expandProgress < 0.45f) {
                            val miniAlpha = (1f - expandProgress * 3.2f).coerceIn(0f, 1f)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .align(Alignment.TopCenter)
                                    .alpha(miniAlpha)
                                    .pointerInput(Unit) {
                                        var lastDy = 0f
                                        detectVerticalDragGestures(
                                            onVerticalDrag = { change, dragAmount ->
                                                change.consume()
                                                lastDy = dragAmount
                                                scope.launch {
                                                    val deltaProgress = -dragAmount / collapsedTopPx.coerceAtLeast(1f)
                                                    expandAnim.snapTo(
                                                        (expandAnim.value + deltaProgress).coerceIn(0f, 1f)
                                                    )
                                                }
                                            },
                                            onDragEnd = {
                                                scope.launch {
                                                    if (lastDy < -10f || expandAnim.value > 0.25f) {
                                                        expandAnim.animateTo(1f, springSpec)
                                                    } else {
                                                        expandAnim.animateTo(0f, springSpec)
                                                    }
                                                }
                                            },
                                            onDragCancel = {
                                                scope.launch { expandAnim.animateTo(0f, springSpec) }
                                            }
                                        )
                                    }
                            ) {
                                MiniPlayerBar(
                                    playbackState = playbackState,
                                    visualizerFrame = visualizerFrame,
                                    visualizerConfig = visualizerConfig,
                                    onTogglePlayPause = appContainer.playbackController::togglePlayPause,
                                    onSkipNext = appContainer.playbackController::skipToNext,
                                    onClick = { expandPlayer() }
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
private fun AuraNavHostContent(
    navController: NavHostController,
    appContainer: AuraAppContainer,
    activeTrackId: Long?,
    playbackNotice: String?,
    onNavigateTopLevel: (AuraRoute) -> Unit
) {
    NavHost(
        navController = navController,
        startDestination = AuraRoute.Library
    ) {
        composable<AuraRoute.Library> {
            val vm: LibraryViewModel = viewModel {
                LibraryViewModel(
                    musicRepository = appContainer.musicRepository,
                    playlistRepository = appContainer.playlistRepository
                )
            }
            LibraryScreen(
                viewModel = vm,
                activeTrackId = activeTrackId,
                playbackNotice = playbackNotice,
                onPlayTracks = { tracks, index ->
                    appContainer.playbackController.playTracks(tracks, index)
                },
                onNavigateToPlaylists = {
                    onNavigateTopLevel(AuraRoute.Playlists)
                }
            )
        }

        composable<AuraRoute.Playlists> {
            val vm: PlaylistsViewModel = viewModel {
                PlaylistsViewModel(
                    playlistRepository = appContainer.playlistRepository
                )
            }
            PlaylistsScreen(
                viewModel = vm,
                onOpenPlaylist = { playlistId ->
                    navController.navigate(AuraRoute.PlaylistDetail(playlistId))
                }
            )
        }

        composable<AuraRoute.PlaylistDetail> { entry ->
            val route = entry.toRoute<AuraRoute.PlaylistDetail>()
            val vm: PlaylistDetailViewModel = viewModel(
                key = "playlist_detail_${route.playlistId}"
            ) {
                PlaylistDetailViewModel(
                    playlistId = route.playlistId,
                    playlistRepository = appContainer.playlistRepository,
                    musicRepository = appContainer.musicRepository
                )
            }
            PlaylistDetailScreen(
                viewModel = vm,
                activeTrackId = activeTrackId,
                onBack = { navController.popBackStack() },
                onPlayTracks = { tracks, index ->
                    appContainer.playbackController.playTracks(tracks, index)
                }
            )
        }

        composable<AuraRoute.Settings> {
            val vm: SettingsViewModel = viewModel {
                SettingsViewModel(
                    preferences = appContainer.visualizerPreferences,
                    visualizerBus = appContainer.visualizerBus,
                    playbackController = appContainer.playbackController,
                    appUpdateManager = appContainer.appUpdateManager
                )
            }
            SettingsScreen(viewModel = vm)
        }
    }
}

@Composable
private fun LiquidGlassFloatingTabBar(
    destinations: List<TopLevelDestination>,
    isSelected: (TopLevelDestination) -> Boolean,
    onSelect: (AuraRoute) -> Unit,
    modifier: Modifier = Modifier
) {
    val selectedBg = MaterialTheme.colorScheme.onSurface
    val selectedInk = MaterialTheme.colorScheme.surface
    val unselectedInk = MaterialTheme.colorScheme.onSurfaceVariant
    val hoverBg = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)

    LiquidGlassSurface(
        shape = CircleShape,
        material = LiquidGlassMaterial.REGULAR,
        shadowElevation = 16.dp,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(5.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            destinations.forEach { dest ->
                val selected = isSelected(dest)
                GlassInnerControl(
                    onClick = { onSelect(dest.route) },
                    shape = CircleShape,
                    selected = selected,
                    containerColor = if (selected) selectedBg else Color.Transparent,
                    hoverColor = hoverBg,
                    role = Role.Tab,
                    modifier = Modifier.height(46.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 18.dp),
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = dest.icon,
                            contentDescription = dest.label,
                            tint = if (selected) selectedInk else unselectedInk,
                            modifier = Modifier.size(19.dp)
                        )
                        Text(
                            text = dest.label,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = if (selected) selectedInk else unselectedInk,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LiquidGlassFloatingSidebar(
    destinations: List<TopLevelDestination>,
    playlists: List<Playlist>,
    isSelected: (TopLevelDestination) -> Boolean,
    onSelect: (AuraRoute) -> Unit,
    onSelectPlaylist: (Long) -> Unit,
    expandedLabels: Boolean,
    modifier: Modifier = Modifier
) {
    val outerRadius = 24.dp
    val pad = 10.dp
    val outerShape = RoundedCornerShape(outerRadius)
    val itemShape = concentricInnerShape(outerRadius, pad)
    val selectedBg = MaterialTheme.colorScheme.onSurface
    val selectedInk = MaterialTheme.colorScheme.surface
    val unselectedInk = MaterialTheme.colorScheme.onSurfaceVariant
    val hoverBg = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)

    LiquidGlassSurface(
        shape = outerShape,
        material = LiquidGlassMaterial.REGULAR,
        shadowElevation = 16.dp,
        contentAlignment = Alignment.TopCenter,
        modifier = modifier.width(if (expandedLabels) 224.dp else 72.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            horizontalAlignment = if (expandedLabels) Alignment.Start else Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = if (expandedLabels) 10.dp else 0.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (expandedLabels) Arrangement.spacedBy(10.dp) else Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.onSurface),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.size(17.dp)
                    )
                }
                if (expandedLabels) {
                    Text(
                        text = "Aura Player",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (expandedLabels) {
                Text(
                    text = "LIBRARY",
                    style = MaterialTheme.typography.labelMedium,
                    color = unselectedInk,
                    modifier = Modifier.padding(start = 12.dp, top = 4.dp, bottom = 2.dp)
                )
            }

            destinations.forEach { dest ->
                val selected = isSelected(dest)
                GlassInnerControl(
                    onClick = { onSelect(dest.route) },
                    shape = itemShape,
                    selected = selected,
                    containerColor = if (selected) selectedBg else Color.Transparent,
                    hoverColor = hoverBg,
                    role = Role.Tab,
                    contentAlignment = if (expandedLabels) Alignment.CenterStart else Alignment.Center,
                    modifier = if (expandedLabels) {
                        Modifier.fillMaxWidth().height(40.dp)
                    } else {
                        Modifier.size(46.dp)
                    }
                ) {
                    if (expandedLabels) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = dest.icon,
                                contentDescription = dest.label,
                                tint = if (selected) selectedInk else unselectedInk,
                                modifier = Modifier.size(19.dp)
                            )
                            Text(
                                text = dest.label,
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = if (selected) selectedInk else unselectedInk,
                                maxLines = 1
                            )
                        }
                    } else {
                        Icon(
                            imageVector = dest.icon,
                            contentDescription = dest.label,
                            tint = if (selected) selectedInk else unselectedInk,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            if (expandedLabels && playlists.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
                Text(
                    text = "PLAYLISTS",
                    style = MaterialTheme.typography.labelMedium,
                    color = unselectedInk,
                    modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 2.dp)
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    playlists.forEach { pl ->
                        GlassInnerControl(
                            onClick = { onSelectPlaylist(pl.id) },
                            shape = itemShape,
                            containerColor = Color.Transparent,
                            hoverColor = hoverBg,
                            contentAlignment = Alignment.CenterStart,
                            modifier = Modifier.fillMaxWidth().height(36.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MusicNote,
                                    contentDescription = null,
                                    tint = unselectedInk,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = pl.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = pl.trackCount.toString(),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = unselectedInk
                                )
                            }
                        }
                    }
                }
            } else {
                Spacer(Modifier.weight(1f))
            }

            if (expandedLabels) {
                Text(
                    text = "Offline Local Audio · 21 Formats",
                    style = MaterialTheme.typography.labelMedium,
                    color = unselectedInk,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }
    }
}
