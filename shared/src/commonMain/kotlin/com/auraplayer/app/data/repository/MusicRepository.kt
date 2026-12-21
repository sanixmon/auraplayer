package com.auraplayer.app.data.repository

import com.auraplayer.app.data.local.store.TrackRecord
import com.auraplayer.app.data.local.store.TrackStore
import com.auraplayer.app.data.local.store.WatchedFolderRecord
import com.auraplayer.app.data.local.store.WatchedFolderStore
import com.auraplayer.app.data.model.AudioFormat
import com.auraplayer.app.data.model.Track
import com.auraplayer.app.data.model.WatchedFolder
import com.auraplayer.app.data.scanner.LocalAudioScanner
import com.auraplayer.app.platform.currentEpochMs
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class LibrarySortOrder(val displayName: String) {
    TITLE("Title (A-Z)"),
    ARTIST("Artist"),
    ALBUM("Album"),
    DURATION("Duration"),
    DATE_ADDED("Recently Added")
}

class MusicRepository(
    private val trackStore: TrackStore,
    private val watchedFolderStore: WatchedFolderStore,
    private val scanner: LocalAudioScanner,
    private val clockMs: () -> Long = { currentEpochMs() }
) {

    fun observeAvailableTracks(): Flow<List<Track>> =
        trackStore.observeAvailableTracks().map { list -> list.map { it.toDomain() } }

    fun observeUnavailableCount(): Flow<Int> =
        trackStore.observeUnavailableCount()

    fun observeWatchedFolders(): Flow<List<WatchedFolder>> =
        watchedFolderStore.observeAll().map { folders -> folders.map { it.toDomain() } }

    fun observeFilteredTracks(
        query: String,
        formatFilter: AudioFormat?,
        sortOrder: LibrarySortOrder,
        includeUnavailable: Boolean
    ): Flow<List<Track>> {
        val cleanQuery = query.trim()
        return trackStore.observeFilteredTracks(
            query = cleanQuery,
            formatFilter = formatFilter?.name,
            sortBy = sortOrder.name,
            includeUnavailable = includeUnavailable
        ).map { list -> list.map { it.toDomain() } }
    }

    suspend fun getPlayableTracks(
        query: String,
        formatFilter: AudioFormat?,
        sortOrder: LibrarySortOrder
    ): List<Track> = trackStore.getFilteredAvailableTracks(
        query = query.trim(),
        formatFilter = formatFilter?.name,
        sortBy = sortOrder.name
    ).map { it.toDomain() }

    suspend fun syncDeviceLibrary(): Int {
        val mediaStoreTracks = scanner.scanDeviceMediaStore()
        val seenFingerprints = mediaStoreTracks.mapTo(mutableSetOf()) { it.fingerprint }
        val dedupedTracks = ArrayList<TrackRecord>(mediaStoreTracks.size)
        dedupedTracks.addAll(mediaStoreTracks)

        val watchedFolderTrackUris = mutableSetOf<String>()
        val watchedFolders = watchedFolderStore.getAll()
        val scanNowMs = clockMs()

        for (folder in watchedFolders) {
            val folderTracks = scanner.scanWatchedFolder(folder.uri)
            watchedFolderStore.updateLastScanned(folder.uri, scanNowMs)
            for (candidate in folderTracks) {
                watchedFolderTrackUris += candidate.uri
                if (seenFingerprints.add(candidate.fingerprint)) {
                    dedupedTracks += candidate
                }
            }
        }

        // Check readability for existing standalone external imports so missing ones become Unavailable.
        val existingTracks = trackStore.getAllTracksSnapshot()
        val checkedExternalUris = mutableSetOf<String>()
        checkedExternalUris.addAll(watchedFolderTrackUris)

        for (existing in existingTracks) {
            if (existing.isExternalImport && existing.uri !in watchedFolderTrackUris) {
                checkedExternalUris += existing.uri
                if (existing.isAvailable &&
                    !existing.uri.startsWith("unavailable://") &&
                    scanner.isUriReadable(existing.uri)
                ) {
                    dedupedTracks += existing
                }
            }
        }

        trackStore.syncScannedTracks(
            scannedTracks = dedupedTracks,
            checkedExternalUris = checkedExternalUris
        )
        return dedupedTracks.size
    }

    suspend fun addWatchedFolder(treeUriString: String): Boolean {
        val displayName = scanner.takeFolderPermissionAndName(treeUriString) ?: return false
        val now = clockMs()
        watchedFolderStore.upsert(
            WatchedFolderRecord(
                uri = treeUriString,
                displayName = displayName,
                addedAtMs = now,
                lastScannedAtMs = 0L
            )
        )
        syncDeviceLibrary()
        return true
    }

    suspend fun removeWatchedFolder(treeUriString: String) {
        watchedFolderStore.deleteByUri(treeUriString)
    }

    suspend fun importExternalFiles(uriStrings: List<String>): Int {
        var importedCount = 0
        for (uri in uriStrings) {
            val extracted = scanner.extractExternalTrack(uri) ?: continue
            val existingByUri = trackStore.getTrackByUri(uri)
            if (existingByUri != null) {
                if (!existingByUri.isAvailable) {
                    trackStore.updateAndRelinkTrack(
                        id = existingByUri.id,
                        mediaStoreId = null,
                        uri = extracted.uri,
                        title = extracted.title,
                        artist = extracted.artist,
                        album = extracted.album,
                        durationMs = extracted.durationMs,
                        format = extracted.format,
                        mimeType = extracted.mimeType,
                        sizeBytes = extracted.sizeBytes,
                        dateAddedSec = extracted.dateAddedSec,
                        albumArtUri = null,
                        isExternalImport = true,
                        fingerprint = extracted.fingerprint
                    )
                    importedCount++
                }
                continue
            }

            val existingUnavailableByFp = trackStore.getTrackByFingerprint(extracted.fingerprint)
                ?.takeIf { !it.isAvailable }
            if (existingUnavailableByFp != null) {
                trackStore.updateAndRelinkTrack(
                    id = existingUnavailableByFp.id,
                    mediaStoreId = null,
                    uri = extracted.uri,
                    title = extracted.title,
                    artist = extracted.artist,
                    album = extracted.album,
                    durationMs = extracted.durationMs,
                    format = extracted.format,
                    mimeType = extracted.mimeType,
                    sizeBytes = extracted.sizeBytes,
                    dateAddedSec = extracted.dateAddedSec,
                    albumArtUri = null,
                    isExternalImport = true,
                    fingerprint = extracted.fingerprint
                )
            } else {
                trackStore.insertSingleIgnore(extracted)
            }
            importedCount++
        }
        return importedCount
    }

    suspend fun relocateTrack(trackId: Long, newUriString: String): Boolean {
        val extracted = scanner.extractExternalTrack(newUriString) ?: return false
        trackStore.updateAndRelinkTrack(
            id = trackId,
            mediaStoreId = null,
            uri = extracted.uri,
            title = extracted.title,
            artist = extracted.artist,
            album = extracted.album,
            durationMs = extracted.durationMs,
            format = extracted.format,
            mimeType = extracted.mimeType,
            sizeBytes = extracted.sizeBytes,
            dateAddedSec = extracted.dateAddedSec,
            albumArtUri = null,
            isExternalImport = true,
            fingerprint = extracted.fingerprint
        )
        return true
    }

    suspend fun purgeUnavailableTracks(): Int = trackStore.purgeUnavailableTracks()

    suspend fun deleteTrack(trackId: Long) {
        trackStore.deleteTrackById(trackId)
    }
}
