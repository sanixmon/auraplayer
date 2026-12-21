package com.auraplayer.app.data.updater

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import com.auraplayer.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

class AndroidAppUpdateManager(
    private val context: Context,
    private val repositoryOwner: String = AppUpdateManager.DEFAULT_REPO_OWNER,
    private val repositoryName: String = AppUpdateManager.DEFAULT_REPO_NAME
) : AppUpdateManager {
    private val json = Json { ignoreUnknownKeys = true }

    override fun loadBundledChangelog(): List<ChangelogRelease> {
        return runCatching {
            context.assets.open("CHANGELOG.md").bufferedReader(Charsets.UTF_8).use { reader ->
                ChangelogParser.parseChangelog(reader.readText())
            }
        }.getOrDefault(emptyList())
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
                    setRequestProperty("User-Agent", "AuraPlayer/$currentVersion")
                }

                val code = connection.responseCode
                if (code == HttpURLConnection.HTTP_NOT_FOUND) {
                    return@withContext UpdateCheckResult.UpToDate(
                        currentVersion = currentVersion,
                        latestRelease = null
                    )
                }
                if (code !in 200..299) {
                    return@withContext UpdateCheckResult.Error("GitHub returned HTTP $code")
                }

                val payload = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val dto = json.decodeFromString<GitHubReleaseDto>(payload)
                if (dto.tagName.isBlank()) {
                    return@withContext UpdateCheckResult.UpToDate(
                        currentVersion = currentVersion,
                        latestRelease = null
                    )
                }

                val remoteVersion = dto.tagName.removePrefix("v").trim()
                val apkAsset = dto.assets.firstOrNull { asset ->
                    asset.name.endsWith(".apk", ignoreCase = true) &&
                        asset.name.contains("arm64-v8a", ignoreCase = true)
                } ?: dto.assets.firstOrNull { asset ->
                    asset.name.endsWith(".apk", ignoreCase = true)
                }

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
                    assetDownloadUrl = apkAsset?.browserDownloadUrl?.takeIf { it.isNotBlank() },
                    assetName = apkAsset?.name,
                    assetSizeBytes = apkAsset?.size ?: 0L,
                    htmlUrl = dto.htmlUrl
                )

                if (AppUpdateManager.compareSemanticVersions(remoteVersion, currentVersion) > 0) {
                    UpdateCheckResult.UpdateAvailable(info)
                } else {
                    UpdateCheckResult.UpToDate(currentVersion = currentVersion, latestRelease = info)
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
            ?: error("Release v${info.versionName} does not contain an APK asset.")
        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        updatesDir.listFiles()?.forEach { old ->
            if (old.isFile) old.delete()
        }

        val safeFileName = (info.assetName ?: "aura-player-v${info.versionName}-arm64-v8a.apk")
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
        val partFile = File(updatesDir, "$safeFileName.part")
        val targetFile = File(updatesDir, safeFileName)

        var connection: HttpURLConnection? = null
        try {
            connection = openFollowingRedirects(downloadUrl, BuildConfig.VERSION_NAME)
            val code = connection.responseCode
            if (code !in 200..299) {
                error("Download failed (HTTP $code)")
            }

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

            if (targetFile.exists()) {
                targetFile.delete()
            }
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

    override fun canInstallDirectly(): Boolean = context.packageManager.canRequestPackageInstalls()

    override fun launchInstall(downloadedPath: String): Boolean {
        val intent = if (canInstallDirectly()) {
            createInstallIntent(File(downloadedPath))
        } else {
            createUnknownSourcesSettingsIntent()
        }
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    override fun openReleasePage(url: String): Boolean {
        if (url.isBlank()) return false
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun createUnknownSourcesSettingsIntent(): Intent {
        return Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun createInstallIntent(apkFile: File): Intent {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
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
                if (nextLocation.isNullOrBlank()) {
                    error("Redirect location missing")
                }
                currentUrl = nextLocation
            } else {
                return conn
            }
        }
        error("Too many redirects while downloading APK")
    }
}
