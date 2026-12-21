package com.auraplayer.app.desktop

import com.auraplayer.app.data.model.Track
import com.auraplayer.app.playback.AudioSpectrumAnalyzer
import com.auraplayer.app.playback.PlaybackController
import com.auraplayer.app.playback.PlaybackUiState
import com.auraplayer.app.playback.RepeatMode
import com.auraplayer.app.playback.VisualizerBus
import com.auraplayer.app.platform.elapsedRealtimeMs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.DataLine
import javax.sound.sampled.SourceDataLine
import kotlin.math.max
import kotlin.math.min

/**
 * Cross-platform Desktop (Windows & Linux) audio playback engine with real-time in-process PCM
 * spectrum + beat-onset tapping for the Avee visualizer.
 *
 * - Decodes all 21 audio formats via FFmpeg PCM pipe (`s16le`, 44.1 kHz, stereo) into
 *   `javax.sound.sampled.SourceDataLine` (WASAPI/DirectSound on Windows, PipeWire/PulseAudio/ALSA on Linux).
 * - Falls back to JDK `AudioSystem` for WAV/AIFF/AU when `ffmpeg` is not installed.
 * - Feeds every PCM chunk into a 4096-sample ring buffer analyzed off-thread by [AudioSpectrumAnalyzer]
 *   and published to [VisualizerBus] with sample-accurate playout timestamps.
 */
