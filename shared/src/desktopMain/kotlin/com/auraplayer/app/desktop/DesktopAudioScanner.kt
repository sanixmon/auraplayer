package com.auraplayer.app.desktop

import com.auraplayer.app.data.local.store.TrackRecord
import com.auraplayer.app.data.model.AudioFormat
import com.auraplayer.app.data.model.TrackFingerprint
import com.auraplayer.app.data.scanner.LocalAudioScanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.util.concurrent.TimeUnit
import javax.sound.sampled.AudioSystem
import kotlin.math.roundToLong

/**
 * Desktop filesystem scanner for Windows & Linux.
 * - `scanDeviceMediaStore()` scans the OS default Music directory (`~/Music` or `%USERPROFILE%\Music`).
 * - `scanWatchedFolder()` recursively traverses user-added folders up to depth 8.
 * - Uses `ffprobe` for rich metadata across all 21 audio formats, with a pure-JVM WAV/filename fallback.
 */
class DesktopAudioScanner(
    private val defaultMusicDirProvider: () -> File? = { DesktopPaths.defaultMusicDir() }
) : LocalAudioScanner {

    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun scanDeviceMediaStore(): List<TrackRecord> = withContext(Dispatchers.IO) {
        val defaultDir = defaultMusicDirProvider() ?: return@withContext emptyList()
        if (!defaultDir.isDirectory) return@withContext emptyList()
        val results = mutableListOf<TrackRecord>()
        traverseDir(defaultDir, depth = 0, isExternal = false, out = results)
        results
    }

    override suspend fun scanWatchedFolder(treeUriString: String): List<TrackRecord> =
        withContext(Dispatchers.IO) {
            val root = DesktopPaths.uriOrPathToFile(treeUriString) ?: return@withContext emptyList()
            if (!root.exists() || !root.isDirectory) return@withContext emptyList()
            val results = mutableListOf<TrackRecord>()
            traverseDir(root, depth = 0, isExternal = true, out = results)
            results
        }

    override suspend fun extractExternalTrack(uriString: String): TrackRecord? =
        withContext(Dispatchers.IO) {
            val file = DesktopPaths.uriOrPathToFile(uriString) ?: return@withContext null
            if (!file.isFile || !file.canRead()) return@withContext null
            extractFromFile(file, isExternal = true)
        }

    override suspend fun takeFolderPermissionAndName(treeUriString: String): String? =
        withContext(Dispatchers.IO) {
            val dir = DesktopPaths.uriOrPathToFile(treeUriString) ?: return@withContext null
            if (!dir.exists() || !dir.isDirectory) return@withContext null
            dir.name.ifBlank { dir.absolutePath }
        }

    override suspend fun isUriReadable(uriString: String): Boolean = withContext(Dispatchers.IO) {
        val file = DesktopPaths.uriOrPathToFile(uriString) ?: return@withContext false
        file.isFile && file.canRead()
    }

    private fun traverseDir(
        dir: File,
        depth: Int,
        isExternal: Boolean,
        out: MutableList<TrackRecord>
    ) {
        if (depth > MAX_FOLDER_DEPTH) return
        val children = dir.listFiles() ?: return
        for (child in children) {
            if (child.name.startsWith(".")) continue
            if (child.isDirectory) {
                traverseDir(child, depth + 1, isExternal, out)
            } else if (child.isFile && child.canRead()) {
                val format = AudioFormat.fromMetadata(null, child.name)
                if (format != AudioFormat.OTHER) {
                    extractFromFile(child, isExternal = isExternal)?.let { out += it }
                }
            }
        }
    }

    private fun extractFromFile(file: File, isExternal: Boolean): TrackRecord? {
        val format = AudioFormat.fromMetadata(null, file.name)
        val sizeBytes = file.length().coerceAtLeast(0L)
        val dateAddedSec = (file.lastModified() / 1000L).coerceAtLeast(0L)

        val probed = probeWithFfprobe(file) ?: probeWithJavaSound(file)

        val defaultTitle = file.nameWithoutExtension.ifBlank { "Unknown Track" }
        val title = probed?.title?.takeIf { it.isNotBlank() } ?: defaultTitle
        val artist = probed?.artist?.takeIf { it.isNotBlank() } ?: "Unknown Artist"
        val album = probed?.album?.takeIf { it.isNotBlank() }
            ?: file.parentFile?.name?.takeIf { it.isNotBlank() }
            ?: "Local Music"
        val durationMs = (probed?.durationMs ?: 0L).coerceAtLeast(0L)
        val mimeType = format.mimeTypes.firstOrNull() ?: "audio/*"
        val canonicalUri = DesktopPaths.fileToCanonicalUri(file)

        return TrackRecord(
            mediaStoreId = null,
            uri = canonicalUri,
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            format = format.name,
            mimeType = mimeType,
            sizeBytes = sizeBytes,
            dateAddedSec = dateAddedSec,
            albumArtUri = null,
            isExternalImport = isExternal,
            isAvailable = true,
            fingerprint = TrackFingerprint.compute(
                titleOrFileName = file.name.ifEmpty { title },
                durationMs = durationMs,
                sizeBytes = sizeBytes
            )
        )
    }

    private data class ProbedMetadata(
        val title: String?,
        val artist: String?,
        val album: String?,
        val durationMs: Long
    )

    private fun probeWithFfprobe(file: File): ProbedMetadata? {
        val ffprobe = DesktopFfmpegLocator.findFfprobe() ?: return null
        return runCatching {
            val proc = ProcessBuilder(
                ffprobe,
                "-v", "quiet",
                "-print_format", "json",
                "-show_format",
                file.absolutePath
            ).redirectErrorStream(false).start()

            val output = proc.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val finished = proc.waitFor(5, TimeUnit.SECONDS)
            if (!finished) {
                proc.destroyForcibly()
                return null
            }
            if (proc.exitValue() != 0 || output.isBlank()) return null

            val root = json.parseToJsonElement(output).jsonObject
            val formatObj = root["format"]?.jsonObject ?: return null
            val durationSec = formatObj["duration"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull() ?: 0.0
            val tagsObj = formatObj["tags"]?.jsonObject
            val lowerTags = tagsObj?.toLowerCaseMap().orEmpty()

            ProbedMetadata(
                title = lowerTags["title"],
                artist = lowerTags["artist"] ?: lowerTags["album_artist"],
                album = lowerTags["album"],
                durationMs = (durationSec * 1000.0).roundToLong().coerceAtLeast(0L)
            )
        }.getOrNull()
    }

    private fun JsonObject.toLowerCaseMap(): Map<String, String> {
        val map = HashMap<String, String>(size)
        for ((k, v) in this) {
            val text = v.jsonPrimitive.contentOrNull?.trim()
            if (!text.isNullOrEmpty()) {
                map[k.lowercase()] = text
            }
        }
        return map
    }

    private fun probeWithJavaSound(file: File): ProbedMetadata? {
        return runCatching {
            val fileFormat = AudioSystem.getAudioFileFormat(file)
            val audioFormat = fileFormat.format
            val frameLength = fileFormat.frameLength
            val frameRate = audioFormat.frameRate
            val durationMs = if (frameLength > 0 && frameRate > 0f) {
                ((frameLength.toDouble() / frameRate.toDouble()) * 1000.0).roundToLong()
            } else {
                0L
            }
            ProbedMetadata(title = null, artist = null, album = null, durationMs = durationMs)
        }.getOrNull()
    }

    companion object {
        private const val MAX_FOLDER_DEPTH = 8
    }
}
