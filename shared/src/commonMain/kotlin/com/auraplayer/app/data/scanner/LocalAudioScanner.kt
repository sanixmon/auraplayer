package com.auraplayer.app.data.scanner

import com.auraplayer.app.data.local.store.TrackRecord

interface LocalAudioScanner {
    suspend fun scanDeviceMediaStore(): List<TrackRecord>
    suspend fun scanWatchedFolder(treeUriString: String): List<TrackRecord>
    suspend fun extractExternalTrack(uriString: String): TrackRecord?
    suspend fun takeFolderPermissionAndName(treeUriString: String): String?
    suspend fun isUriReadable(uriString: String): Boolean
}
