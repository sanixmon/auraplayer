package com.auraplayer.app.desktop

import java.io.File
import java.net.URI

enum class DesktopOs(val displayName: String) {
    WINDOWS("Windows"),
    LINUX("Linux"),
    MACOS("macOS")
}

object DesktopPaths {
    val currentOs: DesktopOs by lazy {
        val osName = System.getProperty("os.name", "").lowercase()
        when {
            osName.contains("win") -> DesktopOs.WINDOWS
            osName.contains("mac") -> DesktopOs.MACOS
            else -> DesktopOs.LINUX
        }
    }

    val isWindows: Boolean get() = currentOs == DesktopOs.WINDOWS
    val isLinux: Boolean get() = currentOs == DesktopOs.LINUX

    fun appDataDir(): File {
        val dir = when (currentOs) {
            DesktopOs.WINDOWS -> {
                val appData = System.getenv("APPDATA")?.takeIf { it.isNotBlank() }
                    ?: File(System.getProperty("user.home", "."), "AppData/Roaming").absolutePath
                File(appData, "AuraPlayer")
            }
            DesktopOs.MACOS -> {
                File(System.getProperty("user.home", "."), "Library/Application Support/AuraPlayer")
            }
            DesktopOs.LINUX -> {
                val xdgData = System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() }
                    ?: File(System.getProperty("user.home", "."), ".local/share").absolutePath
                File(xdgData, "auraplayer")
            }
        }
        dir.mkdirs()
        return dir
    }

    fun cacheDir(): File {
        val dir = when (currentOs) {
            DesktopOs.WINDOWS -> {
                val localAppData = System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() }
                    ?: File(System.getProperty("user.home", "."), "AppData/Local").absolutePath
                File(localAppData, "AuraPlayer/Cache")
            }
            DesktopOs.MACOS -> {
                File(System.getProperty("user.home", "."), "Library/Caches/AuraPlayer")
            }
            DesktopOs.LINUX -> {
                val xdgCache = System.getenv("XDG_CACHE_HOME")?.takeIf { it.isNotBlank() }
                    ?: File(System.getProperty("user.home", "."), ".cache").absolutePath
                File(xdgCache, "auraplayer")
            }
        }
        dir.mkdirs()
        return dir
    }

    fun databaseFile(): File = File(appDataDir(), "aura_player.db")

    fun preferencesFile(): File = File(appDataDir(), "aura_visualizer_prefs.preferences_pb")

    fun artworkCacheDir(): File = File(cacheDir(), "artwork").apply { mkdirs() }

    fun updatesCacheDir(): File = File(cacheDir(), "updates").apply { mkdirs() }

    fun defaultMusicDir(): File? {
        val home = File(System.getProperty("user.home", "."))
        if (isLinux) {
            val xdgFile = File(home, ".config/user-dirs.dirs")
            if (xdgFile.isFile) {
                val musicLine = runCatching {
                    xdgFile.readLines().firstOrNull { line ->
                        line.trimStart().startsWith("XDG_MUSIC_DIR=")
                    }
                }.getOrNull()
                if (!musicLine.isNullOrBlank()) {
                    val raw = musicLine.substringAfter('=').trim().trim('"')
                    val resolved = raw.replace("\$HOME", home.absolutePath)
                    val dir = File(resolved)
                    if (dir.isDirectory) return dir
                }
            }
        }
        val standard = File(home, "Music")
        return standard.takeIf { it.isDirectory }
    }

    fun uriOrPathToFile(uriOrPath: String): File? {
        if (uriOrPath.isBlank() || uriOrPath.startsWith("unavailable://")) return null
        return if (uriOrPath.startsWith("file://", ignoreCase = true)) {
            runCatching { File(URI(uriOrPath)) }.getOrNull()
        } else {
            File(uriOrPath)
        }
    }

    fun fileToCanonicalUri(file: File): String =
        runCatching { file.canonicalFile.toURI().toString() }
            .getOrElse { file.absoluteFile.toURI().toString() }
}
