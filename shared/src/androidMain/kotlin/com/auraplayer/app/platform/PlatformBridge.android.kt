package com.auraplayer.app.platform

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.auraplayer.app.data.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

object AndroidPlatformContextHolder {
    @Volatile
    var appContext: Context? = null

    @Volatile
    var versionName: String = "1.5.1"

    @Volatile
    var versionCode: Int = 5
}

actual fun elapsedRealtimeMs(): Long = SystemClock.elapsedRealtime()

actual fun currentEpochMs(): Long = System.currentTimeMillis()

actual fun generateUuidString(): String = UUID.randomUUID().toString()

actual fun <R> platformSynchronized(lock: Any, block: () -> R): R = synchronized(lock, block)

actual fun getPlatformAppInfo(): PlatformAppInfo = PlatformAppInfo(
    versionName = AndroidPlatformContextHolder.versionName,
    versionCode = AndroidPlatformContextHolder.versionCode,
    platformLabel = "Android • build ${AndroidPlatformContextHolder.versionCode}",
    isDesktop = false
)

@Composable
actual fun PlatformBackHandler(
    enabled: Boolean,
    onBack: () -> Unit
) {
    BackHandler(enabled = enabled, onBack = onBack)
}

@Composable
actual fun PlatformSystemBarsEffect(
    fullscreen: Boolean,
    keepScreenOn: Boolean
) {
    val view = LocalView.current
    DisposableEffect(view, fullscreen, keepScreenOn) {
        view.keepScreenOn = keepScreenOn
        val window = view.context.findActivity()?.window
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, view)
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (fullscreen) {
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            view.keepScreenOn = false
            if (window != null) {
                WindowCompat.getInsetsController(window, view).show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
actual fun Modifier.platformBlur(radius: Dp): Modifier =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        this.blur(radius)
    } else {
        this
    }

actual fun platformBlurAlpha(defaultAlpha: Float, fallbackAlpha: Float): Float =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) defaultAlpha else fallbackAlpha

private const val RGB_SPLIT_AGSL = """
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

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun buildAndroidRgbSplitEffect(
    shader: RuntimeShader,
    widthPx: Float,
    heightPx: Float,
    splitPx: Float
): androidx.compose.ui.graphics.RenderEffect {
    shader.setFloatUniform("iResolution", widthPx, heightPx)
    shader.setFloatUniform("splitPx", splitPx)
    return RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
}

@Composable
actual fun rememberPlatformRgbSplitRenderEffect(
    widthPx: Float,
    heightPx: Float,
    splitPx: Float
): androidx.compose.ui.graphics.RenderEffect? {
    val shader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            RuntimeShader(RGB_SPLIT_AGSL)
        } else {
            null
        }
    }
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        shader == null ||
        splitPx < 0.4f ||
        widthPx <= 1f ||
        heightPx <= 1f
    ) {
        return null
    }
    return buildAndroidRgbSplitEffect(shader, widthPx, heightPx, splitPx)
}

@Composable
actual fun rememberPlatformMediaActions(
    onPermissionResult: (Boolean) -> Unit
): PlatformMediaActions {
    val context = LocalContext.current
    val audioPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

    var hasAudioPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, audioPermission) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    var pendingFolderCallback by remember { mutableStateOf<((String) -> Unit)?>(null) }
    var pendingFilesCallback by remember { mutableStateOf<((List<String>) -> Unit)?>(null) }
    var pendingSingleFileCallback by remember { mutableStateOf<((String) -> Unit)?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        hasAudioPermission = grants[audioPermission] == true
        onPermissionResult(hasAudioPermission)
    }

    val folderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        val cb = pendingFolderCallback
        pendingFolderCallback = null
        if (uri != null && cb != null) {
            cb(uri.toString())
        }
    }

    val multiFilesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        val cb = pendingFilesCallback
        pendingFilesCallback = null
        if (uris.isNotEmpty() && cb != null) {
            cb(uris.map { it.toString() })
        }
    }

    val singleFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val cb = pendingSingleFileCallback
        pendingSingleFileCallback = null
        if (uri != null && cb != null) {
            cb(uri.toString())
        }
    }

    return remember(hasAudioPermission) {
        object : PlatformMediaActions {
            override val hasLibraryPermission: Boolean = hasAudioPermission
            override val supportsSystemMediaPermission: Boolean = true

            override fun requestLibraryPermission() {
                val perms = buildList {
                    add(audioPermission)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        add(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
                permissionLauncher.launch(perms.toTypedArray())
            }

            override fun pickFolder(onPicked: (String) -> Unit) {
                pendingFolderCallback = onPicked
                folderLauncher.launch(null)
            }

            override fun pickAudioFiles(onPicked: (List<String>) -> Unit) {
                pendingFilesCallback = onPicked
                multiFilesLauncher.launch(arrayOf("audio/*"))
            }

            override fun pickSingleAudioFile(onPicked: (String) -> Unit) {
                pendingSingleFileCallback = onPicked
                singleFileLauncher.launch(arrayOf("audio/*"))
            }
        }
    }
}

actual suspend fun loadTrackArtworkPixels(track: Track, maxSizePx: Int): RgbaImagePixels? =
    withContext(Dispatchers.IO) {
        val context = AndroidPlatformContextHolder.appContext ?: return@withContext null
        val bytes = extractAndroidArtworkBytes(context, track.uri, track.albumArtUri)
            ?: return@withContext null
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOpts)
        val rawW = boundsOpts.outWidth
        val rawH = boundsOpts.outHeight
        if (rawW <= 0 || rawH <= 0) return@withContext null

        var sampleSize = 1
        while ((rawW / sampleSize) > maxSizePx * 2 || (rawH / sampleSize) > maxSizePx * 2) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
            ?: return@withContext null
        try {
            val w = bmp.width
            val h = bmp.height
            val pixels = IntArray(w * h)
            bmp.getPixels(pixels, 0, w, 0, 0, w, h)
            RgbaImagePixels(width = w, height = h, pixels = pixels)
        } finally {
            bmp.recycle()
        }
    }

internal fun extractAndroidArtworkBytes(
    context: Context,
    trackUri: String,
    albumArtUri: String?
): ByteArray? {
    if (!trackUri.startsWith("unavailable://")) {
        val retriever = MediaMetadataRetriever()
        val embedded = try {
            retriever.setDataSource(context, Uri.parse(trackUri))
            retriever.embeddedPicture
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
        if (embedded != null && embedded.isNotEmpty()) {
            return embedded
        }
    }

    if (!albumArtUri.isNullOrBlank()) {
        val bytes = runCatching {
            context.contentResolver.openInputStream(Uri.parse(albumArtUri))?.use { it.readBytes() }
        }.getOrNull()
        if (bytes != null && bytes.isNotEmpty()) {
            return bytes
        }
    }

    return null
}
