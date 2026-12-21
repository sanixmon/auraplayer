package com.auraplayer.app.desktop

import com.auraplayer.app.data.backup.BackupFileIo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class DesktopBackupFileIo : BackupFileIo {
    override suspend fun writeText(target: String, content: String): Boolean =
        withContext(Dispatchers.IO) {
            val file = DesktopPaths.uriOrPathToFile(target) ?: return@withContext false
            file.parentFile?.mkdirs()
            file.writeText(content, Charsets.UTF_8)
            true
        }

    override suspend fun readText(target: String): String = withContext(Dispatchers.IO) {
        val file = DesktopPaths.uriOrPathToFile(target)
            ?: error("Unable to resolve backup file: $target")
        file.readText(Charsets.UTF_8)
    }
}
