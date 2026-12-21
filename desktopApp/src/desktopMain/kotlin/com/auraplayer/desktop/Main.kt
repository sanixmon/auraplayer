package com.auraplayer.desktop

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.request.crossfade
import com.auraplayer.app.desktop.DesktopAppContainer
import com.auraplayer.app.desktop.DesktopTrackArtworkFetcher
import com.auraplayer.app.desktop.DesktopTrackArtworkKeyer
import com.auraplayer.app.platform.DesktopWindowBridge
import com.auraplayer.app.ui.navigation.AuraApp
import java.awt.Dimension
import javax.imageio.ImageIO

fun main() {
    // Configure Coil 3 with Desktop embedded/folder album art fetcher
    SingletonImageLoader.setSafe { context ->
        ImageLoader.Builder(context)
            .components {
                add(DesktopTrackArtworkKeyer())
                add(DesktopTrackArtworkFetcher.Factory())
            }
            .crossfade(true)
            .build()
    }

    val container = DesktopAppContainer()

    application {
        val windowState = rememberWindowState(
            size = DpSize(1240.dp, 820.dp),
            position = WindowPosition(Alignment.Center)
        )
        var previousPlacement by remember { mutableStateOf(WindowPlacement.Floating) }

        val windowIcon = remember {
            runCatching {
                Thread.currentThread().contextClassLoader
                    ?.getResourceAsStream("icons/aura_player.png")
                    ?.use { ImageIO.read(it) }
                    ?.toComposeImageBitmap()
                    ?.let(::BitmapPainter)
            }.getOrNull()
        }

        LaunchedEffect(Unit) {
            DesktopWindowBridge.onFullscreenChanged = { fullscreen ->
                if (fullscreen) {
                    if (windowState.placement != WindowPlacement.Fullscreen) {
                        previousPlacement = windowState.placement
                        windowState.placement = WindowPlacement.Fullscreen
                    }
                } else if (windowState.placement == WindowPlacement.Fullscreen) {
                    windowState.placement = previousPlacement
                }
            }
        }

        Window(
            onCloseRequest = {
                container.close()
                exitApplication()
            },
            title = "Aura Player",
            icon = windowIcon,
            state = windowState,
            onPreviewKeyEvent = { event ->
                if (event.type != KeyEventType.KeyDown) return@Window false
                when (event.key) {
                    Key.Escape -> {
                        if (windowState.placement == WindowPlacement.Fullscreen) {
                            windowState.placement = previousPlacement
                            true
                        } else {
                            DesktopWindowBridge.dispatchEscape()
                        }
                    }
                    Key.F11 -> {
                        if (windowState.placement == WindowPlacement.Fullscreen) {
                            windowState.placement = previousPlacement
                        } else {
                            previousPlacement = windowState.placement
                            windowState.placement = WindowPlacement.Fullscreen
                        }
                        true
                    }
                    Key.DirectionRight -> {
                        if (event.isCtrlPressed) {
                            container.playbackController.skipToNext()
                            true
                        } else {
                            false
                        }
                    }
                    Key.DirectionLeft -> {
                        if (event.isCtrlPressed) {
                            container.playbackController.skipToPrevious()
                            true
                        } else {
                            false
                        }
                    }
                    else -> false
                }
            }
        ) {
            window.minimumSize = Dimension(420, 620)
            AuraApp(appContainer = container)
        }
    }
}
