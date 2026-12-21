package com.auraplayer.app.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.unit.Dp
import com.auraplayer.app.data.model.Track
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Monotonic elapsed time in milliseconds (SystemClock.elapsedRealtime() on Android,
 * System.nanoTime() / 1_000_000L on Desktop JVM).
 */
expect fun elapsedRealtimeMs(): Long

expect fun currentEpochMs(): Long

expect fun generateUuidString(): String

expect fun <R> platformSynchronized(lock: Any, block: () -> R): R

data class PlatformAppInfo(
    val versionName: String,
    val versionCode: Int,
    val platformLabel: String,
    val isDesktop: Boolean
)

expect fun getPlatformAppInfo(): PlatformAppInfo

@Composable
expect fun PlatformBackHandler(
    enabled: Boolean,
    onBack: () -> Unit
)

@Composable
expect fun PlatformSystemBarsEffect(
    fullscreen: Boolean,
    keepScreenOn: Boolean
)

@Composable
expect fun Modifier.platformBlur(radius: Dp): Modifier

expect fun platformBlurAlpha(defaultAlpha: Float, fallbackAlpha: Float): Float

@Composable
expect fun rememberPlatformRgbSplitRenderEffect(
    widthPx: Float,
    heightPx: Float,
    splitPx: Float
): RenderEffect?

interface PlatformMediaActions {
    val hasLibraryPermission: Boolean
    val supportsSystemMediaPermission: Boolean
    fun requestLibraryPermission()
    fun pickFolder(onPicked: (String) -> Unit)
    fun pickAudioFiles(onPicked: (List<String>) -> Unit)
    fun pickSingleAudioFile(onPicked: (String) -> Unit)
}

@Composable
expect fun rememberPlatformMediaActions(
    onPermissionResult: (Boolean) -> Unit
): PlatformMediaActions

data class RgbaImagePixels(
    val width: Int,
    val height: Int,
    val pixels: IntArray
)

expect suspend fun loadTrackArtworkPixels(track: Track, maxSizePx: Int = 128): RgbaImagePixels?

/**
 * Pure-Kotlin color math (RGB <-> HSV / HSL) so VisualizerCanvas, ColorPickerDialog,
 * and DynamicThemeExtractor share identical color rendering on Android, Windows, and Linux.
 */
object PlatformColorMath {
    fun rgbToHsv(rInt: Int, gInt: Int, bInt: Int, outHsv: FloatArray) {
        val r = rInt.coerceIn(0, 255) / 255f
        val g = gInt.coerceIn(0, 255) / 255f
        val b = bInt.coerceIn(0, 255) / 255f
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val delta = maxC - minC

        val h = when {
            delta < 1e-6f -> 0f
            maxC == r -> 60f * (((g - b) / delta) % 6f)
            maxC == g -> 60f * (((b - r) / delta) + 2f)
            else -> 60f * (((r - g) / delta) + 4f)
        }
        val normalizedH = (h + 360f) % 360f
        val s = if (maxC < 1e-6f) 0f else delta / maxC

        outHsv[0] = normalizedH
        outHsv[1] = s.coerceIn(0f, 1f)
        outHsv[2] = maxC.coerceIn(0f, 1f)
    }

    fun argbToHsv(argb: Int, outHsv: FloatArray) {
        rgbToHsv((argb shr 16) and 0xFF, (argb shr 8) and 0xFF, argb and 0xFF, outHsv)
    }

    fun hsvToArgb(hDeg: Float, s: Float, v: Float, alpha: Int = 0xFF): Int {
        val h = ((hDeg % 360f) + 360f) % 360f
        val sat = s.coerceIn(0f, 1f)
        val valC = v.coerceIn(0f, 1f)
        val c = valC * sat
        val x = c * (1f - abs((h / 60f) % 2f - 1f))
        val m = valC - c
        val (r1, g1, b1) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        val r = ((r1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val g = ((g1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val b = ((b1 + m) * 255f).roundToInt().coerceIn(0, 255)
        return ((alpha and 0xFF) shl 24) or (r shl 16) or (g shl 8) or b
    }

    fun argbToHsl(argb: Int, outHsl: FloatArray) {
        val r = ((argb shr 16) and 0xFF) / 255f
        val g = ((argb shr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val delta = maxC - minC
        val l = (maxC + minC) / 2f

        val h: Float
        val s: Float
        if (delta < 1e-6f) {
            h = 0f
            s = 0f
        } else {
            h = when (maxC) {
                r -> ((g - b) / delta) % 6f
                g -> ((b - r) / delta) + 2f
                else -> ((r - g) / delta) + 4f
            } * 60f
            s = delta / (1f - abs(2f * l - 1f)).coerceAtLeast(1e-6f)
        }

        outHsl[0] = ((h % 360f) + 360f) % 360f
        outHsl[1] = s.coerceIn(0f, 1f)
        outHsl[2] = l.coerceIn(0f, 1f)
    }

    fun hslToArgb(hDeg: Float, s: Float, l: Float, alpha: Int = 0xFF): Int {
        val h = ((hDeg % 360f) + 360f) % 360f
        val sat = s.coerceIn(0f, 1f)
        val lum = l.coerceIn(0f, 1f)
        val c = (1f - abs(2f * lum - 1f)) * sat
        val x = c * (1f - abs((h / 60f) % 2f - 1f))
        val m = lum - c / 2f
        val (r1, g1, b1) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        val r = ((r1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val g = ((g1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val b = ((b1 + m) * 255f).roundToInt().coerceIn(0, 255)
        return ((alpha and 0xFF) shl 24) or (r shl 16) or (g shl 8) or b
    }

    fun colorToArgbInt(color: Color): Int {
        val a = (color.alpha * 255f).roundToInt().coerceIn(0, 255)
        val r = (color.red * 255f).roundToInt().coerceIn(0, 255)
        val g = (color.green * 255f).roundToInt().coerceIn(0, 255)
        val b = (color.blue * 255f).roundToInt().coerceIn(0, 255)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }
}

fun formatFixedDecimal(value: Double, decimals: Int): String {
    if (decimals <= 0) return value.roundToInt().toString()
    val sign = if (value < 0.0) "-" else ""
    val factor = 10.0.pow(decimals)
    val scaled = (abs(value) * factor).roundToInt()
    val intPart = scaled / factor.toInt()
    val fracPart = (scaled % factor.toInt()).toString().padStart(decimals, '0')
    return "$sign$intPart.$fracPart"
}

fun formatHexRgb(argb: Long): String {
    val rgb = (argb and 0x00FFFFFFL).toInt()
    return "#" + rgb.toString(16).uppercase().padStart(6, '0')
}
