package com.auraplayer.app.ui.navigation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.auraplayer.app.data.model.VisualizerConfig
import com.auraplayer.app.di.AuraAppContainer
import com.auraplayer.app.platform.PlatformBackHandler
import com.auraplayer.app.ui.components.GlassInnerControl
import com.auraplayer.app.ui.components.LiquidGlassMaterial
import com.auraplayer.app.ui.components.LiquidGlassSurface
import com.auraplayer.app.ui.components.MiniPlayerBar
import com.auraplayer.app.ui.components.concentricInnerShape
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
    appContainer.visualizerBus.targetBandCount = visualizerConfig.density.bandCount
    appContainer.visualizerBus.beatSensitivity = visualizerConfig.beatSensitivity
    appContainer.visualizerBus.bassBoost = visualizerConfig.bassBoost
    appContainer.visualizerBus.freqMinHz = visualizerConfig.freqMinHz
    appContainer.visualizerBus.freqMaxHz = visualizerConfig.freqMaxHz

    val backStackEntry by navController.currentBackStackEntryAsState()

    val scope = rememberCoroutineScope()
    val expandAnim = remember { Animatable(0f) }
    val expandProgress = expandAnim.value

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

    PlatformBackHandler(enabled = expandProgress > 0.1f) {
        collapsePlayer()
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
        val widthClass = widthClassOverride ?: when {
            maxWidth >= 900.dp -> AuraWindowWidthClass.Expanded
            maxWidth >= 600.dp -> AuraWindowWidthClass.Medium
            else -> AuraWindowWidthClass.Compact
        }
        val useFloatingSidebar = widthClass != AuraWindowWidthClass.Compact
        val isExpandedTwoPane = widthClass == AuraWindowWidthClass.Expanded
        val useWideSidebar = maxWidth >= 1040.dp

        val density = LocalDensity.current
        val totalHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val floatingTabBarHeightDp = 66.dp
        val floatingTabBarHeightPx = with(density) { floatingTabBarHeightDp.toPx() }
        val navBarInsetBottomPx = WindowInsets.navigationBars.getBottom(density).toFloat()
        val miniBarHeightDp = 78.dp
        val miniBarHeightPx = with(density) { miniBarHeightDp.toPx() }

        // Standard Opaque Content Layer + macOS Tahoe Floating Liquid Glass Sidebar
        Row(modifier = Modifier.fillMaxSize()) {
            if (useFloatingSidebar) {
                LiquidGlassFloatingSidebar(
                    destinations = topLevelDestinations,
                    isSelected = { dest ->
                        backStackEntry?.destination?.hasRoute(dest.route::class) == true
                    },
                    onSelect = ::navigateTopLevel,
                    expandedLabels = useWideSidebar,
                    modifier = Modifier
                        .padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 4.dp)
                        .fillMaxHeight()
                )
            }

            Box(
                modifier = Modifier
                    .weight(if (isExpandedTwoPane) 0.56f else 1f)
                    .fillMaxHeight()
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
                            activeTrackId = playbackState.currentTrack?.id,
                            playbackNotice = playbackState.playbackNotice,
                            onPlayTracks = { tracks, index ->
                                appContainer.playbackController.playTracks(tracks, index)
                            },
                            onNavigateToPlaylists = {
                                navigateTopLevel(AuraRoute.Playlists)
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
                            activeTrackId = playbackState.currentTrack?.id,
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

            if (isExpandedTwoPane) {
                VerticalDivider(
                    modifier = Modifier
                        .width(1.dp)
                        .fillMaxHeight(),
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                )
                val sidePlayerVm: NowPlayingViewModel = viewModel(
                    key = "tablet_docked_now_playing"
                ) {
                    NowPlayingViewModel(
                        playbackController = appContainer.playbackController,
                        visualizerBus = appContainer.visualizerBus,
                        visualizerPreferences = appContainer.visualizerPreferences
                    )
                }
                NowPlayingScreen(
                    viewModel = sidePlayerVm,
                    onBack = {},
                    isDockedSidePane = true,
                    onExpandFullScreen = { expandPlayer() },
                    modifier = Modifier
                        .weight(0.44f)
                        .fillMaxHeight()
                )
            }
        }

        // iOS 26 Floating Liquid Glass Capsule Tab Bar (Compact viewports)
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

        // Single Unified Morphing Player Overlay (Floating Liquid Glass MiniPlayer <-> Full-Screen NowPlaying)
        val showOverlay = playbackState.currentTrack != null && (!isExpandedTwoPane || expandProgress > 0.01f)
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
            val sidebarLeftPad = when {
                !useFloatingSidebar -> 0.dp
                useWideSidebar -> 236.dp
                else -> 94.dp
            }
            val startPad = lerp(sidebarLeftPad, 0.dp, expandProgress)
            val endPad = lerp(if (useFloatingSidebar) 16.dp else 0.dp, 0.dp, expandProgress)

            val nowPlayingVm: NowPlayingViewModel = viewModel(
                key = "overlay_now_playing"
            ) {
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

/**
 * iOS 26 Floating Capsule Tab Bar in Regular Liquid Glass.
 */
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

/**
 * macOS Tahoe Floating Sidebar in Regular Liquid Glass with concentric corner radii.
 */
@Composable
private fun LiquidGlassFloatingSidebar(
    destinations: List<TopLevelDestination>,
    isSelected: (TopLevelDestination) -> Boolean,
    onSelect: (AuraRoute) -> Unit,
    expandedLabels: Boolean,
    modifier: Modifier = Modifier
) {
    val outerRadius = 28.dp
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
        shadowElevation = 18.dp,
        contentAlignment = Alignment.TopCenter,
        modifier = modifier.width(if (expandedLabels) 216.dp else 76.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad),
            verticalArrangement = Arrangement.spacedBy(6.dp),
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
                        .size(32.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.onSurface),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.size(18.dp)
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

            Spacer(Modifier.height(4.dp))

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
                        Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                    } else {
                        Modifier.size(48.dp)
                    }
                ) {
                    if (expandedLabels) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(11.dp)
                        ) {
                            Icon(
                                imageVector = dest.icon,
                                contentDescription = dest.label,
                                tint = if (selected) selectedInk else unselectedInk,
                                modifier = Modifier.size(20.dp)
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
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.weight(1f))

            if (expandedLabels) {
                Text(
                    text = "Offline Local Audio\n21 Formats • PCM",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }
    }
}
