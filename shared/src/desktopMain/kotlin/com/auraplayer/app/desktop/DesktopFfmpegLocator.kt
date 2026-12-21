package com.auraplayer.app.desktop

import java.io.File

/**
 * Resolves `ffmpeg` and `ffprobe` executables across Windows and Linux:
 * 1. Explicit env override (`AURA_FFMPEG_PATH` / `AURA_FFPROBE_PATH`)
 * 2. Bundled app resource directory (`compose.application.resources.dir`)
 * 3. System `PATH`
 * 4. Common Windows/Linux installation directories
 */
object DesktopFfmpegLocator {
    private val ffmpegName: String get() = if (DesktopPaths.isWindows) "ffmpeg.exe" else "ffmpeg"
    private val ffprobeName: String get() = if (DesktopPaths.isWindows) "ffprobe.exe" else "ffprobe"

    @Volatile
    private var cachedFfmpeg: String? = null

    @Volatile
    private var cachedFfprobe: String? = null

    @Volatile
    private var searchedFfmpeg = false

    @Volatile
    private var searchedFfprobe = false

    fun findFfmpeg(): String? {
        if (!searchedFfmpeg) {
            cachedFfmpeg = locateBinary(envVar = "AURA_FFMPEG_PATH", binaryName = ffmpegName)
            searchedFfmpeg = true
        }
        return cachedFfmpeg
    }

    fun findFfprobe(): String? {
        if (!searchedFfprobe) {
            cachedFfprobe = locateBinary(envVar = "AURA_FFPROBE_PATH", binaryName = ffprobeName)
            searchedFfprobe = true
        }
        return cachedFfprobe
    }

    private fun locateBinary(envVar: String, binaryName: String): String? {
        System.getenv(envVar)?.trim()?.takeIf { it.isNotEmpty() }?.let { explicit ->
            val f = File(explicit)
            if (f.isFile && f.canExecute()) return f.absolutePath
        }

        // Check bundled Compose Desktop app resources directory if present
        System.getProperty("compose.application.resources.dir")
            ?.takeIf { it.isNotBlank() }
            ?.let { resDir ->
                val direct = File(resDir, binaryName)
                if (direct.isFile && direct.canExecute()) return direct.absolutePath
                val binChild = File(File(resDir, "bin"), binaryName)
                if (binChild.isFile && binChild.canExecute()) return binChild.absolutePath
            }

        // Check system PATH
        val pathEnv = System.getenv("PATH").orEmpty()
        for (entry in pathEnv.split(File.pathSeparatorChar)) {
            if (entry.isBlank()) continue
            val candidate = File(entry.trim(), binaryName)
            if (candidate.isFile && candidate.canExecute()) {
                return candidate.absolutePath
            }
        }

        // Check common OS-specific fallback install directories
        val fallbacks = if (DesktopPaths.isWindows) {
            val localAppData = System.getenv("LOCALAPPDATA").orEmpty()
            val userHome = System.getProperty("user.home", "")
            listOf(
                File("C:/ffmpeg/bin", binaryName),
                File("C:/Program Files/ffmpeg/bin", binaryName),
                File("C:/ProgramData/chocolatey/bin", binaryName),
                File("$userHome/scoop/shims", binaryName),
                File("$localAppData/Microsoft/WinGet/Links", binaryName)
            )
        } else {
            listOf(
                File("/usr/bin", binaryName),
                File("/usr/local/bin", binaryName),
                File("/snap/bin", binaryName),
                File("/opt/homebrew/bin", binaryName)
            )
        }

        return fallbacks.firstOrNull { it.isFile && it.canExecute() }?.absolutePath
    }
}