class DesktopPlaybackController(
    private val visualizerBus: VisualizerBus
) : PlaybackController {

    private val _state = MutableStateFlow(PlaybackUiState(isConnected = true))
    override val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    private val analyzer = AudioSpectrumAnalyzer(bassFftSize = FFT_SIZE, detailFftSize = DETAIL_FFT_SIZE)
    private val ringBuffer = FloatArray(FFT_SIZE)
    private val workerSamples = FloatArray(FFT_SIZE)
    private val hopQueueSamples = Array(HOP_QUEUE_CAPACITY) { FloatArray(FFT_SIZE) }
    private val hopQueueCount = IntArray(HOP_QUEUE_CAPACITY)
    private val hopQueueTimestampMs = LongArray(HOP_QUEUE_CAPACITY)
    private val handoffLock = Any()
    private val workerScheduled = AtomicBoolean(false)

    private var ringWritePos = 0
    private var samplesFilled = 0
    private var samplesSinceLastHop = 0
    private var streamTotalSamples = 0L
    private var streamAnchorElapsedMs = 0L
    private var streamAnchored = false
    private var hopQueueHead = 0
    private var hopQueueTail = 0
    private var hopQueueSize = 0

    private val fftExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "aura-desktop-fft").apply { isDaemon = true }
    }

    private val playbackLock = Any()
    private val sessionGen = AtomicLong(0L)
    private val paused = AtomicBoolean(false)
    private val released = AtomicBoolean(false)

    @Volatile
    private var activeProcess: Process? = null

    @Volatile
    private var activeLine: SourceDataLine? = null

    @Volatile
    private var activeThread: Thread? = null

    @Volatile
    private var outputGain: Float = 1.0f

    @Volatile
    private var muted: Boolean = false

    private var shuffledOrder: List<Int> = emptyList()

    override fun playTracks(tracks: List<Track>, startIndex: Int) {
        if (tracks.isEmpty() || released.get()) return
        val clampedStart = startIndex.coerceIn(0, tracks.lastIndex)
        val indexedAvailable = tracks.mapIndexedNotNull { originalIdx, track ->
            if (track.isAvailable) originalIdx to track else null
        }
        if (indexedAvailable.isEmpty()) return

        val resolvedIndex = indexedAvailable
            .indexOfFirst { (originalIdx, _) -> originalIdx >= clampedStart }
            .let { if (it >= 0) it else 0 }
        val availableTracks = indexedAvailable.map { it.second }

        synchronized(playbackLock) {
            shuffledOrder = buildShuffledOrder(availableTracks.size, resolvedIndex)
        }

        _state.update {
            it.copy(
                queue = availableTracks,
                currentIndex = resolvedIndex,
                currentTrack = availableTracks[resolvedIndex],
                positionMs = 0L,
                durationMs = availableTracks[resolvedIndex].durationMs,
                playbackNotice = null
            )
        }
        startTrackAt(index = resolvedIndex, startPositionMs = 0L, autoPlay = true)
    }

    override fun togglePlayPause() {
        val current = _state.value
        val track = current.currentTrack ?: return
        if (current.isPlaying) {
            paused.set(true)
            activeLine?.stop()
            visualizerBus.clear()
            _state.update { it.copy(isPlaying = false) }
        } else {
            val line = activeLine
            if (line != null && line.isOpen && activeThread?.isAlive == true) {
                paused.set(false)
                line.start()
                _state.update { it.copy(isPlaying = true) }
            } else {
                startTrackAt(
                    index = current.currentIndex.coerceAtLeast(0),
                    startPositionMs = current.positionMs.coerceIn(0L, max(0L, track.durationMs)),
                    autoPlay = true
                )
            }
        }
    }

    override fun skipToNext() {
        val nextIdx = resolveNextIndex(manual = true) ?: return
        startTrackAt(index = nextIdx, startPositionMs = 0L, autoPlay = true)
    }

    override fun skipToPrevious() {
        val current = _state.value
        if (current.currentTrack == null) return
        if (current.positionMs > 3_000L) {
            seekTo(0L)
            return
        }
        val prevIdx = resolvePreviousIndex() ?: run {
            seekTo(0L)
            return
        }
        startTrackAt(index = prevIdx, startPositionMs = 0L, autoPlay = true)
    }

    override fun seekTo(positionMs: Long) {
        val current = _state.value
        val track = current.currentTrack ?: return
        val clamped = positionMs.coerceIn(0L, max(track.durationMs, current.durationMs).coerceAtLeast(0L))
        _state.update { it.copy(positionMs = clamped) }
        startTrackAt(
            index = current.currentIndex.coerceAtLeast(0),
            startPositionMs = clamped,
            autoPlay = current.isPlaying
        )
    }

    override fun skipToQueueIndex(index: Int) {
        val queue = _state.value.queue
        if (index !in queue.indices) return
        startTrackAt(index = index, startPositionMs = 0L, autoPlay = true)
    }

    override fun toggleShuffle() {
        val newShuffle = !_state.value.shuffleEnabled
        synchronized(playbackLock) {
            shuffledOrder = buildShuffledOrder(
                _state.value.queue.size,
                _state.value.currentIndex.coerceAtLeast(0)
            )
        }
        _state.update { it.copy(shuffleEnabled = newShuffle) }
    }

    override fun cycleRepeatMode() {
        _state.update {
            val next = when (it.repeatMode) {
                RepeatMode.OFF -> RepeatMode.ALL
                RepeatMode.ALL -> RepeatMode.ONE
                RepeatMode.ONE -> RepeatMode.OFF
            }
            it.copy(repeatMode = next)
        }
    }

    override fun setVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        outputGain = clamped
        if (clamped > 0f && muted) {
            muted = false
        }
        _state.update { it.copy(volume = clamped, isMuted = muted || clamped <= 0.001f) }
    }

    override fun toggleMute() {
        muted = !muted
        _state.update { it.copy(isMuted = muted) }
    }

    override fun release() {
        if (!released.compareAndSet(false, true)) return
        stopCurrentPipeline()
        visualizerBus.clear()
        fftExecutor.shutdownNow()
    }

    private fun startTrackAt(index: Int, startPositionMs: Long, autoPlay: Boolean) {
        val queue = _state.value.queue
        val track = queue.getOrNull(index) ?: return

        val gen = sessionGen.incrementAndGet()
        stopCurrentPipeline()
        resetTapBuffers()

        paused.set(!autoPlay)
        _state.update {
            it.copy(
                currentIndex = index,
                currentTrack = track,
                positionMs = startPositionMs,
                durationMs = track.durationMs,
                isPlaying = autoPlay,
                playbackNotice = null
            )
        }

        val worker = Thread(
            { runPlaybackSession(gen = gen, track = track, startPositionMs = startPositionMs, autoPlay = autoPlay) },
            "aura-desktop-audio-$gen"
        ).apply { isDaemon = true }
        activeThread = worker
        worker.start()
    }

    private fun runPlaybackSession(
        gen: Long,
        track: Track,
        startPositionMs: Long,
        autoPlay: Boolean
    ) {
        val file = DesktopPaths.uriOrPathToFile(track.uri)
        if (file == null || !file.isFile || !file.canRead()) {
            if (sessionGen.get() == gen) {
                _state.update {
                    it.copy(
                        isPlaying = false,
                        playbackNotice = "Audio file not found: ${track.title}"
                    )
                }
            }
            return
        }

        val pcmSource = openPcmStream(file, startPositionMs)
        if (pcmSource == null) {
            if (sessionGen.get() == gen) {
                val msg = if (DesktopFfmpegLocator.findFfmpeg() == null) {
                    "Install FFmpeg to play ${track.format.displayName} files on ${DesktopPaths.currentOs.displayName} (WAV works without FFmpeg)."
                } else {
                    "Unable to decode ${track.title}"
                }
                _state.update { it.copy(isPlaying = false, playbackNotice = msg) }
            }
            return
        }

        val audioFormat = AudioFormat(
            AudioFormat.Encoding.PCM_SIGNED,
            SAMPLE_RATE.toFloat(),
            16,
            CHANNELS,
            FRAME_BYTES,
            SAMPLE_RATE.toFloat(),
            false
        )

        var line: SourceDataLine? = null
        var reachedNaturalEof = false

        try {
            val openedLine = openOutputLine(audioFormat).apply {
                open(audioFormat, LINE_BUFFER_BYTES)
                if (autoPlay) start()
            }
            line = openedLine
            activeLine = openedLine
            activeProcess = pcmSource.process

            val buffer = ByteArray(READ_CHUNK_BYTES)
            var playedFrames = 0L
            var lastUiUpdateMs = 0L

            pcmSource.stream.use { input ->
                while (sessionGen.get() == gen && !released.get()) {
                    if (paused.get()) {
                        Thread.sleep(25L)
                        continue
                    }

                    val bytesRead = readFullyUpTo(input, buffer)
                    if (bytesRead <= 0) {
                        reachedNaturalEof = true
                        break
                    }
                    val alignedBytes = bytesRead - (bytesRead % FRAME_BYTES)
                    if (alignedBytes <= 0) continue

                    val nowElapsed = elapsedRealtimeMs()
                    tapPcm16Stereo(buffer, alignedBytes, nowElapsed)

                    val effectiveGain = if (muted) 0f else outputGain * outputGain
                    if (effectiveGain < 0.999f) {
                        applyPcm16GainInPlace(buffer, alignedBytes, effectiveGain)
                    }

                    var written = 0
                    while (written < alignedBytes && sessionGen.get() == gen && !released.get()) {
                        if (paused.get()) {
                            Thread.sleep(25L)
                            continue
                        }
                        val n = openedLine.write(buffer, written, alignedBytes - written)
                        if (n <= 0) break
                        written += n
                    }

                    playedFrames += (written / FRAME_BYTES).toLong()
                    val now = elapsedRealtimeMs()
                    if (now - lastUiUpdateMs >= 150L && sessionGen.get() == gen) {
                        lastUiUpdateMs = now
                        val posMs = startPositionMs + (playedFrames * 1000L) / SAMPLE_RATE
                        _state.update { st ->
                            st.copy(
                                positionMs = posMs,
                                durationMs = max(st.durationMs, posMs)
                            )
                        }
                    }
                }
            }

            if (reachedNaturalEof && sessionGen.get() == gen && !released.get()) {
                openedLine.drain()
                val totalPosMs = startPositionMs + (playedFrames * 1000L) / SAMPLE_RATE
                _state.update { st ->
                    st.copy(positionMs = totalPosMs, durationMs = max(st.durationMs, totalPosMs))
                }
                handleTrackCompleted(gen)
            }
        } catch (_: InterruptedException) {
            // Expected when seeking or switching tracks
        } catch (e: Exception) {
            if (sessionGen.get() == gen && !released.get()) {
                _state.update {
                    it.copy(
                        isPlaying = false,
                        playbackNotice = "Audio output error: ${e.message ?: "Check audio device"}"
                    )
                }
            }
        } finally {
            runCatching { line?.stop() }
            runCatching { line?.flush() }
            runCatching { line?.close() }
            if (activeLine === line) activeLine = null
            pcmSource.process?.let { proc ->
                runCatching { proc.destroyForcibly() }
                if (activeProcess === proc) activeProcess = null
            }
        }
    }

    private fun applyPcm16GainInPlace(pcm: ByteArray, lengthBytes: Int, gain: Float) {
        if (gain <= 0.0001f) {
            pcm.fill(0, 0, lengthBytes)
            return
        }
        var i = 0
        while (i + 1 < lengthBytes) {
            val lo = pcm[i].toInt() and 0xFF
            val hi = pcm[i + 1].toInt()
            val sample = ((hi shl 8) or lo).toShort().toInt()
            val scaled = (sample * gain).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            pcm[i] = (scaled and 0xFF).toByte()
            pcm[i + 1] = ((scaled ushr 8) and 0xFF).toByte()
            i += 2
        }
    }

    private fun openOutputLine(audioFormat: AudioFormat): SourceDataLine {
        val direct = runCatching { AudioSystem.getSourceDataLine(audioFormat) }.getOrNull()
        if (direct != null) return direct

        val info = DataLine.Info(SourceDataLine::class.java, audioFormat)
        for (mixerInfo in AudioSystem.getMixerInfo()) {
            val mixer = runCatching { AudioSystem.getMixer(mixerInfo) }.getOrNull() ?: continue
            if (mixer.isLineSupported(info)) {
                val candidate = runCatching { mixer.getLine(info) as? SourceDataLine }.getOrNull()
                if (candidate != null) return candidate
            }
        }
        return AudioSystem.getLine(info) as SourceDataLine
    }

    private fun handleTrackCompleted(gen: Long) {
        if (sessionGen.get() != gen || released.get()) return
        val nextIdx = resolveNextIndex(manual = false)
        if (nextIdx != null) {
            startTrackAt(index = nextIdx, startPositionMs = 0L, autoPlay = true)
        } else {
            visualizerBus.clear()
            _state.update { it.copy(isPlaying = false, positionMs = 0L) }
        }
    }

    private fun resolveNextIndex(manual: Boolean): Int? {
        val st = _state.value
        val size = st.queue.size
        if (size == 0) return null
        val cur = st.currentIndex.coerceIn(0, size - 1)

        if (!manual && st.repeatMode == RepeatMode.ONE) {
            return cur
        }

        if (st.shuffleEnabled) {
            val order = synchronized(playbackLock) {
                if (shuffledOrder.size != size) {
                    shuffledOrder = buildShuffledOrder(size, cur)
                }
                shuffledOrder
            }
            val pos = order.indexOf(cur).coerceAtLeast(0)
            return when {
                pos + 1 < order.size -> order[pos + 1]
                st.repeatMode == RepeatMode.ALL -> order.firstOrNull()
                else -> null
            }
        }

        return when {
            cur + 1 < size -> cur + 1
            st.repeatMode == RepeatMode.ALL -> 0
            else -> null
        }
    }

    private fun resolvePreviousIndex(): Int? {
        val st = _state.value
        val size = st.queue.size
        if (size == 0) return null
        val cur = st.currentIndex.coerceIn(0, size - 1)

        if (st.shuffleEnabled) {
            val order = synchronized(playbackLock) { shuffledOrder }
            val pos = order.indexOf(cur)
            if (pos > 0) return order[pos - 1]
            if (st.repeatMode == RepeatMode.ALL && order.isNotEmpty()) return order.last()
            return null
        }

        return when {
            cur > 0 -> cur - 1
            st.repeatMode == RepeatMode.ALL -> size - 1
            else -> null
        }
    }

    private fun buildShuffledOrder(size: Int, startIndex: Int): List<Int> {
        if (size <= 0) return emptyList()
        val rest = (0 until size).filter { it != startIndex }.shuffled()
        return listOf(startIndex.coerceIn(0, size - 1)) + rest
    }

    private data class PcmSource(
        val stream: InputStream,
        val process: Process?
    )

    private fun openPcmStream(file: File, startPositionMs: Long): PcmSource? {
        val ffmpeg = DesktopFfmpegLocator.findFfmpeg()
        if (ffmpeg != null) {
            val cmd = buildList {
                add(ffmpeg)
                add("-hide_banner")
                add("-loglevel")
                add("error")
                if (startPositionMs > 0L) {
                    add("-ss")
                    add(String.format(Locale.US, "%.3f", startPositionMs / 1000.0))
                }
                add("-i")
                add(file.absolutePath)
                add("-vn")
                add("-sn")
                add("-dn")
                add("-ac")
                add(CHANNELS.toString())
                add("-ar")
                add(SAMPLE_RATE.toString())
                add("-f")
                add("s16le")
                add("pipe:1")
            }
            val proc = runCatching {
                ProcessBuilder(cmd)
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start()
            }.getOrNull()
            if (proc != null) {
                return PcmSource(
                    stream = BufferedInputStream(proc.inputStream, READ_CHUNK_BYTES * 2),
                    process = proc
                )
            }
        }

        // Fallback: Java Sound AudioSystem (WAV / AIFF / AU)
        return runCatching {
            val rawStream = AudioSystem.getAudioInputStream(file)
            val targetFormat = AudioFormat(
                AudioFormat.Encoding.PCM_SIGNED,
                SAMPLE_RATE.toFloat(),
                16,
                CHANNELS,
                FRAME_BYTES,
                SAMPLE_RATE.toFloat(),
                false
            )
            val converted = AudioSystem.getAudioInputStream(targetFormat, rawStream)
            if (startPositionMs > 0L) {
                val skipBytes = ((startPositionMs * SAMPLE_RATE) / 1000L) * FRAME_BYTES
                var remaining = skipBytes
                while (remaining > 0L) {
                    val skipped = converted.skip(remaining)
                    if (skipped <= 0L) break
                    remaining -= skipped
                }
            }
            PcmSource(stream = converted, process = null)
        }.getOrNull()
    }

    private fun readFullyUpTo(input: InputStream, buf: ByteArray): Int {
        var total = 0
        while (total < buf.size) {
            val n = input.read(buf, total, buf.size - total)
            if (n < 0) return if (total > 0) total else -1
            if (n == 0) break
            total += n
        }
        return total
    }

    private fun stopCurrentPipeline() {
        activeLine?.let { line ->
            runCatching { line.stop() }
            runCatching { line.flush() }
            runCatching { line.close() }
        }
        activeLine = null
        activeProcess?.let { proc ->
            runCatching { proc.destroyForcibly() }
        }
        activeProcess = null
        activeThread?.interrupt()
        activeThread = null
    }

    // --- Real-time PCM Tap -> AudioSpectrumAnalyzer -> VisualizerBus ---

    private fun resetTapBuffers() {
        synchronized(handoffLock) {
            ringWritePos = 0
            samplesFilled = 0
            samplesSinceLastHop = 0
            streamTotalSamples = 0L
            streamAnchorElapsedMs = 0L
            streamAnchored = false
            hopQueueHead = 0
            hopQueueTail = 0
            hopQueueSize = 0
        }
        visualizerBus.clear()
        if (!fftExecutor.isShutdown) {
            fftExecutor.execute { analyzer.reset() }
        }
    }

    private fun tapPcm16Stereo(pcm: ByteArray, lengthBytes: Int, nowElapsedMs: Long) {
        val hopSamples = (SAMPLE_RATE / TARGET_FPS).coerceAtLeast(MIN_HOP_SAMPLES)
        if (!streamAnchored) {
            streamAnchored = true
            streamTotalSamples = 0L
            streamAnchorElapsedMs = nowElapsedMs + DESKTOP_OUTPUT_LATENCY_MS
        }

        var enqueuedAny = false
        var idx = 0
        while (idx + 3 < lengthBytes) {
            val lLo = pcm[idx].toInt() and 0xFF
            val lHi = pcm[idx + 1].toInt()
            val left = ((lHi shl 8) or lLo).toShort() / 32768f

            val rLo = pcm[idx + 2].toInt() and 0xFF
            val rHi = pcm[idx + 3].toInt()
            val right = ((rHi shl 8) or rLo).toShort() / 32768f

            val mono = ((left + right) * 0.5f).coerceIn(-1f, 1f)
            if (pushSampleAndCheckHop(mono, hopSamples, nowElapsedMs)) {
                enqueuedAny = true
            }
            idx += 4
        }

        if (enqueuedAny) {
            scheduleWorkerDrain()
        }
    }

    private fun pushSampleAndCheckHop(
        sample: Float,
        hopSamples: Int,
        nowElapsedMs: Long
    ): Boolean {
        ringBuffer[ringWritePos] = sample
        ringWritePos = (ringWritePos + 1) % FFT_SIZE
        if (samplesFilled < FFT_SIZE) samplesFilled++
        streamTotalSamples++
        samplesSinceLastHop++

        if (samplesSinceLastHop < hopSamples || samplesFilled < MIN_SAMPLES_TO_ANALYZE) {
            return false
        }
        samplesSinceLastHop -= hopSamples

        val audioElapsedMs = (streamTotalSamples * 1000L) / SAMPLE_RATE
        var playoutTsMs = streamAnchorElapsedMs + audioElapsedMs

        val minExpected = nowElapsedMs + DESKTOP_OUTPUT_LATENCY_MS - 35L
        val maxExpected = nowElapsedMs + MAX_PIPELINE_LEAD_MS
        if (playoutTsMs < minExpected) {
            val target = nowElapsedMs + DESKTOP_OUTPUT_LATENCY_MS
            streamAnchorElapsedMs = target - audioElapsedMs
            playoutTsMs = target
        } else if (playoutTsMs > maxExpected) {
            val target = nowElapsedMs + MAX_PIPELINE_LEAD_MS
            streamAnchorElapsedMs = target - audioElapsedMs
            playoutTsMs = target
        }

        synchronized(handoffLock) {
            val count = samplesFilled
            if (count < MIN_SAMPLES_TO_ANALYZE) return false
            if (hopQueueSize == HOP_QUEUE_CAPACITY) {
                hopQueueHead = (hopQueueHead + 1) % HOP_QUEUE_CAPACITY
                hopQueueSize--
            }
            val dst = hopQueueSamples[hopQueueTail]
            if (count == FFT_SIZE) {
                val firstPart = FFT_SIZE - ringWritePos
                System.arraycopy(ringBuffer, ringWritePos, dst, 0, firstPart)
                if (ringWritePos > 0) {
                    System.arraycopy(ringBuffer, 0, dst, firstPart, ringWritePos)
                }
            } else {
                System.arraycopy(ringBuffer, 0, dst, 0, count)
            }
            hopQueueCount[hopQueueTail] = count
            hopQueueTimestampMs[hopQueueTail] = playoutTsMs
            hopQueueTail = (hopQueueTail + 1) % HOP_QUEUE_CAPACITY
            hopQueueSize++
        }
        return true
    }

    private fun scheduleWorkerDrain() {
        if (workerScheduled.compareAndSet(false, true) && !fftExecutor.isShutdown) {
            fftExecutor.execute {
                try {
                    while (true) {
                        var count = 0
                        var ts = 0L
                        synchronized(handoffLock) {
                            if (hopQueueSize == 0) {
                                workerScheduled.set(false)
                                return@execute
                            }
                            count = hopQueueCount[hopQueueHead]
                            ts = hopQueueTimestampMs[hopQueueHead]
                            if (count > 0) {
                                System.arraycopy(hopQueueSamples[hopQueueHead], 0, workerSamples, 0, count)
                            }
                            hopQueueHead = (hopQueueHead + 1) % HOP_QUEUE_CAPACITY
                            hopQueueSize--
                        }
                        if (count >= MIN_SAMPLES_TO_ANALYZE) {
                            val frame = analyzer.analyze(
                                monoSamples = workerSamples,
                                sampleCount = count,
                                bandCount = visualizerBus.targetBandCount,
                                sampleRateHz = SAMPLE_RATE,
                                timestampMs = ts,
                                beatSensitivity = visualizerBus.beatSensitivity,
                                bassBoost = visualizerBus.bassBoost,
                                minHz = visualizerBus.freqMinHz,
                                maxHz = visualizerBus.freqMaxHz
                            )
                            visualizerBus.publish(frame)
                        }
                    }
                } finally {
                    workerScheduled.set(false)
                }
            }
        }
    }

    companion object {
        private const val SAMPLE_RATE = 44100
        private const val CHANNELS = 2
        private const val FRAME_BYTES = CHANNELS * 2 // 16-bit stereo
        private const val READ_CHUNK_BYTES = 4096 // ~23.2 ms
        private const val LINE_BUFFER_BYTES = 16384 // ~92.8 ms low-latency audio buffer
        private const val FFT_SIZE = 4096
        private const val DETAIL_FFT_SIZE = 1024
        private const val MIN_SAMPLES_TO_ANALYZE = 512
        private const val TARGET_FPS = 60
        private const val MIN_HOP_SAMPLES = 256
        private const val HOP_QUEUE_CAPACITY = 16
        private const val DESKTOP_OUTPUT_LATENCY_MS = 45L
        private const val MAX_PIPELINE_LEAD_MS = 220L
    }
}
