package com.auraplayer.app.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.unit.Dp
import com.auraplayer.app.data.model.Track
import com.auraplayer.app.desktop.DesktopArtworkExtractor
import com.auraplayer.app.desktop.DesktopFileDialogs
import com.auraplayer.app.desktop.DesktopPaths
import org.jetbrains.skia.ImageFilter
import org.jetbrains.skia.RuntimeEffect
import org.jetbrains.skia.RuntimeShaderBuilder
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList

object DesktopWindowBridge {
    @Volatile
    var versionName: String = "1.5.0"

    @Volatile
    var versionCode: Int = 4

    @Volatile
    var onFullscreenChanged: ((Boolean) -> Unit)? = null

    private val backHandlers = CopyOnWriteArrayList<Pair<Any, () -> Unit>>()

    fun registerBackHandler(key: Any, handler: () -> Unit) {
        unregisterBackHandler(key)
        backHandlers.add(key to handler)
    }

    fun unregisterBackHandler(key: Any) {
        backHandlers.removeAll { it.first === key }
    }

    fun dispatchEscape(): Boolean {
        val last = backHandlers.lastOrNull() ?: return false
        last.second.invoke()
        return true
    }
}

actual fun elapsedRealtimeMs(): Long = System.nanoTime() / 1_000_000L

actual fun currentEpochMs(): Long = System.currentTimeMillis()

actual fun generateUuidString(): String = UUID.randomUUID().toString()

actual fun <R> platformSynchronized(lock: Any, block: () -> R): R = synchronized(lock, block)

actual fun getPlatformAppInfo(): PlatformAppInfo = PlatformAppInfo(
    versionName = DesktopWindowBridge.versionName,
    versionCode = DesktopWindowBridge.versionCode,
    platformLabel = "${DesktopPaths.currentOs.displayName} Desktop",
    isDesktop = true
)

@Composable
actual fun PlatformBackHandler(
    enabled: Boolean,
    onBack: () -> Unit
) {
    val token = remember { Any() }
    DisposableEffect(enabled, onBack) {
        if (enabled) {
            DesktopWindowBridge.registerBackHandler(token, onBack)
        } else {
            DesktopWindowBridge.unregisterBackHandler(token)
        }
        onDispose {
            DesktopWindowBridge.unregisterBackHandler(token)
        }
    }
}

@Composable
actual fun PlatformSystemBarsEffect(
    fullscreen: Boolean,
    keepScreenOn: Boolean
) {
    DisposableEffect(fullscreen) {
        DesktopWindowBridge.onFullscreenChanged?.invoke(fullscreen)
        onDispose {
            DesktopWindowBridge.onFullscreenChanged?.invoke(false)
        }
    }
}

@Composable
actual fun Modifier.platformBlur(radius: Dp): Modifier = this.blur(radius)

actual fun platformBlurAlpha(defaultAlpha: Float, fallbackAlpha: Float): Float = defaultAlpha

private const val RGB_SPLIT_SKSL = """
uniform shader content;
uniform float2 iResolution;
uniform float splitPx;

half4 main(float2 fragCoord) {
    if (splitPx < 0.35) {
        return content.eval(fragCoord);
    }
    float2 center = iResolution * 0.5;
    float2 delta = fragCoord - center;
    float len = max(length(delta), 0.001);
    float2 dir = delta / len;
    float radialFactor = clamp(len / max(iResolution.x, iResolution.y) * 1.65, 0.25, 1.0);
    float2 offset = dir * (splitPx * radialFactor);

    half4 gSample = content.eval(fragCoord);
    half r = content.eval(fragCoord + offset).r;
    half b = content.eval(fragCoord - offset).b;
    return half4(r, gSample.g, b, gSample.a);
}
"""

@Composable
actual fun rememberPlatformRgbSplitRenderEffect(
    widthPx: Float,
    heightPx: Float,
    splitPx: Float
): RenderEffect? {
    val runtimeEffect = remember {
        runCatching { RuntimeEffect.makeForShader(RGB_SPLIT_SKSL) }.getOrNull()
    }
    if (runtimeEffect == null || splitPx < 0.4f || widthPx <= 1f || heightPx <= 1f) {
        return null
    }
    return runCatching {
        val builder = RuntimeShaderBuilder(runtimeEffect).apply {
            uniform("iResolution", widthPx, heightPx)
            uniform("splitPx", splitPx)
        }
        ImageFilter.makeRuntimeShader(
            runtimeShaderBuilder = builder,
            shaderName = "content",
            input = null
        ).asComposeRenderEffect()
    }.getOrNull()
}

@Composable
actual fun rememberPlatformMediaActions(
    onPermissionResult: (Boolean) -> Unit
): PlatformMediaActions {
    return remember {
        object : PlatformMediaActions {
            override val hasLibraryPermission: Boolean = true
            override val supportsSystemMediaPermission: Boolean = false

            override fun requestLibraryPermission() {
                onPermissionResult(true)
            }

            override fun pickFolder(onPicked: (String) -> Unit) {
                DesktopFileDialogs.pickDirectoryAsync(onPicked)
            }

            override fun pickAudioFiles(onPicked: (List<String>) -> Unit) {
                DesktopFileDialogs.pickAudioFilesAsync(multiSelect = true, onPicked = onPicked)
            }

            override fun pickSingleAudioFile(onPicked: (String) -> Unit) {
                DesktopFileDialogs.pickAudioFilesAsync(multiSelect = false) { files ->
                    files.firstOrNull()?.let(onPicked)
                }
            }
        }
    }
}

actual suspend fun loadTrackArtworkPixels(track: Track, maxSizePx: Int): RgbaImagePixels? =
    DesktopArtworkExtractor.loadRgbaPixels(
        trackUri = track.uri,
        albumArtUri = track.albumArtUri,
        maxSizePx = maxSizePx
    )
