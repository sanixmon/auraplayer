package com.auraplayer.app.ui.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.auraplayer.app.data.artwork.toArtworkRequest
import com.auraplayer.app.playback.PlaybackUiState
import com.auraplayer.app.playback.RepeatMode
import com.auraplayer.app.ui.components.GlassInnerControl
import com.auraplayer.app.ui.components.LiquidGlassMaterial
import com.auraplayer.app.ui.components.LiquidGlassSurface
import com.auraplayer.app.ui.components.concentricInnerShape
import com.auraplayer.app.ui.util.formatDurationMs

/**
 * Floating Regular Liquid Glass playback dock optimized for large desktop displays.
 * 3-column studio layout: Track info (left) • Transport + precision scrubber (center) •
 * Volume + Right Stage toggle + Full-screen Cinema expand (right).
 */
@Composable
fun DesktopPlaybackDock(
    playbackState: PlaybackUiState,
    isStagePanelOpen: Boolean,
    onTogglePlayPause: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onVolumeChange: (Float) -> Unit,
    onToggleMute: () -> Unit,
    onToggleStagePanel: () -> Unit,
    onExpandCinema: () -> Unit,
    modifier: Modifier = Modifier
) {
    val track = playbackState.currentTrack
    val durationMs = playbackState.durationMs.coerceAtLeast(1L)
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubMs by remember { mutableFloatStateOf(0f) }

    val displayedPositionMs = if (isScrubbing) {
        scrubMs.toLong()
    } else {
        playbackState.positionMs.coerceIn(0L, durationMs)
    }
    val progressFraction = if (track != null && playbackState.durationMs > 0L) {
        (displayedPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    val outerRadius = 24.dp
    val dockPadding = 10.dp
    val coverShape = concentricInnerShape(outerRadius, dockPadding)
    val inkPrimary = MaterialTheme.colorScheme.onSurface
    val inkMuted = MaterialTheme.colorScheme.onSurfaceVariant
    val hoverBg = inkPrimary.copy(alpha = 0.08f)
    val activeBg = inkPrimary.copy(alpha = 0.14f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        LiquidGlassSurface(
            shape = RoundedCornerShape(outerRadius),
            material = LiquidGlassMaterial.REGULAR,
            shadowElevation = 18.dp,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 1280.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = dockPadding),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // LEFT: Artwork + Track Metadata (click opens Full-screen Cinema)
                Row(
                    modifier = Modifier
                        .weight(0.29f)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(
                            enabled = track != null,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onExpandCinema
                        )
                        .padding(end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(coverShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = inkMuted,
                            modifier = Modifier.size(20.dp)
                        )
                        if (track != null && track.isAvailable) {
                            AsyncImage(
                                model = track.toArtworkRequest(),
                                contentDescription = track.album,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.matchParentSize()
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = track?.title ?: "No track playing",
                            style = MaterialTheme.typography.titleMedium,
                            color = inkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (track != null) {
                                "${track.artist}  ·  ${track.format.displayName}"
                            } else {
                                "Select a song from your library"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = inkMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // CENTER: Transport Controls + Precision Horizontal Scrubber
                Column(
                    modifier = Modifier.weight(0.42f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        GlassInnerControl(
                            onClick = onToggleShuffle,
                            shape = CircleShape,
                            selected = playbackState.shuffleEnabled,
                            containerColor = if (playbackState.shuffleEnabled) activeBg else Color.Transparent,
                            hoverColor = hoverBg,
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Shuffle,
                                contentDescription = "Shuffle",
                                tint = if (playbackState.shuffleEnabled) MaterialTheme.colorScheme.primary else inkMuted,
                                modifier = Modifier.size(17.dp)
                            )
                        }

                        GlassInnerControl(
                            onClick = onSkipPrevious,
                            shape = CircleShape,
                            hoverColor = hoverBg,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SkipPrevious,
                                contentDescription = "Previous",
                                tint = inkPrimary,
                                modifier = Modifier.size(22.dp)
                            )
                        }

                        GlassInnerControl(
                            onClick = onTogglePlayPause,
                            shape = CircleShape,
                            selected = true,
                            containerColor = inkPrimary,
                            hoverColor = inkPrimary.copy(alpha = 0.88f),
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = if (playbackState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (playbackState.isPlaying) "Pause" else "Play",
                                tint = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.size(22.dp)
                            )
                        }

                        GlassInnerControl(
                            onClick = onSkipNext,
                            shape = CircleShape,
                            hoverColor = hoverBg,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SkipNext,
                                contentDescription = "Next",
                                tint = inkPrimary,
                                modifier = Modifier.size(22.dp)
                            )
                        }

                        GlassInnerControl(
                            onClick = onCycleRepeat,
                            shape = CircleShape,
                            selected = playbackState.repeatMode != RepeatMode.OFF,
                            containerColor = if (playbackState.repeatMode != RepeatMode.OFF) activeBg else Color.Transparent,
                            hoverColor = hoverBg,
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = if (playbackState.repeatMode == RepeatMode.ONE) {
                                    Icons.Rounded.RepeatOne
                                } else {
                                    Icons.Rounded.Repeat
                                },
                                contentDescription = "Repeat",
                                tint = if (playbackState.repeatMode != RepeatMode.OFF) MaterialTheme.colorScheme.primary else inkMuted,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = formatDurationMs(displayedPositionMs),
                            style = MaterialTheme.typography.labelMedium,
                            color = inkMuted,
                            modifier = Modifier.width(40.dp)
                        )
                        DesktopThinTrackSlider(
                            value = progressFraction,
                            enabled = track != null,
                            activeColor = inkPrimary,
                            trackColor = inkPrimary.copy(alpha = 0.18f),
                            onValueChange = { fraction ->
                                isScrubbing = true
                                scrubMs = (fraction * durationMs.toFloat()).coerceIn(0f, durationMs.toFloat())
                            },
                            onValueChangeFinished = {
                                onSeekTo(scrubMs.toLong())
                                isScrubbing = false
                            },
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = formatDurationMs(playbackState.durationMs),
                            style = MaterialTheme.typography.labelMedium,
                            color = inkMuted,
                            modifier = Modifier.width(40.dp)
                        )
                    }
                }

                // RIGHT: Volume + Stage Inspector Toggle + Cinema Full-Screen
                Row(
                    modifier = Modifier.weight(0.29f),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val effectiveVol = if (playbackState.isMuted) 0f else playbackState.volume
                    GlassInnerControl(
                        onClick = onToggleMute,
                        shape = CircleShape,
                        hoverColor = hoverBg,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = when {
                                effectiveVol <= 0.01f -> Icons.AutoMirrored.Rounded.VolumeOff
                                effectiveVol < 0.5f -> Icons.AutoMirrored.Rounded.VolumeDown
                                else -> Icons.AutoMirrored.Rounded.VolumeUp
                            },
                            contentDescription = if (playbackState.isMuted) "Unmute" else "Mute",
                            tint = inkMuted,
                            modifier = Modifier.size(19.dp)
                        )
                    }

                    DesktopThinTrackSlider(
                        value = effectiveVol,
                        enabled = true,
                        activeColor = inkPrimary,
                        trackColor = inkPrimary.copy(alpha = 0.18f),
                        onValueChange = onVolumeChange,
                        onValueChangeFinished = {},
                        modifier = Modifier
                            .width(92.dp)
                            .padding(horizontal = 4.dp)
                    )

                    Spacer(Modifier.width(8.dp))

                    GlassInnerControl(
                        onClick = onToggleStagePanel,
                        shape = CircleShape,
                        selected = isStagePanelOpen,
                        containerColor = if (isStagePanelOpen) activeBg else Color.Transparent,
                        hoverColor = hoverBg,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                            contentDescription = "Toggle stage & queue panel",
                            tint = if (isStagePanelOpen) MaterialTheme.colorScheme.primary else inkMuted,
                            modifier = Modifier.size(19.dp)
                        )
                    }

                    Spacer(Modifier.width(4.dp))

                    GlassInnerControl(
                        onClick = onExpandCinema,
                        enabled = track != null,
                        shape = CircleShape,
                        hoverColor = hoverBg,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.OpenInFull,
                            contentDescription = "Full screen visualizer",
                            tint = if (track != null) inkPrimary else inkMuted.copy(alpha = 0.4f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun DesktopThinTrackSlider(
    value: Float,
    enabled: Boolean,
    activeColor: Color,
    trackColor: Color,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val latestOnChange by rememberUpdatedState(onValueChange)
    val latestOnFinished by rememberUpdatedState(onValueChangeFinished)
    var dragging by remember { mutableStateOf(false) }

    Canvas(
        modifier = modifier
            .height(20.dp)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures { offset ->
                    val frac = (offset.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                    latestOnChange(frac)
                    latestOnFinished()
                }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        dragging = true
                        val frac = (offset.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                        latestOnChange(frac)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val frac = (change.position.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                        latestOnChange(frac)
                    },
                    onDragEnd = {
                        dragging = false
                        latestOnFinished()
                    },
                    onDragCancel = {
                        dragging = false
                        latestOnFinished()
                    }
                )
            }
    ) {
        val cy = size.height / 2f
        val clamped = value.coerceIn(0f, 1f)
        val strokePx = (if (dragging) 4.5f else 3.2f) * density
        val knobR = (if (dragging) 6.5f else 4.5f) * density
        val startX = knobR
        val endX = (size.width - knobR).coerceAtLeast(startX)
        val activeX = startX + (endX - startX) * clamped

        drawLine(
            color = trackColor,
            start = Offset(startX, cy),
            end = Offset(endX, cy),
            strokeWidth = strokePx,
            cap = StrokeCap.Round
        )

        if (activeX > startX) {
            drawLine(
                color = activeColor,
                start = Offset(startX, cy),
                end = Offset(activeX, cy),
                strokeWidth = strokePx,
                cap = StrokeCap.Round
            )
        }

        if (enabled) {
            drawCircle(
                color = activeColor,
                radius = knobR,
                center = Offset(activeX, cy)
            )
        }
    }
}
