package com.auraplayer.app.data.local.db

import com.auraplayer.app.data.local.store.PlaylistEntryRecord
import com.auraplayer.app.data.local.store.PlaylistEntryWithTrackRecord
import com.auraplayer.app.data.local.store.PlaylistRecord
import com.auraplayer.app.data.local.store.PlaylistStore
import com.auraplayer.app.data.local.store.PlaylistWithCountRecord
import com.auraplayer.app.data.local.store.TrackRecord
import com.auraplayer.app.data.local.store.TrackStore
import com.auraplayer.app.data.local.store.WatchedFolderRecord
import com.auraplayer.app.data.local.store.WatchedFolderStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

internal fun TrackEntity.toRecord(): TrackRecord = TrackRecord(
    id = id,
    mediaStoreId = mediaStoreId,
    uri = uri,
    title = title,
    artist = artist,
    album = album,
    durationMs = durationMs,
    format = format,
    mimeType = mimeType,
    sizeBytes = sizeBytes,
    dateAddedSec = dateAddedSec,
    albumArtUri = albumArtUri,
    isExternalImport = isExternalImport,
    isAvailable = isAvailable,
    fingerprint = fingerprint
)

internal fun TrackRecord.toEntity(): TrackEntity = TrackEntity(
    id = id,
    mediaStoreId = mediaStoreId,
    uri = uri,
    title = title,
    artist = artist,
    album = album,
    durationMs = durationMs,
    format = format,
    mimeType = mimeType,
    sizeBytes = sizeBytes,
    dateAddedSec = dateAddedSec,
    albumArtUri = albumArtUri,
    isExternalImport = isExternalImport,
    isAvailable = isAvailable,
    fingerprint = fingerprint
)

class RoomTrackStoreAdapter(
    private val dao: TrackDao
) : TrackStore {

    override fun observeFilteredTracks(
        query: String,
        formatFilter: String?,
        sortBy: String,
        includeUnavailable: Boolean
    ): Flow<List<TrackRecord>> =
        dao.observeFilteredTracks(query, formatFilter, sortBy, includeUnavailable)
            .map { list -> list.map { it.toRecord() } }

    override suspend fun getFilteredAvailableTracks(
        query: String,
        formatFilter: String?,
        sortBy: String
    ): List<TrackRecord> =
        dao.getFilteredAvailableTracks(query, formatFilter, sortBy).map { it.toRecord() }

    override fun observeAvailableTracks(): Flow<List<TrackRecord>> =
        dao.observeAvailableTracks().map { list -> list.map { it.toRecord() } }

    override suspend fun getAllTracksSnapshot(): List<TrackRecord> =
        dao.getAllTracksSnapshot().map { it.toRecord() }

    override fun observeUnavailableCount(): Flow<Int> = dao.observeUnavailableCount()

    override suspend fun getTrackByUri(uri: String): TrackRecord? =
        dao.getTrackByUri(uri)?.toRecord()

    override suspend fun getTrackByFingerprint(fingerprint: String): TrackRecord? =
        dao.getTrackByFingerprint(fingerprint)?.toRecord()

    override suspend fun insertSingleIgnore(track: TrackRecord): Long =
        dao.insertSingleIgnore(track.toEntity())

    override suspend fun insertIgnore(tracks: List<TrackRecord>): List<Long> =
        dao.insertIgnore(tracks.map { it.toEntity() })

    override suspend fun updateAndRelinkTrack(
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
    ) {
        dao.updateAndRelinkTrack(
            id = id,
            mediaStoreId = mediaStoreId,
            uri = uri,
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            format = format,
            mimeType = mimeType,
            sizeBytes = sizeBytes,
            dateAddedSec = dateAddedSec,
            albumArtUri = albumArtUri,
            isExternalImport = isExternalImport,
            fingerprint = fingerprint
        )
    }

    override suspend fun markUnavailableByIds(ids: List<Long>) = dao.markUnavailableByIds(ids)

    override suspend fun purgeUnavailableTracks(): Int = dao.purgeUnavailableTracks()

    override suspend fun deleteTrackById(trackId: Long) = dao.deleteTrackById(trackId)

    override suspend fun syncScannedTracks(
        scannedTracks: List<TrackRecord>,
        checkedExternalUris: Set<String>
    ) {
        dao.syncScannedTracks(
            scannedTracks = scannedTracks.map { it.toEntity() },
            checkedExternalUris = checkedExternalUris
        )
    }
}

