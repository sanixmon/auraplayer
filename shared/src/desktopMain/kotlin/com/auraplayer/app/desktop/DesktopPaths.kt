package com.auraplayer.app.desktop

import java.io.File
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.nio.file.Paths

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
        val trimmed = uriOrPath.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("unavailable://", ignoreCase = true)) return null
        if (trimmed.startsWith("file:", ignoreCase = true)) {
            val fromNio = runCatching { Paths.get(URI(trimmed)).toFile() }.getOrNull()
            if (fromNio != null) return fromNio

            val fromIo = runCatching { File(URI(trimmed)) }.getOrNull()
            if (fromIo != null) return fromIo

            // Fallback for malformed/unescaped file: URIs (e.g., raw spaces or '#' in path)
            val stripped = trimmed
                .removePrefix("file://")
                .removePrefix("FILE://")
                .removePrefix("file:")
                .removePrefix("FILE:")
            val decoded = runCatching {
                URLDecoder.decode(stripped.replace("+", "%2B"), StandardCharsets.UTF_8.name())
            }.getOrDefault(stripped)
            val normalizedPath = if (isWindows && decoded.startsWith("/") && decoded.length >= 3 && decoded[2] == ':') {
                decoded.substring(1)
            } else {
                decoded
            }
            return File(normalizedPath)
        }
        return File(trimmed)
    }

    fun fileToCanonicalUri(file: File): String =
        runCatching { file.canonicalFile.toURI().toString() }
            .getOrElse { file.absoluteFile.toURI().toString() }
}
