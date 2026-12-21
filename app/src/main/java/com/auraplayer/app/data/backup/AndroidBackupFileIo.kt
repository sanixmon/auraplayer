package com.auraplayer.app.data.backup

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AndroidBackupFileIo(
    private val context: Context
) : BackupFileIo {

    override suspend fun writeText(target: String, content: String): Boolean =
        withContext(Dispatchers.IO) {
            val uri = Uri.parse(target)
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(content.toByteArray(Charsets.UTF_8))
                out.flush()
                true
            } ?: false
        }

    override suspend fun readText(target: String): String = withContext(Dispatchers.IO) {
        val uri = Uri.parse(target)
        context.contentResolver.openInputStream(uri)?.use { input ->
            input.bufferedReader(Charsets.UTF_8).readText()
        } ?: error("Unable to read backup file")
    }
}