class RoomPlaylistStoreAdapter(
    private val dao: PlaylistDao
) : PlaylistStore {

    override fun observePlaylistsWithCount(): Flow<List<PlaylistWithCountRecord>> =
        dao.observePlaylistsWithCount().map { rows ->
            rows.map { r ->
                PlaylistWithCountRecord(
                    id = r.id,
                    name = r.name,
                    description = r.description,
                    createdAtMs = r.createdAtMs,
                    updatedAtMs = r.updatedAtMs,
                    trackCount = r.trackCount
                )
            }
        }

    override suspend fun getAllPlaylistsSnapshot(): List<PlaylistRecord> =
        dao.getAllPlaylistsSnapshot().map { it.toRecord() }

    override fun observePlaylist(playlistId: Long): Flow<PlaylistRecord?> =
        dao.observePlaylist(playlistId).map { it?.toRecord() }

    override fun observeEntriesWithTrack(playlistId: Long): Flow<List<PlaylistEntryWithTrackRecord>> =
        dao.observeEntriesWithTrack(playlistId).map { list -> list.map { it.toRecord() } }

    override suspend fun getEntriesWithTrackSnapshot(playlistId: Long): List<PlaylistEntryWithTrackRecord> =
        dao.getEntriesWithTrackSnapshot(playlistId).map { it.toRecord() }

    override suspend fun insertPlaylist(playlist: PlaylistRecord): Long =
        dao.insertPlaylist(
            PlaylistEntity(
                id = playlist.id,
                name = playlist.name,
                description = playlist.description,
                createdAtMs = playlist.createdAtMs,
                updatedAtMs = playlist.updatedAtMs
            )
        )

    override suspend fun updatePlaylistDetails(
        playlistId: Long,
        name: String,
        description: String,
        updatedAtMs: Long
    ) = dao.updatePlaylistDetails(playlistId, name, description, updatedAtMs)

    override suspend fun touchPlaylist(playlistId: Long, updatedAtMs: Long) =
        dao.touchPlaylist(playlistId, updatedAtMs)

    override suspend fun deletePlaylist(playlistId: Long) = dao.deletePlaylist(playlistId)

    override suspend fun insertEntries(entries: List<PlaylistEntryRecord>) {
        dao.insertEntries(
            entries.map { e ->
                PlaylistEntryEntity(
                    entryId = e.entryId,
                    playlistId = e.playlistId,
                    trackId = e.trackId,
                    position = e.position
                )
            }
        )
    }

    override suspend fun removeEntryById(entryId: Long) = dao.removeEntryById(entryId)

    override suspend fun addTrackAtEnd(playlistId: Long, trackId: Long, nowMs: Long) =
        dao.addTrackAtEnd(playlistId, trackId, nowMs)

    override suspend fun reorderEntries(playlistId: Long, orderedEntryIds: List<Long>, nowMs: Long) =
        dao.reorderEntries(playlistId, orderedEntryIds, nowMs)

    private fun PlaylistEntity.toRecord(): PlaylistRecord = PlaylistRecord(
        id = id,
        name = name,
        description = description,
        createdAtMs = createdAtMs,
        updatedAtMs = updatedAtMs
    )

    private fun PlaylistEntryWithTrackRelation.toRecord(): PlaylistEntryWithTrackRecord =
        PlaylistEntryWithTrackRecord(
            entry = PlaylistEntryRecord(
                entryId = entry.entryId,
                playlistId = entry.playlistId,
                trackId = entry.trackId,
                position = entry.position
            ),
            track = track.toRecord()
        )
}

class RoomWatchedFolderStoreAdapter(
    private val dao: WatchedFolderDao
) : WatchedFolderStore {

    override fun observeAll(): Flow<List<WatchedFolderRecord>> =
        dao.observeAll().map { list -> list.map { it.toRecord() } }

    override suspend fun getAll(): List<WatchedFolderRecord> =
        dao.getAll().map { it.toRecord() }

    override suspend fun upsert(folder: WatchedFolderRecord) {
        dao.upsert(
            WatchedFolderEntity(
                uri = folder.uri,
                displayName = folder.displayName,
                addedAtMs = folder.addedAtMs,
                lastScannedAtMs = folder.lastScannedAtMs
            )
        )
    }

    override suspend fun updateLastScanned(uri: String, scannedAtMs: Long) =
        dao.updateLastScanned(uri, scannedAtMs)

    override suspend fun deleteByUri(uri: String) = dao.deleteByUri(uri)

    private fun WatchedFolderEntity.toRecord(): WatchedFolderRecord = WatchedFolderRecord(
        uri = uri,
        displayName = displayName,
        addedAtMs = addedAtMs,
        lastScannedAtMs = lastScannedAtMs
    )
}
