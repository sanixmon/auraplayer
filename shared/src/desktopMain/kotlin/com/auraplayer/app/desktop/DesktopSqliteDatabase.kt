package com.auraplayer.app.desktop

import com.auraplayer.app.data.local.store.PlaylistEntryRecord
import com.auraplayer.app.data.local.store.PlaylistEntryWithTrackRecord
import com.auraplayer.app.data.local.store.PlaylistRecord
import com.auraplayer.app.data.local.store.PlaylistStore
import com.auraplayer.app.data.local.store.PlaylistWithCountRecord
import com.auraplayer.app.data.local.store.TrackRecord
import com.auraplayer.app.data.local.store.TrackStore
import com.auraplayer.app.data.local.store.WatchedFolderRecord
import com.auraplayer.app.data.local.store.WatchedFolderStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.withContext
import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import java.sql.ResultSet
import java.sql.Statement
import java.sql.Types

/**
 * Cross-platform SQLite JDBC database for Windows & Linux implementing the exact same
 * schema, foreign keys, indexes, and transactional Track/Playlist/WatchedFolder semantics
 * as Android Room.
 */
class DesktopSqliteDatabase(
    private val dbFile: File = DesktopPaths.databaseFile()
) : TrackStore, PlaylistStore, WatchedFolderStore {

    private val dbLock = Any()
    private val connection: Connection

    private val tracksVersion = MutableStateFlow(0L)
    private val playlistsVersion = MutableStateFlow(0L)
    private val foldersVersion = MutableStateFlow(0L)

    init {
        dbFile.parentFile?.mkdirs()
        connection = DriverManager.getConnection("jdbc:sqlite:${dbFile.absolutePath}")
        synchronized(dbLock) {
            connection.createStatement().use { stmt ->
                stmt.execute("PRAGMA foreign_keys = ON")
                stmt.execute("PRAGMA journal_mode = WAL")
                stmt.execute("PRAGMA synchronous = NORMAL")

                stmt.execute(
                    """
                    CREATE TABLE IF NOT EXISTS tracks (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        mediaStoreId INTEGER,
                        uri TEXT NOT NULL UNIQUE,
                        title TEXT NOT NULL,
                        artist TEXT NOT NULL,
                        album TEXT NOT NULL,
                        durationMs INTEGER NOT NULL,
                        format TEXT NOT NULL,
                        mimeType TEXT NOT NULL,
                        sizeBytes INTEGER NOT NULL,
                        dateAddedSec INTEGER NOT NULL,
                        albumArtUri TEXT,
                        isExternalImport INTEGER NOT NULL,
                        isAvailable INTEGER NOT NULL DEFAULT 1,
                        fingerprint TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                stmt.execute("CREATE INDEX IF NOT EXISTS idx_tracks_fingerprint ON tracks(fingerprint)")
                stmt.execute("CREATE INDEX IF NOT EXISTS idx_tracks_title ON tracks(title)")
                stmt.execute("CREATE INDEX IF NOT EXISTS idx_tracks_artist ON tracks(artist)")
                stmt.execute("CREATE INDEX IF NOT EXISTS idx_tracks_format ON tracks(format)")
                stmt.execute("CREATE INDEX IF NOT EXISTS idx_tracks_available ON tracks(isAvailable)")

                stmt.execute(
                    """
                    CREATE TABLE IF NOT EXISTS playlists (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        name TEXT NOT NULL,
                        description TEXT NOT NULL DEFAULT '',
                        createdAtMs INTEGER NOT NULL,
                        updatedAtMs INTEGER NOT NULL
                    )
                    """.trimIndent()
                )

                stmt.execute(
                    """
                    CREATE TABLE IF NOT EXISTS playlist_entries (
                        entryId INTEGER PRIMARY KEY AUTOINCREMENT,
                        playlistId INTEGER NOT NULL,
                        trackId INTEGER NOT NULL,
                        position INTEGER NOT NULL,
                        FOREIGN KEY(playlistId) REFERENCES playlists(id) ON DELETE CASCADE,
                        FOREIGN KEY(trackId) REFERENCES tracks(id) ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                stmt.execute("CREATE INDEX IF NOT EXISTS idx_entries_track ON playlist_entries(trackId)")
                stmt.execute("CREATE INDEX IF NOT EXISTS idx_entries_playlist_pos ON playlist_entries(playlistId, position)")

                stmt.execute(
                    """
                    CREATE TABLE IF NOT EXISTS watched_folders (
                        uri TEXT PRIMARY KEY,
                        displayName TEXT NOT NULL,
                        addedAtMs INTEGER NOT NULL,
                        lastScannedAtMs INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }
    }

    fun close() {
        synchronized(dbLock) {
            runCatching { connection.close() }
        }
    }

    private fun bumpTracks() {
        tracksVersion.value = tracksVersion.value + 1L
    }

    private fun bumpPlaylists() {
        playlistsVersion.value = playlistsVersion.value + 1L
    }

    private fun bumpFolders() {
        foldersVersion.value = foldersVersion.value + 1L
    }

    // --- TrackStore ---

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    override fun observeFilteredTracks(
        query: String,
        formatFilter: String?,
        sortBy: String,
        includeUnavailable: Boolean
    ): Flow<List<TrackRecord>> = tracksVersion.mapLatest {
        queryTracks(query, formatFilter, sortBy, includeUnavailable)
    }

    override suspend fun getFilteredAvailableTracks(
        query: String,
        formatFilter: String?,
        sortBy: String
    ): List<TrackRecord> = queryTracks(query, formatFilter, sortBy, includeUnavailable = false)

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    override fun observeAvailableTracks(): Flow<List<TrackRecord>> = tracksVersion.mapLatest {
        withContext(Dispatchers.IO) {
            synchronized(dbLock) {
                val out = mutableListOf<TrackRecord>()
                connection.prepareStatement(
                    "SELECT * FROM tracks WHERE isAvailable = 1 ORDER BY title COLLATE NOCASE ASC"
                ).use { ps ->
                    ps.executeQuery().use { rs ->
                        while (rs.next()) out += rs.toTrackRecord()
                    }
                }
                out
            }
        }
    }

    override suspend fun getAllTracksSnapshot(): List<TrackRecord> = withContext(Dispatchers.IO) {
        synchronized(dbLock) {
            val out = mutableListOf<TrackRecord>()
            connection.prepareStatement("SELECT * FROM tracks").use { ps ->
                ps.executeQuery().use { rs ->
                    while (rs.next()) out += rs.toTrackRecord()
                }
            }
            out
        }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    override fun observeUnavailableCount(): Flow<Int> = tracksVersion.mapLatest {
        withContext(Dispatchers.IO) {
            synchronized(dbLock) {
                connection.prepareStatement("SELECT COUNT(*) FROM tracks WHERE isAvailable = 0").use { ps ->
                    ps.executeQuery().use { rs ->
                        if (rs.next()) rs.getInt(1) else 0
                    }
                }
            }
        }
    }

    override suspend fun getTrackByUri(uri: String): TrackRecord? = withContext(Dispatchers.IO) {
        synchronized(dbLock) {
            connection.prepareStatement("SELECT * FROM tracks WHERE uri = ? LIMIT 1").use { ps ->
                ps.setString(1, uri)
                ps.executeQuery().use { rs ->
                    if (rs.next()) rs.toTrackRecord() else null
                }
            }
        }
    }

    override suspend fun getTrackByFingerprint(fingerprint: String): TrackRecord? =
        withContext(Dispatchers.IO) {
            synchronized(dbLock) {
                connection.prepareStatement("SELECT * FROM tracks WHERE fingerprint = ? LIMIT 1").use { ps ->
                    ps.setString(1, fingerprint)
                    ps.executeQuery().use { rs ->
                        if (rs.next()) rs.toTrackRecord() else null
                    }
                }
            }
        }

    override suspend fun insertSingleIgnore(track: TrackRecord): Long = withContext(Dispatchers.IO) {
        val id = synchronized(dbLock) {
            insertTrackIgnoreLocked(track)
        }
        if (id > 0L) bumpTracks()
        id
    }

    override suspend fun insertIgnore(tracks: List<TrackRecord>): List<Long> =
        withContext(Dispatchers.IO) {
            val ids = synchronized(dbLock) {
                inTransactionLocked {
                    tracks.map { insertTrackIgnoreLocked(it) }
                }
            }
            if (ids.any { it > 0L }) bumpTracks()
            ids
        }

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
    ) = withContext(Dispatchers.IO) {
        synchronized(dbLock) {
            updateAndRelinkLocked(
                id, mediaStoreId, uri, title, artist, album, durationMs,
                format, mimeType, sizeBytes, dateAddedSec, albumArtUri, isExternalImport, fingerprint
            )
        }
        bumpTracks()
        bumpPlaylists()
    }

    override suspend fun markUnavailableByIds(ids: List<Long>) = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext
        synchronized(dbLock) {
            markUnavailableLocked(ids)
        }
        bumpTracks()
        bumpPlaylists()
    }

    override suspend fun purgeUnavailableTracks(): Int = withContext(Dispatchers.IO) {
        val deleted = synchronized(dbLock) {
            connection.prepareStatement("DELETE FROM tracks WHERE isAvailable = 0").use { ps ->
                ps.executeUpdate()
            }
        }
        if (deleted > 0) {
            bumpTracks()
            bumpPlaylists()
        }
        deleted
    }

    override suspend fun deleteTrackById(trackId: Long) = withContext(Dispatchers.IO) {
        synchronized(dbLock) {
            connection.prepareStatement("DELETE FROM tracks WHERE id = ?").use { ps ->
                ps.setLong(1, trackId)
                ps.executeUpdate()
            }
        }
        bumpTracks()
        bumpPlaylists()
    }

    override suspend fun syncScannedTracks(
        scannedTracks: List<TrackRecord>,
        checkedExternalUris: Set<String>
    ) = withContext(Dispatchers.IO) {
        synchronized(dbLock) {
            inTransactionLocked {
                val existingTracks = mutableListOf<TrackRecord>()
                connection.prepareStatement("SELECT * FROM tracks").use { ps ->
                    ps.executeQuery().use { rs ->
                        while (rs.next()) existingTracks += rs.toTrackRecord()
                    }
                }

                val byUri = existingTracks.associateBy { it.uri }.toMutableMap()
                val byFingerprint = existingTracks.groupBy { it.fingerprint }
                val activeIds = mutableSetOf<Long>()
                val relinkedIds = mutableSetOf<Long>()
                val toInsert = mutableListOf<TrackRecord>()

                for (scanned in scannedTracks) {
                    val matchedByUri = byUri[scanned.uri]
                    val matchedUnavailableByFp = if (matchedByUri == null) {
                        byFingerprint[scanned.fingerprint]?.firstOrNull {
                            !it.isAvailable && it.id !in relinkedIds
                        }
                    } else {
                        null
                    }
                    val existing = matchedByUri ?: matchedUnavailableByFp

                    if (existing != null) {
                        activeIds += existing.id
                        relinkedIds += existing.id
                        if (matchedByUri == null && byUri.containsKey(scanned.uri)) {
                            continue
                        }
                        updateAndRelinkLocked(
                            id = existing.id,
                            mediaStoreId = scanned.mediaStoreId,
                            uri = scanned.uri,
                            title = scanned.title,
                            artist = scanned.artist,
                            album = scanned.album,
                            durationMs = scanned.durationMs,
                            format = scanned.format,
                            mimeType = scanned.mimeType,
                            sizeBytes = scanned.sizeBytes,
                            dateAddedSec = scanned.dateAddedSec,
                            albumArtUri = scanned.albumArtUri,
                            isExternalImport = scanned.isExternalImport,
                            fingerprint = scanned.fingerprint
                        )
                        byUri[scanned.uri] = existing.copy(uri = scanned.uri, isAvailable = true)
                    } else {
                        toInsert += scanned
                    }
                }

                for (track in toInsert) {
                    insertTrackIgnoreLocked(track)
                }

                val missingIds = existingTracks
                    .filter { existing ->
                        val wasChecked = !existing.isExternalImport || existing.uri in checkedExternalUris
                        wasChecked && existing.isAvailable && existing.id !in activeIds
                    }
                    .map { it.id }

                missingIds.chunked(500).forEach { chunk ->
                    markUnavailableLocked(chunk)
                }
            }
        }
        bumpTracks()
        bumpPlaylists()
    }

    // --- PlaylistStore ---

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    override fun observePlaylistsWithCount(): Flow<List<PlaylistWithCountRecord>> =
        playlistsVersion.mapLatest {
            withContext(Dispatchers.IO) {
                synchronized(dbLock) {
                    val out = mutableListOf<PlaylistWithCountRecord>()
                    val sql = """
                        SELECT p.id, p.name, p.description, p.createdAtMs, p.updatedAtMs,
                               COUNT(pe.entryId) AS trackCount
                        FROM playlists p
                        LEFT JOIN playlist_entries pe ON p.id = pe.playlistId
                        GROUP BY p.id
                        ORDER BY p.updatedAtMs DESC
                    """.trimIndent()
                    connection.prepareStatement(sql).use { ps ->
                        ps.executeQuery().use { rs ->
                            while (rs.next()) {
                                out += PlaylistWithCountRecord(
                                    id = rs.getLong("id"),
                                    name = rs.getString("name"),
                                    description = rs.getString("description"),
                                    createdAtMs = rs.getLong("createdAtMs"),
                                    updatedAtMs = rs.getLong("updatedAtMs"),
                                    trackCount = rs.getInt("trackCount")
                                )
                            }
                        }
                    }
                    out
                }
            }
        }

    override suspend fun getAllPlaylistsSnapshot(): List<PlaylistRecord> =
        withContext(Dispatchers.IO) {
            synchronized(dbLock) {
                val out = mutableListOf<PlaylistRecord>()
                connection.prepareStatement("SELECT * FROM playlists ORDER BY updatedAtMs DESC").use { ps ->
                    ps.executeQuery().use { rs ->
                        while (rs.next()) out += rs.toPlaylistRecord()
                    }
                }
                out
            }
        }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    override fun observePlaylist(playlistId: Long): Flow<PlaylistRecord?> =
        playlistsVersion.mapLatest {
            withContext(Dispatchers.IO) {
                synchronized(dbLock) {
                    connection.prepareStatement("SELECT * FROM playlists WHERE id = ? LIMIT 1").use { ps ->
                        ps.setLong(1, playlistId)
                        ps.executeQuery().use { rs ->
                            if (rs.next()) rs.toPlaylistRecord() else null
                        }
                    }
                }
            }
        }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    override fun observeEntriesWithTrack(playlistId: Long): Flow<List<PlaylistEntryWithTrackRecord>> =
        playlistsVersion.mapLatest {
            getEntriesWithTrackSnapshot(playlistId)
        }

    override suspend fun getEntriesWithTrackSnapshot(playlistId: Long): List<PlaylistEntryWithTrackRecord> =
        withContext(Dispatchers.IO) {
            synchronized(dbLock) {
                val out = mutableListOf<PlaylistEntryWithTrackRecord>()
                val sql = """
                    SELECT pe.entryId, pe.playlistId, pe.trackId, pe.position,
                           t.id, t.mediaStoreId, t.uri, t.title, t.artist, t.album,
                           t.durationMs, t.format, t.mimeType, t.sizeBytes,
                           t.dateAddedSec, t.albumArtUri, t.isExternalImport,
                           t.isAvailable, t.fingerprint
                    FROM playlist_entries pe
                    INNER JOIN tracks t ON pe.trackId = t.id
                    WHERE pe.playlistId = ?
                    ORDER BY pe.position ASC
                """.trimIndent()
                connection.prepareStatement(sql).use { ps ->
                    ps.setLong(1, playlistId)
                    ps.executeQuery().use { rs ->
                        while (rs.next()) {
                            val entry = PlaylistEntryRecord(
                                entryId = rs.getLong("entryId"),
                                playlistId = rs.getLong("playlistId"),
                                trackId = rs.getLong("trackId"),
                                position = rs.getInt("position")
                            )
                            val track = rs.toTrackRecord()
                            out += PlaylistEntryWithTrackRecord(entry = entry, track = track)
                        }
                    }
                }
                out
            }
        }

    override suspend fun insertPlaylist(playlist: PlaylistRecord): Long =
        withContext(Dispatchers.IO) {
            val id = synchronized(dbLock) {
                val sql = """
                    INSERT INTO playlists(name, description, createdAtMs, updatedAtMs)
                    VALUES(?, ?, ?, ?)
                """.trimIndent()
                connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS).use { ps ->
                    ps.setString(1, playlist.name)
                    ps.setString(2, playlist.description)
                    ps.setLong(3, playlist.createdAtMs)
                    ps.setLong(4, playlist.updatedAtMs)
                    ps.executeUpdate()
                    ps.generatedKeys.use { keys ->
                        if (keys.next()) keys.getLong(1) else -1L
                    }
                }
            }
            bumpPlaylists()
            id
        }

    override suspend fun updatePlaylistDetails(
        playlistId: Long,
        name: String,
        description: String,
        updatedAtMs: Long
    ) = withContext(Dispatchers.IO) {
        synchronized(dbLock) {
            connection.prepareStatement(
                "UPDATE playlists SET name = ?, description = ?, updatedAtMs = ? WHERE id = ?"
            ).use { ps ->
                ps.setString(1, name)
                ps.setString(2, description)
                ps.setLong(3, updatedAtMs)
                ps.setLong(4, playlistId)
                ps.executeUpdate()
            }
        }
        bumpPlaylists()
    }

    override suspend fun touchPlaylist(playlistId: Long, updatedAtMs: Long) =
        withContext(Dispatchers.IO) {
            synchronized(dbLock) {
                touchPlaylistLocked(playlistId, updatedAtMs)
            }
            bumpPlaylists()
        }

    override suspend fun deletePlaylist(playlistId: Long) = withContext(Dispatchers.IO) {
        synchronized(dbLock) {
            connection.prepareStatement("DELETE FROM playlists WHERE id = ?").use { ps ->
                ps.setLong(1, playlistId)
                ps.executeUpdate()
            }
        }
        bumpPlaylists()
    }

    override suspend fun insertEntries(entries: List<PlaylistEntryRecord>) =
        withContext(Dispatchers.IO) {
            if (entries.isEmpty()) return@withContext
            synchronized(dbLock) {
                inTransactionLocked {
                    connection.prepareStatement(
                        "INSERT INTO playlist_entries(playlistId, trackId, position) VALUES(?, ?, ?)"
                    ).use { ps ->
                        for (e in entries) {
                            ps.setLong(1, e.playlistId)
                            ps.setLong(2, e.trackId)
                            ps.setInt(3, e.position)
                            ps.addBatch()
                        }
                        ps.executeBatch()
                    }
                }
            }
            bumpPlaylists()
        }

    override suspend fun removeEntryById(entryId: Long) = withContext(Dispatchers.IO) {
        synchronized(dbLock) {
            connection.prepareStatement("DELETE FROM playlist_entries WHERE entryId = ?").use { ps ->
                ps.setLong(1, entryId)
                ps.executeUpdate()
            }
        }
        bumpPlaylists()
    }

    override suspend fun addTrackAtEnd(playlistId: Long, trackId: Long, nowMs: Long) =
        withContext(Dispatchers.IO) {
            synchronized(dbLock) {
                inTransactionLocked {
                    val maxPos = connection.prepareStatement(
                        "SELECT COALESCE(MAX(position), -1) FROM playlist_entries WHERE playlistId = ?"
                    ).use { ps ->
                        ps.setLong(1, playlistId)
                        ps.executeQuery().use { rs ->
                            if (rs.next()) rs.getInt(1) else -1
                        }
                    }
                    connection.prepareStatement(
                        "INSERT INTO playlist_entries(playlistId, trackId, position) VALUES(?, ?, ?)"
                    ).use { ps ->
                        ps.setLong(1, playlistId)
                        ps.setLong(2, trackId)
                        ps.setInt(3, maxPos + 1)
                        ps.executeUpdate()
                    }
                    touchPlaylistLocked(playlistId, nowMs)
                }
            }
            bumpPlaylists()
        }

    override suspend fun reorderEntries(
        playlistId: Long,
        orderedEntryIds: List<Long>,
        nowMs: Long
    ) = withContext(Dispatchers.IO) {
        synchronized(dbLock) {
            inTransactionLocked {
                connection.prepareStatement(
                    "UPDATE playlist_entries SET position = ? WHERE entryId = ? AND playlistId = ?"
                ).use { ps ->
                    orderedEntryIds.forEachIndexed { idx, entryId ->
                        ps.setInt(1, idx)
                        ps.setLong(2, entryId)
                        ps.setLong(3, playlistId)
                        ps.addBatch()
                    }
                    ps.executeBatch()
                }
                touchPlaylistLocked(playlistId, nowMs)
            }
        }
        bumpPlaylists()
    }

    // --- WatchedFolderStore ---

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    override fun observeAll(): Flow<List<WatchedFolderRecord>> = foldersVersion.mapLatest {
        getAll()
    }

    override suspend fun getAll(): List<WatchedFolderRecord> = withContext(Dispatchers.IO) {
        synchronized(dbLock) {
            val out = mutableListOf<WatchedFolderRecord>()
            connection.prepareStatement("SELECT * FROM watched_folders ORDER BY addedAtMs DESC").use { ps ->
                ps.executeQuery().use { rs ->
                    while (rs.next()) {
                        out += WatchedFolderRecord(
                            uri = rs.getString("uri"),
                            displayName = rs.getString("displayName"),
                            addedAtMs = rs.getLong("addedAtMs"),
                            lastScannedAtMs = rs.getLong("lastScannedAtMs")
                        )
                    }
                }
            }
            out
        }
    }

    override suspend fun upsert(folder: WatchedFolderRecord) = withContext(Dispatchers.IO) {
        synchronized(dbLock) {
            connection.prepareStatement(
                """
                INSERT INTO watched_folders(uri, displayName, addedAtMs, lastScannedAtMs)
                VALUES(?, ?, ?, ?)
                ON CONFLICT(uri) DO UPDATE SET
                    displayName = excluded.displayName,
                    addedAtMs = excluded.addedAtMs,
                    lastScannedAtMs = excluded.lastScannedAtMs
                """.trimIndent()
            ).use { ps ->
                ps.setString(1, folder.uri)
                ps.setString(2, folder.displayName)
                ps.setLong(3, folder.addedAtMs)
                ps.setLong(4, folder.lastScannedAtMs)
                ps.executeUpdate()
            }
        }
        bumpFolders()
    }

    override suspend fun updateLastScanned(uri: String, scannedAtMs: Long) =
        withContext(Dispatchers.IO) {
            synchronized(dbLock) {
                connection.prepareStatement(
                    "UPDATE watched_folders SET lastScannedAtMs = ? WHERE uri = ?"
                ).use { ps ->
                    ps.setLong(1, scannedAtMs)
                    ps.setString(2, uri)
                    ps.executeUpdate()
                }
            }
            bumpFolders()
        }

    override suspend fun deleteByUri(uri: String) = withContext(Dispatchers.IO) {
        synchronized(dbLock) {
            connection.prepareStatement("DELETE FROM watched_folders WHERE uri = ?").use { ps ->
                ps.setString(1, uri)
                ps.executeUpdate()
            }
        }
        bumpFolders()
    }

    // --- Internal helpers ---

    private suspend fun queryTracks(
        query: String,
        formatFilter: String?,
        sortBy: String,
        includeUnavailable: Boolean
    ): List<TrackRecord> = withContext(Dispatchers.IO) {
        val orderByClause = when (sortBy) {
            "ARTIST" -> "artist COLLATE NOCASE ASC, title COLLATE NOCASE ASC"
            "ALBUM" -> "album COLLATE NOCASE ASC, title COLLATE NOCASE ASC"
            "DURATION" -> "durationMs DESC, title COLLATE NOCASE ASC"
            "DATE_ADDED" -> "dateAddedSec DESC, title COLLATE NOCASE ASC"
            else -> "title COLLATE NOCASE ASC"
        }
        val sql = """
            SELECT * FROM tracks
            WHERE (? = 1 OR isAvailable = 1)
              AND (? = '' OR title LIKE '%' || ? || '%' OR artist LIKE '%' || ? || '%' OR album LIKE '%' || ? || '%')
              AND (? IS NULL OR format = ?)
            ORDER BY $orderByClause
        """.trimIndent()

        synchronized(dbLock) {
            val out = mutableListOf<TrackRecord>()
            connection.prepareStatement(sql).use { ps ->
                ps.setInt(1, if (includeUnavailable) 1 else 0)
                ps.setString(2, query)
                ps.setString(3, query)
                ps.setString(4, query)
                ps.setString(5, query)
                if (formatFilter == null) {
                    ps.setNull(6, Types.VARCHAR)
                    ps.setNull(7, Types.VARCHAR)
                } else {
                    ps.setString(6, formatFilter)
                    ps.setString(7, formatFilter)
                }
                ps.executeQuery().use { rs ->
                    while (rs.next()) out += rs.toTrackRecord()
                }
            }
            out
        }
    }

    private fun insertTrackIgnoreLocked(track: TrackRecord): Long {
        val sql = """
            INSERT OR IGNORE INTO tracks(
                mediaStoreId, uri, title, artist, album, durationMs,
                format, mimeType, sizeBytes, dateAddedSec, albumArtUri,
                isExternalImport, isAvailable, fingerprint
            ) VALUES(?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
        """.trimIndent()
        return connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS).use { ps ->
            if (track.mediaStoreId != null) ps.setLong(1, track.mediaStoreId) else ps.setNull(1, Types.BIGINT)
            ps.setString(2, track.uri)
            ps.setString(3, track.title)
            ps.setString(4, track.artist)
            ps.setString(5, track.album)
            ps.setLong(6, track.durationMs)
            ps.setString(7, track.format)
            ps.setString(8, track.mimeType)
            ps.setLong(9, track.sizeBytes)
            ps.setLong(10, track.dateAddedSec)
            if (track.albumArtUri != null) ps.setString(11, track.albumArtUri) else ps.setNull(11, Types.VARCHAR)
            ps.setInt(12, if (track.isExternalImport) 1 else 0)
            ps.setInt(13, if (track.isAvailable) 1 else 0)
            ps.setString(14, track.fingerprint)
            val rows = ps.executeUpdate()
            if (rows <= 0) {
                -1L
            } else {
                ps.generatedKeys.use { keys ->
                    if (keys.next()) keys.getLong(1) else -1L
                }
            }
        }
    }

    private fun updateAndRelinkLocked(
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
        val sql = """
            UPDATE tracks
            SET mediaStoreId = ?, uri = ?, title = ?, artist = ?, album = ?,
                durationMs = ?, format = ?, mimeType = ?, sizeBytes = ?,
                dateAddedSec = ?, albumArtUri = ?, isExternalImport = ?,
                isAvailable = 1, fingerprint = ?
            WHERE id = ?
        """.trimIndent()
        connection.prepareStatement(sql).use { ps ->
            if (mediaStoreId != null) ps.setLong(1, mediaStoreId) else ps.setNull(1, Types.BIGINT)
            ps.setString(2, uri)
            ps.setString(3, title)
            ps.setString(4, artist)
            ps.setString(5, album)
            ps.setLong(6, durationMs)
            ps.setString(7, format)
            ps.setString(8, mimeType)
            ps.setLong(9, sizeBytes)
            ps.setLong(10, dateAddedSec)
            if (albumArtUri != null) ps.setString(11, albumArtUri) else ps.setNull(11, Types.VARCHAR)
            ps.setInt(12, if (isExternalImport) 1 else 0)
            ps.setString(13, fingerprint)
            ps.setLong(14, id)
            ps.executeUpdate()
        }
    }

    private fun markUnavailableLocked(ids: List<Long>) {
        if (ids.isEmpty()) return
        val placeholders = ids.joinToString(",") { "?" }
        connection.prepareStatement("UPDATE tracks SET isAvailable = 0 WHERE id IN ($placeholders)").use { ps ->
            ids.forEachIndexed { i, id -> ps.setLong(i + 1, id) }
            ps.executeUpdate()
        }
    }

    private fun touchPlaylistLocked(playlistId: Long, updatedAtMs: Long) {
        connection.prepareStatement("UPDATE playlists SET updatedAtMs = ? WHERE id = ?").use { ps ->
            ps.setLong(1, updatedAtMs)
            ps.setLong(2, playlistId)
            ps.executeUpdate()
        }
    }

    private fun <T> inTransactionLocked(block: () -> T): T {
        val prevAutoCommit = connection.autoCommit
        connection.autoCommit = false
        return try {
            val result = block()
            connection.commit()
            result
        } catch (t: Throwable) {
            runCatching { connection.rollback() }
            throw t
        } finally {
            connection.autoCommit = prevAutoCommit
        }
    }

    private fun ResultSet.toTrackRecord(): TrackRecord {
        val rawMediaStoreId = getLong("mediaStoreId")
        val mediaStoreId = if (wasNull()) null else rawMediaStoreId
        return TrackRecord(
            id = getLong("id"),
            mediaStoreId = mediaStoreId,
            uri = getString("uri"),
            title = getString("title"),
            artist = getString("artist"),
            album = getString("album"),
            durationMs = getLong("durationMs"),
            format = getString("format"),
            mimeType = getString("mimeType"),
            sizeBytes = getLong("sizeBytes"),
            dateAddedSec = getLong("dateAddedSec"),
            albumArtUri = getString("albumArtUri"),
            isExternalImport = getInt("isExternalImport") != 0,
            isAvailable = getInt("isAvailable") != 0,
            fingerprint = getString("fingerprint")
        )
    }

    private fun ResultSet.toPlaylistRecord(): PlaylistRecord = PlaylistRecord(
        id = getLong("id"),
        name = getString("name"),
        description = getString("description"),
        createdAtMs = getLong("createdAtMs"),
        updatedAtMs = getLong("updatedAtMs")
    )
}
