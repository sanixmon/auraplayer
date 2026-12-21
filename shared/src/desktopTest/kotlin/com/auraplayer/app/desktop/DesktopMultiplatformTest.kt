package com.auraplayer.app.desktop

import com.auraplayer.app.data.local.store.TrackRecord
import com.auraplayer.app.data.model.AudioFormat
import com.auraplayer.app.data.model.TrackFingerprint
import com.auraplayer.app.data.repository.LibrarySortOrder
import com.auraplayer.app.data.repository.MusicRepository
import com.auraplayer.app.data.repository.PlaylistRepository
import com.auraplayer.app.playback.AudioSpectrumAnalyzer
import com.auraplayer.app.playback.VisualizerBus
import com.auraplayer.app.platform.PlatformColorMath
import com.auraplayer.app.platform.RgbaImagePixels
import com.auraplayer.app.ui.theme.extractAccentColorsFromPixels
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import kotlin.math.PI
import kotlin.math.sin

class DesktopMultiplatformTest {

    private lateinit var tempDir: File
    private lateinit var db: DesktopSqliteDatabase

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("aura-desktop-test").toFile()
        db = DesktopSqliteDatabase(File(tempDir, "test_aura.db"))
    }

    @After
    fun tearDown() {
        db.close()
        tempDir.deleteRecursively()
    }

    @Test
    fun `DesktopSqliteDatabase syncs, marks unavailable, relinks by fingerprint, and preserves playlists`() = runTest {
        val playlistRepo = PlaylistRepository(db)
        val playlistId = playlistRepo.createPlaylist("Desktop Mix", "Lossless")

        val fp = TrackFingerprint.compute("aurora.flac", 210_000L, 24_000_000L)
        val initialTrack = TrackRecord(
            mediaStoreId = null,
            uri = "file:///music/aurora.flac",
            title = "Aurora",
            artist = "Nova",
            album = "Skyline",
            durationMs = 210_000L,
            format = AudioFormat.FLAC.name,
            mimeType = "audio/flac",
            sizeBytes = 24_000_000L,
            dateAddedSec = 1000L,
            albumArtUri = null,
            isExternalImport = false,
            isAvailable = true,
            fingerprint = fp
        )

        db.syncScannedTracks(listOf(initialTrack), emptySet())
        val inserted = db.getTrackByUri("file:///music/aurora.flac")
        assertNotNull(inserted)

        playlistRepo.addTrackToPlaylist(playlistId, inserted!!.id)
        playlistRepo.addTrackToPlaylist(playlistId, inserted.id) // duplicate slot allowed

        // File disappears on next scan -> marked unavailable, playlist entries survive
        db.syncScannedTracks(emptyList(), emptySet())
        val missing = db.getTrackByFingerprint(fp)
        assertNotNull(missing)
        assertFalse(missing!!.isAvailable)
        val withEntries = playlistRepo.observePlaylistWithEntries(playlistId).first()
        assertEquals(2, withEntries?.entries?.size)

        // File reappears at a moved location -> relinked automatically by fingerprint
        val movedTrack = initialTrack.copy(uri = "file:///moved/aurora.flac")
        db.syncScannedTracks(listOf(movedTrack), emptySet())
        val relinked = db.getTrackByFingerprint(fp)
        assertNotNull(relinked)
        assertTrue(relinked!!.isAvailable)
        assertEquals("file:///moved/aurora.flac", relinked.uri)
        assertEquals(inserted.id, relinked.id)
    }

    @Test
    fun `DesktopAudioScanner discovers audio files in watched folders and deduplicates via MusicRepository`() = runTest {
        val musicDir = File(tempDir, "Music").apply { mkdirs() }
        val watchedDir = File(tempDir, "Extra").apply { mkdirs() }

        val wavBytes = createMinimalSilentWav(durationFrames = 4410)
        File(musicDir, "track_one.wav").writeBytes(wavBytes)
        File(watchedDir, "track_two.flac").writeBytes(ByteArray(1024) { 1 })
        File(watchedDir, "notes.txt").writeText("not audio")

        val scanner = DesktopAudioScanner(defaultMusicDirProvider = { musicDir })
        val repo = MusicRepository(
            trackStore = db,
            watchedFolderStore = db,
            scanner = scanner
        )

        assertTrue(repo.addWatchedFolder(watchedDir.absolutePath))
        val tracks = repo.getPlayableTracks("", null, LibrarySortOrder.TITLE)
        assertEquals(2, tracks.size)
        assertEquals(setOf("track_one", "track_two"), tracks.map { it.title }.toSet())
    }

    @Test
    fun `DesktopPaths round-trips file URIs with single slash, spaces, and special characters`() {
        val nested = File(tempDir, "Arctic Monkeys/2013 - AM").apply { mkdirs() }
        val trackFile = File(nested, "09 - Why'd You Only Call Me (Live & Unplugged).mp3").apply {
            writeBytes(ByteArray(32) { 7 })
        }

        val canonicalUri = DesktopPaths.fileToCanonicalUri(trackFile)
        assertTrue("Expected file: URI, got $canonicalUri", canonicalUri.startsWith("file:"))

        val resolved = DesktopPaths.uriOrPathToFile(canonicalUri)
        assertNotNull(resolved)
        assertTrue("Resolved file must exist: ${resolved?.absolutePath}", resolved!!.isFile)
        assertEquals(trackFile.canonicalFile, resolved.canonicalFile)

        // Also verify triple-slash file:/// URI and raw absolute path
        val tripleSlash = canonicalUri.replaceFirst("file:/", "file:///")
        assertEquals(trackFile.canonicalFile, DesktopPaths.uriOrPathToFile(tripleSlash)?.canonicalFile)
        assertEquals(trackFile.canonicalFile, DesktopPaths.uriOrPathToFile(trackFile.absolutePath)?.canonicalFile)

        // Verify percent-encoded spaces & apostrophes resolve cleanly on single-slash file:/ URIs
        val linuxStyleUri = "file:/home/user/Arctic%20Monkeys/09%20-%20Why'd%20You%20Call.mp3"
        val parsedLinux = DesktopPaths.uriOrPathToFile(linuxStyleUri)
        assertNotNull(parsedLinux)
        assertTrue(parsedLinux!!.path.endsWith("Why'd You Call.mp3"))
    }

    @Test
    fun `AudioSpectrumAnalyzer and VisualizerBus work identically on Desktop JVM`() {
        val analyzer = AudioSpectrumAnalyzer(bassFftSize = 4096, detailFftSize = 1024)
        val bus = VisualizerBus()
        val samples = FloatArray(4096) { i ->
            (0.6 * sin(2.0 * PI * 120.0 * i / 44100.0)).toFloat()
        }

        val frame = analyzer.analyze(
            monoSamples = samples,
            sampleCount = samples.size,
            bandCount = 48,
            sampleRateHz = 44100,
            timestampMs = 5000L
        )
        bus.publish(frame)

        val outBands = FloatArray(48)
        val outWave = FloatArray(64)
        val outScalars = FloatArray(VisualizerBus.SCALAR_COUNT)
        assertTrue(
            bus.sampleInterpolatedInto(
                delayMs = 0,
                outBands = outBands,
                outWave = outWave,
                outScalars = outScalars,
                nowElapsedMs = 5000L
            )
        )
        assertTrue(outScalars[VisualizerBus.SCALAR_BASS] > 0.1f)
    }

    @Test
    fun `PlatformColorMath and pure-Kotlin accent extractor produce vibrant colors on Desktop`() {
        val hsv = FloatArray(3)
        PlatformColorMath.rgbToHsv(0, 229, 255, hsv)
        val roundTrip = PlatformColorMath.hsvToArgb(hsv[0], hsv[1], hsv[2])
        assertEquals(0xFF00E5FF.toInt(), roundTrip)

        val cyan = 0xFF00E5FF.toInt()
        val violet = 0xFFA855F7.toInt()
        val pixels = IntArray(64 * 64) { idx -> if (idx % 2 == 0) cyan else violet }
        val accent = extractAccentColorsFromPixels(RgbaImagePixels(64, 64, pixels))
        assertNotNull(accent)
    }

    @Test
    fun `DesktopPlaybackController updates volume and mute state cleanly`() {
        val bus = VisualizerBus()
        val controller = DesktopPlaybackController(bus)
        try {
            controller.setVolume(0.45f)
            assertEquals(0.45f, controller.state.value.volume, 0.001f)
            assertFalse(controller.state.value.isMuted)

            controller.toggleMute()
            assertTrue(controller.state.value.isMuted)

            controller.setVolume(0.8f)
            assertFalse(controller.state.value.isMuted)
            assertEquals(0.8f, controller.state.value.volume, 0.001f)
        } finally {
            controller.release()
        }
    }

    private fun createMinimalSilentWav(durationFrames: Int): ByteArray {
        val dataSize = durationFrames * 2
        val totalSize = 36 + dataSize
        val out = ByteArray(44 + dataSize)
        fun putStr(off: Int, s: String) = s.forEachIndexed { i, c -> out[off + i] = c.code.toByte() }
        fun putIntLE(off: Int, v: Int) {
            out[off] = (v and 0xFF).toByte()
            out[off + 1] = ((v ushr 8) and 0xFF).toByte()
            out[off + 2] = ((v ushr 16) and 0xFF).toByte()
            out[off + 3] = ((v ushr 24) and 0xFF).toByte()
        }
        fun putShortLE(off: Int, v: Int) {
            out[off] = (v and 0xFF).toByte()
            out[off + 1] = ((v ushr 8) and 0xFF).toByte()
        }
        putStr(0, "RIFF")
        putIntLE(4, totalSize)
        putStr(8, "WAVE")
        putStr(12, "fmt ")
        putIntLE(16, 16)
        putShortLE(20, 1) // PCM
        putShortLE(22, 1) // Mono
        putIntLE(24, 44100)
        putIntLE(28, 44100 * 2)
        putShortLE(32, 2)
        putShortLE(34, 16)
        putStr(36, "data")
        putIntLE(40, dataSize)
        return out
    }
}
