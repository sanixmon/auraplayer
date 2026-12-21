package com.auraplayer.app.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import com.auraplayer.app.data.model.AppAccentMode
import com.auraplayer.app.data.model.Track
import com.auraplayer.app.data.model.VisualizerConfig
import com.auraplayer.app.platform.PlatformColorMath
import com.auraplayer.app.platform.RgbaImagePixels
import com.auraplayer.app.platform.loadTrackArtworkPixels
import kotlin.math.abs
import kotlin.math.ln

data class AccentColors(
    val primary: Color,
    val secondary: Color
)

val LocalAlbumAccentColors = compositionLocalOf {
    AccentColors(primary = AuraCyan, secondary = AuraViolet)
}

@Composable
fun rememberExtractedAlbumColors(
    currentTrack: Track?
): AccentColors {
    var extracted by remember { mutableStateOf<AccentColors?>(null) }

    LaunchedEffect(currentTrack?.id, currentTrack?.uri, currentTrack?.albumArtUri) {
        extracted = if (currentTrack == null) {
            null
        } else {
            val pixels = runCatching { loadTrackArtworkPixels(currentTrack, maxSizePx = 96) }.getOrNull()
            pixels?.let(::extractAccentColorsFromPixels)
        }
    }

    return extracted ?: AccentColors(primary = AuraCyan, secondary = AuraViolet)
}

fun resolveAppAccentColors(
    albumAccent: AccentColors,
    config: VisualizerConfig
): AccentColors = if (config.accentMode == AppAccentMode.DYNAMIC_ALBUM) {
    albumAccent
} else {
    AccentColors(
        primary = Color(config.customAppPrimaryArgb),
        secondary = Color(config.customAppSecondaryArgb)
    )
}

@Composable
fun rememberResolvedAccentColors(
    currentTrack: Track?,
    config: VisualizerConfig
): AccentColors {
    val albumAccent = rememberExtractedAlbumColors(currentTrack)
    return resolveAppAccentColors(albumAccent = albumAccent, config = config)
}

private data class QuantizedBucket(
    var rSum: Long = 0L,
    var gSum: Long = 0L,
    var bSum: Long = 0L,
    var count: Int = 0
)

private data class Swatch(
    val argb: Int,
    val population: Int,
    val hue: Float,
    val sat: Float,
    val lum: Float
)

/**
 * Pure-Kotlin 5-bit/channel color histogram swatch extractor matching Android Palette's
 * saturation + area-weighted selection so album accents look identical on Android, Windows, and Linux.
 */
internal fun extractAccentColorsFromPixels(image: RgbaImagePixels): AccentColors? {
    val pixels = image.pixels
    if (pixels.isEmpty()) return null

    val buckets = HashMap<Int, QuantizedBucket>(256)
    val stride = (pixels.size / 4096).coerceAtLeast(1)

    var idx = 0
    while (idx < pixels.size) {
        val argb = pixels[idx]
        idx += stride
        val alpha = (argb ushr 24) and 0xFF
        if (alpha < 128) continue
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        val key = ((r shr 3) shl 10) or ((g shr 3) shl 5) or (b shr 3)
        val bucket = buckets.getOrPut(key) { QuantizedBucket() }
        bucket.rSum += r
        bucket.gSum += g
        bucket.bSum += b
        bucket.count++
    }

    if (buckets.isEmpty()) return null

    val hsl = FloatArray(3)
    val swatches = buckets.values.map { b ->
        val r = (b.rSum / b.count).toInt().coerceIn(0, 255)
        val g = (b.gSum / b.count).toInt().coerceIn(0, 255)
        val bl = (b.bSum / b.count).toInt().coerceIn(0, 255)
        val argb = (0xFF shl 24) or (r shl 16) or (g shl 8) or bl
        PlatformColorMath.argbToHsl(argb, hsl)
        Swatch(argb = argb, population = b.count, hue = hsl[0], sat = hsl[1], lum = hsl[2])
    }

    val chromaticSwatches = swatches
        .filter { it.sat >= 0.14f && it.lum in 0.10f..0.92f }
        .sortedByDescending { swatch ->
            swatch.sat * ln(1.0 + swatch.population.toDouble()).toFloat()
        }

    val primarySwatch = chromaticSwatches.firstOrNull()
        ?: swatches.maxByOrNull { it.population }
        ?: return null

    val secondarySwatch = chromaticSwatches.firstOrNull { candidate ->
        hueDistanceDeg(primarySwatch.hue, candidate.hue) >= 28f
    }

    val primaryColor = normalizeForDarkSurface(primarySwatch.argb)
    val secondaryColor = if (secondarySwatch != null && secondarySwatch.sat >= 0.14f) {
        normalizeForDarkSurface(secondarySwatch.argb)
    } else {
        deriveSecondaryFromColor(primaryColor)
    }

    return AccentColors(
        primary = primaryColor,
        secondary = secondaryColor
    )
}

private fun normalizeForDarkSurface(argb: Int): Color {
    val hsl = FloatArray(3)
    PlatformColorMath.argbToHsl(argb, hsl)
    if (hsl[1] < 0.12f) {
        hsl[0] = 210f
        hsl[1] = 0.14f
        hsl[2] = 0.72f
    } else {
        hsl[1] = hsl[1].coerceIn(0.40f, 0.74f)
        hsl[2] = hsl[2].coerceIn(0.56f, 0.70f)
    }
    return Color(PlatformColorMath.hslToArgb(hsl[0], hsl[1], hsl[2]))
}

private fun deriveSecondaryFromColor(primary: Color): Color {
    val hsl = FloatArray(3)
    PlatformColorMath.argbToHsl(PlatformColorMath.colorToArgbInt(primary), hsl)
    hsl[0] = (hsl[0] + 34f) % 360f
    hsl[1] = hsl[1].coerceIn(0.32f, 0.68f)
    hsl[2] = hsl[2].coerceIn(0.54f, 0.68f)
    return Color(PlatformColorMath.hslToArgb(hsl[0], hsl[1], hsl[2]))
}

private fun hueDistanceDeg(a: Float, b: Float): Float {
    val diff = abs(a - b) % 360f
    return if (diff > 180f) 360f - diff else diff
}
