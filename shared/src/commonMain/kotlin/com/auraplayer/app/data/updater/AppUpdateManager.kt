package com.auraplayer.app.data.updater

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class GitHubReleaseDto(
    @SerialName("tag_name") val tagName: String = "",
    val name: String = "",
    val body: String = "",
    @SerialName("published_at") val publishedAt: String = "",
    @SerialName("html_url") val htmlUrl: String = "",
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    val assets: List<GitHubAssetDto> = emptyList()
)

@Serializable
data class GitHubAssetDto(
    val name: String = "",
    val size: Long = 0L,
    @SerialName("browser_download_url") val browserDownloadUrl: String = ""
)

data class AppUpdateInfo(
    val versionName: String,
    val tagName: String,
    val releaseName: String,
    val publishedAt: String,
    val releaseNotes: ChangelogRelease,
    val assetDownloadUrl: String?,
    val assetName: String?,
    val assetSizeBytes: Long,
    val htmlUrl: String
)

sealed interface UpdateCheckResult {
    data class UpdateAvailable(val info: AppUpdateInfo) : UpdateCheckResult
    data class UpToDate(val currentVersion: String, val latestRelease: AppUpdateInfo?) : UpdateCheckResult
    data class Error(val message: String) : UpdateCheckResult
}

interface AppUpdateManager {
    fun loadBundledChangelog(): List<ChangelogRelease>
    suspend fun checkForUpdate(currentVersion: String): UpdateCheckResult
    suspend fun downloadUpdateAsset(info: AppUpdateInfo, onProgress: (Float) -> Unit): String
    fun canInstallDirectly(): Boolean
    fun launchInstall(downloadedPath: String): Boolean
    fun openReleasePage(url: String): Boolean

    companion object {
        const val DEFAULT_REPO_OWNER = "sanixmon"
        const val DEFAULT_REPO_NAME = "auraplayer"

        /**
         * Compares two semantic version strings (e.g. "v1.3.0" vs "1.2.10").
         * Returns > 0 if [remote] is newer than [local], 0 if equal, < 0 if older.
         */
        fun compareSemanticVersions(remote: String, local: String): Int {
            val remoteParts = parseNumericParts(remote)
            val localParts = parseNumericParts(local)
            val maxLen = maxOf(remoteParts.size, localParts.size)
            for (i in 0 until maxLen) {
                val r = remoteParts.getOrElse(i) { 0 }
                val l = localParts.getOrElse(i) { 0 }
                if (r != l) return r.compareTo(l)
            }
            return 0
        }

        private fun parseNumericParts(version: String): List<Int> {
            val core = version.trim().removePrefix("v").removePrefix("V").substringBefore('-')
            return core.split('.').map { token ->
                token.takeWhile { it.isDigit() }.toIntOrNull() ?: 0
            }
        }
    }
}
