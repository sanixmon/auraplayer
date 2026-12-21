package com.auraplayer.app.ui.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.auraplayer.app.data.artwork.toArtworkRequest
import com.auraplayer.app.data.model.AveeScenePreset
import com.auraplayer.app.data.model.BackgroundVisualMode
import com.auraplayer.app.data.model.NowPlayingVisualMode
import com.auraplayer.app.data.model.Track
import com.auraplayer.app.ui.components.AveeBackgroundLayer
import com.auraplayer.app.ui.components.AveeStagePostFxBox
import com.auraplayer.app.ui.components.CoverArtView
import com.auraplayer.app.ui.components.GlassInnerControl
import com.auraplayer.app.ui.components.LiquidGlassMaterial
import com.auraplayer.app.ui.components.LiquidGlassSurface
import com.auraplayer.app.ui.components.VisualizerCanvas
import com.auraplayer.app.ui.components.rememberBeatPunchState
import com.auraplayer.app.ui.screens.nowplaying.NowPlayingViewModel
import com.auraplayer.app.ui.util.formatDurationMs
import com.auraplayer.app.ui.util.formatFileSize

/**
 * Collapsible right-hand Desktop Studio panel on a standard opaque surface (zero glass on content).
 * Offers two focused tabs:
 * 1. `Stage` — live PCM Visualizer + Cover Art + Track technical details + quick Scene presets.
 * 2. `Up Next` — live interactive Playback Queue.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DesktopStagePanel(
    viewModel: NowPlayingViewModel,
    onExpandCinema: () -> Unit,
    modifier: Modifier = Modifier
) {
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
    val visualizerFrame by viewModel.visualizerFrame.collectAsStateWithLifecycle()
    val visualizerConfig by viewModel.visualizerConfig.collectAsStateWithLifecycle()
    var activeTab by remember { mutableIntStateOf(0) }

    val track = playbackState.currentTrack
    val surfaceBg = MaterialTheme.colorScheme.surface
    val borderCol = MaterialTheme.colorScheme.outlineVariant

    Column(
        modifier = modifier
            .fillMaxHeight()
            .background(surfaceBg)
    ) {
        // Clean segmented header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StageTabButton(
                label = "Stage",
                selected = activeTab == 0,
                onClick = { activeTab = 0 },
                modifier = Modifier.weight(1f)
            )
            StageTabButton(
                label = "Up Next (${playbackState.queue.size})",
                selected = activeTab == 1,
                onClick = { activeTab = 1 },
                modifier = Modifier.weight(1f)
            )
        }

        HorizontalDivider(color = borderCol, thickness = 1.dp)

        if (activeTab == 0) {
            val needsPostFx = playbackState.isPlaying && (
                visualizerConfig.cameraShakeIntensity > 0.01f ||
                    visualizerConfig.rgbSplitIntensity > 0.01f ||
                    visualizerConfig.backgroundMode == BackgroundVisualMode.BLURRED_ALBUM_ART
                )
            val (postFxPunch, postFxTime) = rememberBeatPunchState(
                frame = visualizerFrame,
                config = visualizerConfig,
                isPlaying = playbackState.isPlaying,
                demoWhenIdle = false,
                visualizerBus = viewModel.visualizerBus,
                enabled = needsPostFx
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 112.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Live Visualizer + Cover Art Stage Frame
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(18.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                        .border(1.dp, borderCol, RoundedCornerShape(18.dp))
                        .clickable { viewModel.cycleVisualMode() },
                    contentAlignment = Alignment.Center
                ) {
                    AveeBackgroundLayer(
                        track = track,
                        config = visualizerConfig,
                        punch = postFxPunch,
                        modifier = Modifier.fillMaxSize()
                    )

                    val showVisualizer = visualizerConfig.visualMode != NowPlayingVisualMode.COVER_ONLY
                    if (showVisualizer) {
                        AveeStagePostFxBox(
                            config = visualizerConfig,
                            punch = postFxPunch,
                            timeSec = postFxTime,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            VisualizerCanvas(
                                frame = visualizerFrame,
                                config = visualizerConfig,
                                isPlaying = playbackState.isPlaying,
                                demoWhenIdle = false,
                                centerRingRadiusRatio = 0.25f,
                                centerRingRadiusDp = if (visualizerConfig.visualMode == NowPlayingVisualMode.COVER_AND_VISUALIZER) 66.dp else null,
                                visualizerBus = viewModel.visualizerBus,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }

                    if (visualizerConfig.visualMode != NowPlayingVisualMode.VISUALIZER_ONLY) {
                        CoverArtView(
                            track = track,
                            style = visualizerConfig.coverArtStyle,
                            isPlaying = playbackState.isPlaying,
                            bassEnergy = visualizerFrame.bassEnergy,
                            beatPulse = visualizerFrame.beatPulse,
                            sensitivity = visualizerConfig.sensitivity,
                            beatPunch = visualizerConfig.beatPunch,
                            syncOffsetMs = visualizerConfig.syncOffsetMs,
                            visualizerBus = viewModel.visualizerBus,
                            size = if (visualizerConfig.visualMode == NowPlayingVisualMode.COVER_ONLY) 216.dp else 124.dp
                        )
                    }

                    // Clear Liquid Glass expand button in corner over rich media
                    if (track != null) {
                        LiquidGlassSurface(
                            shape = CircleShape,
                            material = LiquidGlassMaterial.CLEAR,
                            shadowElevation = 6.dp,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(10.dp)
                        ) {
                            GlassInnerControl(
                                onClick = onExpandCinema,
                                shape = CircleShape,
                                hoverColor = Color.White.copy(alpha = 0.18f),
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.OpenInFull,
                                    contentDescription = "Open full-screen cinema",
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }

                // Track metadata
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = track?.title ?: "Ready to play",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (track != null) "${track.artist}  ·  ${track.album}" else "Pick any track from your library",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (track != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        MetaReadout(label = "FORMAT", value = track.format.displayName)
                        MetaReadout(label = "SIZE", value = formatFileSize(track.sizeBytes))
                        MetaReadout(label = "LENGTH", value = formatDurationMs(track.durationMs))
                    }
                }

                HorizontalDivider(color = borderCol, thickness = 1.dp)

                // Quick Visual Mode + Scene Presets (inline — zero modal bottom sheet)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "STAGE MODE",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        NowPlayingVisualMode.entries.forEach { mode ->
                            val selected = visualizerConfig.visualMode == mode
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        if (selected) {
                                            MaterialTheme.colorScheme.onSurface
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainerHigh
                                        }
                                    )
                                    .clickable {
                                        if (!selected) {
                                            viewModel.selectVisualMode(mode)
                                        }
                                    }
                                    .padding(vertical = 7.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = when (mode) {
                                        NowPlayingVisualMode.COVER_ONLY -> "Cover"
                                        NowPlayingVisualMode.COVER_AND_VISUALIZER -> "Hybrid"
                                        NowPlayingVisualMode.VISUALIZER_ONLY -> "Visuals"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.surface
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val activePreset = visualizerConfig.matchingScenePreset()
                    Text(
                        text = "SCENE PRESETS",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AveeScenePreset.entries.forEach { preset ->
                            val selected = activePreset == preset
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        if (selected) {
                                            MaterialTheme.colorScheme.primaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainerHigh
                                        }
                                    )
                                    .border(
                                        1.dp,
                                        if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f) else Color.Transparent,
                                        RoundedCornerShape(8.dp)
                                    )
                                    .clickable { viewModel.applyScenePreset(preset) }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = preset.displayName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                )
                            }
                        }
                    }
                }
            }
        } else {
            // Live Queue Tab
            if (playbackState.queue.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Queue is empty.\nPlay a track or playlist to build your queue.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 10.dp, bottom = 112.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    itemsIndexed(
                        items = playbackState.queue,
                        key = { idx, t -> "${t.id}_$idx" }
                    ) { index, item ->
                        QueueRow(
                            track = item,
                            index = index,
                            isActive = index == playbackState.currentIndex,
                            onClick = { viewModel.skipToQueueIndex(index) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StageTabButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent
            )
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
            ),
            color = if (selected) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            }
        )
    }
}

@Composable
private fun MetaReadout(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun QueueRow(
    track: Track,
    index: Int,
    isActive: Boolean,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val bg = when {
        isActive -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        hovered -> MaterialTheme.colorScheme.surfaceContainerHigh
        else -> Color.Transparent
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .hoverable(interaction)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isActive) Icons.Rounded.GraphicEq else Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
            if (track.isAvailable) {
                AsyncImage(
                    model = track.toArtworkRequest(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize()
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${index + 1} · ${track.artist}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = formatDurationMs(track.durationMs),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
