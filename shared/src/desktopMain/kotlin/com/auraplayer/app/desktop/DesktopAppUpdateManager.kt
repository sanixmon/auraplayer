package com.auraplayer.app.desktop

import com.auraplayer.app.data.updater.AppUpdateInfo
import com.auraplayer.app.data.updater.AppUpdateManager
import com.auraplayer.app.data.updater.ChangelogParser
import com.auraplayer.app.data.updater.ChangelogRelease
import com.auraplayer.app.data.updater.GitHubAssetDto
import com.auraplayer.app.data.updater.GitHubReleaseDto
import com.auraplayer.app.data.updater.UpdateCheckResult
import com.auraplayer.app.platform.getPlatformAppInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.awt.Desktop
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

class DesktopAppUpdateManager(
    private val repositoryOwner: String = AppUpdateManager.DEFAULT_REPO_OWNER,
    private val repositoryName: String = AppUpdateManager.DEFAULT_REPO_NAME
) : AppUpdateManager {

    private val json = Json { ignoreUnknownKeys = true }

    override fun loadBundledChangelog(): List<ChangelogRelease> {
        val raw = runCatching {
            javaClass.classLoader?.getResourceAsStream("CHANGELOG.md")
                ?.bufferedReader(Charsets.UTF_8)
                ?.use { it.readText() }
        }.getOrNull()
            ?: runCatching {
                File("CHANGELOG.md").takeIf { it.isFile }?.readText(Charsets.UTF_8)
            }.getOrNull()
            ?: return emptyList()
        return ChangelogParser.parseChangelog(raw)
    }

    override suspend fun checkForUpdate(currentVersion: String): UpdateCheckResult =
        withContext(Dispatchers.IO) {
            val apiUrl = "https://api.github.com/repos/$repositoryOwner/$repositoryName/releases/latest"
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(apiUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 10_000
                    readTimeout = 15_000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "AuraPlayer/$currentVersion (${DesktopPaths.currentOs.displayName})")
                }
                val code = connection.responseCode
                if (code == HttpURLConnection.HTTP_NOT_FOUND) {
                    return@withContext UpdateCheckResult.UpToDate(currentVersion, null)
                }
                if (code !in 200..299) {
                    return@withContext UpdateCheckResult.Error("GitHub returned HTTP $code")
                }

                val payload = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val dto = json.decodeFromString<GitHubReleaseDto>(payload)
                if (dto.tagName.isBlank()) {
                    return@withContext UpdateCheckResult.UpToDate(currentVersion, null)
                }

                val remoteVersion = dto.tagName.removePrefix("v").trim()
                val asset = selectDesktopAsset(dto.assets)
                val info = AppUpdateInfo(
                    versionName = remoteVersion,
                    tagName = dto.tagName,
                    releaseName = dto.name.ifBlank { "Aura Player v$remoteVersion" },
                    publishedAt = dto.publishedAt,
                    releaseNotes = ChangelogParser.parseReleaseNotes(
                        version = remoteVersion,
                        body = dto.body,
                        publishedDate = dto.publishedAt
                    ),
                    assetDownloadUrl = asset?.browserDownloadUrl?.takeIf { it.isNotBlank() },
                    assetName = asset?.name,
                    assetSizeBytes = asset?.size ?: 0L,
                    htmlUrl = dto.htmlUrl
                )

                if (AppUpdateManager.compareSemanticVersions(remoteVersion, currentVersion) > 0) {
                    UpdateCheckResult.UpdateAvailable(info)
                } else {
                    UpdateCheckResult.UpToDate(currentVersion, info)
                }
            } catch (e: Exception) {
                UpdateCheckResult.Error(e.message ?: "Unable to reach GitHub Releases")
            } finally {
                connection?.disconnect()
            }
        }

    override suspend fun downloadUpdateAsset(
        info: AppUpdateInfo,
        onProgress: (Float) -> Unit
    ): String = withContext(Dispatchers.IO) {
        val downloadUrl = info.assetDownloadUrl
            ?: error("Release v${info.versionName} does not contain a ${DesktopPaths.currentOs.displayName} package.")
        val updatesDir = DesktopPaths.updatesCacheDir()
        updatesDir.listFiles()?.forEach { old -> if (old.isFile) old.delete() }

        val safeFileName = (info.assetName ?: "aura-player-v${info.versionName}.bin")
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
        val partFile = File(updatesDir, "$safeFileName.part")
        val targetFile = File(updatesDir, safeFileName)

        var connection: HttpURLConnection? = null
        try {
            connection = openFollowingRedirects(downloadUrl, getPlatformAppInfo().versionName)
            val code = connection.responseCode
            if (code !in 200..299) error("Download failed (HTTP $code)")

            val totalBytes = connection.contentLengthLong.takeIf { it > 0L } ?: info.assetSizeBytes
            var downloadedBytes = 0L
            val buffer = ByteArray(16 * 1024)

            connection.inputStream.use { input ->
                partFile.outputStream().use { output ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        downloadedBytes += read
                        if (totalBytes > 0L) {
                            onProgress((downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f))
                        }
                    }
                    output.flush()
                }
            }

            if (targetFile.exists()) targetFile.delete()
            if (!partFile.renameTo(targetFile)) {
                partFile.copyTo(targetFile, overwrite = true)
                partFile.delete()
            }
            onProgress(1f)
            targetFile.absolutePath
        } catch (e: Exception) {
            partFile.delete()
            throw e
        } finally {
            connection?.disconnect()
        }
    }

    override fun canInstallDirectly(): Boolean = true

    override fun launchInstall(downloadedPath: String): Boolean {
        val file = File(downloadedPath)
        if (!file.exists()) return false
        return runCatching {
            when (DesktopPaths.currentOs) {
                DesktopOs.WINDOWS -> {
                    if (Desktop.isDesktopSupported()) {
                        Desktop.getDesktop().open(file)
                    } else {
                        ProcessBuilder("cmd", "/c", "start", "", file.absolutePath).start()
                    }
                    true
                }
                DesktopOs.LINUX -> {
                    ProcessBuilder("xdg-open", file.parentFile?.absolutePath ?: file.absolutePath).start()
                    true
                }
                DesktopOs.MACOS -> {
                    ProcessBuilder("open", file.absolutePath).start()
                    true
                }
            }
        }.getOrDefault(false)
    }

    override fun openReleasePage(url: String): Boolean {
        if (url.isBlank()) return false
        return runCatching {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(URI(url))
                true
            } else if (DesktopPaths.isLinux) {
                ProcessBuilder("xdg-open", url).start()
                true
            } else {
                false
            }
        }.getOrDefault(false)
    }

    private fun selectDesktopAsset(assets: List<GitHubAssetDto>): GitHubAssetDto? {
        return when (DesktopPaths.currentOs) {
            DesktopOs.WINDOWS -> {
                assets.firstOrNull { it.name.endsWith(".msi", ignoreCase = true) }
                    ?: assets.firstOrNull { it.name.endsWith(".exe", ignoreCase = true) }
                    ?: assets.firstOrNull {
                        it.name.endsWith(".zip", ignoreCase = true) &&
                            it.name.contains("win", ignoreCase = true)
                    }
            }
            DesktopOs.LINUX -> {
                assets.firstOrNull { it.name.endsWith(".deb", ignoreCase = true) }
                    ?: assets.firstOrNull { it.name.endsWith(".AppImage", ignoreCase = true) }
                    ?: assets.firstOrNull {
                        it.name.endsWith(".tar.gz", ignoreCase = true) &&
                            it.name.contains("linux", ignoreCase = true)
                    }
            }
            DesktopOs.MACOS -> {
                assets.firstOrNull { it.name.endsWith(".dmg", ignoreCase = true) }
            }
        }
    }

    private fun openFollowingRedirects(urlString: String, currentVersion: String): HttpURLConnection {
        var currentUrl = urlString
        repeat(5) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 15_000
                readTimeout = 60_000
                setRequestProperty("User-Agent", "AuraPlayer/$currentVersion")
            }
            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val nextLocation = conn.getHeaderField("Location")
                conn.disconnect()
                if (nextLocation.isNullOrBlank()) error("Redirect location missing")
                currentUrl = nextLocation
            } else {
                return conn
            }
        }
        error("Too many redirects while downloading update")
    }
}
