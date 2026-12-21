package com.auraplayer.app.data.local.store

import com.auraplayer.app.data.model.AudioFormat
import com.auraplayer.app.data.model.Track
import com.auraplayer.app.data.model.TrackFingerprint
import com.auraplayer.app.data.model.WatchedFolder
import kotlinx.coroutines.flow.Flow

data class TrackRecord(
    val id: Long = 0L,
    val mediaStoreId: Long?,
    val uri: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val format: String,
    val mimeType: String,
    val sizeBytes: Long,
    val dateAddedSec: Long,
    val albumArtUri: String?,
    val isExternalImport: Boolean,
    val isAvailable: Boolean = true,
    val fingerprint: String = TrackFingerprint.compute(title, durationMs, sizeBytes)
) {
    fun toDomain(): Track = Track(
        id = id,
        mediaStoreId = mediaStoreId,
        uri = uri,
        title = title,
        artist = artist,
        album = album,
        durationMs = durationMs,
        format = AudioFormat.entries.firstOrNull { it.name == format }
            ?: AudioFormat.fromMetadata(mimeType, uri),
        mimeType = mimeType,
        sizeBytes = sizeBytes,
        dateAddedSec = dateAddedSec,
        albumArtUri = albumArtUri,
        isExternalImport = isExternalImport,
        isAvailable = isAvailable,
        fingerprint = fingerprint
    )
}

data class PlaylistRecord(
    val id: Long = 0L,
    val name: String,
    val description: String = "",
    val createdAtMs: Long,
    val updatedAtMs: Long
)

data class PlaylistWithCountRecord(
    val id: Long,
    val name: String,
    val description: String,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val trackCount: Int
)

data class PlaylistEntryRecord(
    val entryId: Long = 0L,
    val playlistId: Long,
    val trackId: Long,
    val position: Int
)

data class PlaylistEntryWithTrackRecord(
    val entry: PlaylistEntryRecord,
    val track: TrackRecord
)

data class WatchedFolderRecord(
    val uri: String,
    val displayName: String,
    val addedAtMs: Long,
    val lastScannedAtMs: Long
) {
    fun toDomain(): WatchedFolder = WatchedFolder(
        uri = uri,
        displayName = displayName,
        addedAtMs = addedAtMs,
        lastScannedAtMs = lastScannedAtMs
    )
}

interface TrackStore {
    fun observeFilteredTracks(
        query: String,
        formatFilter: String?,
        sortBy: String,
        includeUnavailable: Boolean
    ): Flow<List<TrackRecord>>

    suspend fun getFilteredAvailableTracks(
        query: String,
        formatFilter: String?,
        sortBy: String
    ): List<TrackRecord>

    fun observeAvailableTracks(): Flow<List<TrackRecord>>
    suspend fun getAllTracksSnapshot(): List<TrackRecord>
    fun observeUnavailableCount(): Flow<Int>
    suspend fun getTrackByUri(uri: String): TrackRecord?
    suspend fun getTrackByFingerprint(fingerprint: String): TrackRecord?
    suspend fun insertSingleIgnore(track: TrackRecord): Long
    suspend fun insertIgnore(tracks: List<TrackRecord>): List<Long>
    suspend fun updateAndRelinkTrack(
        id: Long,
        mediaStoreId: Long?,
        uri: String,
        title: String,
        artist: String,
        album: String,
        durationMs: Long,
        format: String,
        mimeType: String,
        sizeBytes: Long,
        dateAddedSec: Long,
        albumArtUri: String?,
        isExternalImport: Boolean,
        fingerprint: String
    )
    suspend fun markUnavailableByIds(ids: List<Long>)
    suspend fun purgeUnavailableTracks(): Int
    suspend fun deleteTrackById(trackId: Long)
    suspend fun syncScannedTracks(
        scannedTracks: List<TrackRecord>,
        checkedExternalUris: Set<String>
    )
}

interface PlaylistStore {
    fun observePlaylistsWithCount(): Flow<List<PlaylistWithCountRecord>>
    suspend fun getAllPlaylistsSnapshot(): List<PlaylistRecord>
    fun observePlaylist(playlistId: Long): Flow<PlaylistRecord?>
    fun observeEntriesWithTrack(playlistId: Long): Flow<List<PlaylistEntryWithTrackRecord>>
    suspend fun getEntriesWithTrackSnapshot(playlistId: Long): List<PlaylistEntryWithTrackRecord>
    suspend fun insertPlaylist(playlist: PlaylistRecord): Long
    suspend fun updatePlaylistDetails(
        playlistId: Long,
        name: String,
        description: String,
        updatedAtMs: Long
    )
    suspend fun touchPlaylist(playlistId: Long, updatedAtMs: Long)
    suspend fun deletePlaylist(playlistId: Long)
    suspend fun insertEntries(entries: List<PlaylistEntryRecord>)
    suspend fun removeEntryById(entryId: Long)
    suspend fun addTrackAtEnd(playlistId: Long, trackId: Long, nowMs: Long)
    suspend fun reorderEntries(playlistId: Long, orderedEntryIds: List<Long>, nowMs: Long)
}

interface WatchedFolderStore {
    fun observeAll(): Flow<List<WatchedFolderRecord>>
    suspend fun getAll(): List<WatchedFolderRecord>
    suspend fun upsert(folder: WatchedFolderRecord)
    suspend fun updateLastScanned(uri: String, scannedAtMs: Long)
    suspend fun deleteByUri(uri: String)
}
