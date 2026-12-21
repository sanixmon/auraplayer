package com.auraplayer.app.ui.util

import com.auraplayer.app.platform.formatFixedDecimal

fun formatDurationMs(durationMs: Long): String {
    val totalSeconds = (durationMs / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    val secStr = seconds.toString().padStart(2, '0')
    return if (hours > 0L) {
        val minStr = minutes.toString().padStart(2, '0')
        "$hours:$minStr:$secStr"
    } else {
        "$minutes:$secStr"
    }
}

fun formatFileSize(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    return when {
        mb >= 1.0 -> "${formatFixedDecimal(mb, 1)} MB"
        kb >= 1.0 -> "${formatFixedDecimal(kb, 0)} KB"
        else -> "$bytes B"
    }
}
