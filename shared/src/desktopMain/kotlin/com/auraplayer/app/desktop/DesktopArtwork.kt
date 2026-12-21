package com.auraplayer.app.desktop

import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.key.Keyer
import coil3.request.Options
import com.auraplayer.app.data.artwork.TrackArtworkRequest
import com.auraplayer.app.platform.RgbaImagePixels
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okio.Buffer
import okio.FileSystem
import java.io.ByteArrayInputStream
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import javax.imageio.ImageIO

object DesktopArtworkExtractor {

    private val folderCoverNames = listOf(
        "cover.jpg", "cover.jpeg", "cover.png", "cover.webp",
        "folder.jpg", "folder.jpeg", "folder.png",
        "front.jpg", "front.png", "album.jpg", "album.png"
    )

    fun extractBytesBlocking(trackUri: String, albumArtUri: String?): ByteArray? {
        if (trackUri.startsWith("unavailable://")) return null

        val trackFile = DesktopPaths.uriOrPathToFile(trackUri)
        if (trackFile != null && trackFile.isFile) {
            val cacheKey = sha256Hex("${trackFile.absolutePath}:${trackFile.lastModified()}:${trackFile.length()}")
            val cacheDir = DesktopPaths.artworkCacheDir()
            val cachedImg = File(cacheDir, "$cacheKey.img")
            val cachedMiss = File(cacheDir, "$cacheKey.none")

            if (cachedImg.isFile && cachedImg.length() > 0L) {
                return runCatching { cachedImg.readBytes() }.getOrNull()
            }
            if (cachedMiss.isFile) {
                return null
            }

            // 1. Try embedded artwork via FFmpeg
            val embedded = extractEmbeddedViaFfmpeg(trackFile)
            if (embedded != null && embedded.isNotEmpty()) {
                runCatching { cachedImg.writeBytes(embedded) }
                return embedded
            }

            // 2. Fallback to album cover image in the same folder
            val folderArt = findFolderCover(trackFile.parentFile)
            if (folderArt != null) {
                val bytes = runCatching { folderArt.readBytes() }.getOrNull()
                if (bytes != null && bytes.isNotEmpty()) {
                    runCatching { cachedImg.writeBytes(bytes) }
                    return bytes
                }
            }

            // Cache negative lookup so scrolling doesn't re-spawn ffmpeg
            runCatching { cachedMiss.createNewFile() }
        }

        if (!albumArtUri.isNullOrBlank()) {
            val artFile = DesktopPaths.uriOrPathToFile(albumArtUri)
            if (artFile != null && artFile.isFile) {
                return runCatching { artFile.readBytes() }.getOrNull()
            }
        }
        return null
    }

    suspend fun loadRgbaPixels(trackUri: String, albumArtUri: String?, maxSizePx: Int): RgbaImagePixels? =
        withContext(Dispatchers.IO) {
            val bytes = extractBytesBlocking(trackUri, albumArtUri) ?: return@withContext null
            val image = runCatching { ImageIO.read(ByteArrayInputStream(bytes)) }.getOrNull()
                ?: return@withContext null
            val srcW = image.width
            val srcH = image.height
            if (srcW <= 0 || srcH <= 0) return@withContext null

            val step = maxOf(1, maxOf(srcW, srcH) / maxSizePx.coerceAtLeast(16))
            val outW = (srcW + step - 1) / step
            val outH = (srcH + step - 1) / step
            val pixels = IntArray(outW * outH)
            var i = 0
            var y = 0
            while (y < srcH && i < pixels.size) {
                var x = 0
                while (x < srcW && i < pixels.size) {
                    pixels[i++] = image.getRGB(x, y)
                    x += step
                }
                y += step
            }
            RgbaImagePixels(width = outW, height = outH, pixels = pixels)
        }

    private fun extractEmbeddedViaFfmpeg(file: File): ByteArray? {
        val ffmpeg = DesktopFfmpegLocator.findFfmpeg() ?: return null
        return runCatching {
            val proc = ProcessBuilder(
                ffmpeg,
                "-hide_banner",
                "-loglevel", "error",
                "-i", file.absolutePath,
                "-an",
                "-vcodec", "png",
                "-frames:v", "1",
                "-f", "image2pipe",
                "pipe:1"
            ).redirectError(ProcessBuilder.Redirect.DISCARD).start()

            val bytes = proc.inputStream.use { it.readBytes() }
            val finished = proc.waitFor(4, TimeUnit.SECONDS)
            if (!finished) {
                proc.destroyForcibly()
                return null
            }
            if (proc.exitValue() == 0 && bytes.isNotEmpty()) bytes else null
        }.getOrNull()
    }

    private fun findFolderCover(dir: File?): File? {
        if (dir == null || !dir.isDirectory) return null
        val files = dir.listFiles() ?: return null
        val lowerByName = files.filter { it.isFile }.associateBy { it.name.lowercase() }
        for (name in folderCoverNames) {
            lowerByName[name]?.let { return it }
        }
        return null
    }

    private fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}

class DesktopTrackArtworkKeyer : Keyer<TrackArtworkRequest> {
    override fun key(data: TrackArtworkRequest, options: Options): String {
        return "aura_art:${data.trackUri}|${data.albumArtUri.orEmpty()}"
    }
}

class DesktopTrackArtworkFetcher(
    private val data: TrackArtworkRequest
) : Fetcher {
    override suspend fun fetch(): FetchResult? = withContext(Dispatchers.IO) {
        val bytes = DesktopArtworkExtractor.extractBytesBlocking(
            trackUri = data.trackUri,
            albumArtUri = data.albumArtUri
        ) ?: return@withContext null

        SourceFetchResult(
            source = ImageSource(
                source = Buffer().write(bytes),
                fileSystem = FileSystem.SYSTEM
            ),
            mimeType = null,
            dataSource = DataSource.DISK
        )
    }

    class Factory : Fetcher.Factory<TrackArtworkRequest> {
        override fun create(
            data: TrackArtworkRequest,
            options: Options,
            imageLoader: ImageLoader
        ): Fetcher = DesktopTrackArtworkFetcher(data)
    }
}
