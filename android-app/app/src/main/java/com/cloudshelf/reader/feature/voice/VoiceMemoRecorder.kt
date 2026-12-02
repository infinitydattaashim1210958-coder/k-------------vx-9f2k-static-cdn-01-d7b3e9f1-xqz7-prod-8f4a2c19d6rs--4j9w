package com.cloudshelf.reader.feature.voice

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

data class VoiceRecorderState(
    val isRecording: Boolean = false,
    val isPaused: Boolean = false,
    val elapsedMs: Long = 0L,
    val amplitudes: List<Float> = emptyList(),
    val playingPath: String? = null,
    val playbackProgressMs: Int = 0,
    val playbackDurationMs: Int = 0
)

/**
 * Lifecycle-safe AAC (.m4a) audio recorder and playback engine for CloudShelf voice memos.
 * Uses Android's MediaRecorder (with API 26+ pause/resume) and live amplitude metering.
 */
class VoiceMemoRecorder(
    private val context: Context,
    private val scope: CoroutineScope
) {
    private val _state = MutableStateFlow(VoiceRecorderState())
    val state: StateFlow<VoiceRecorderState> = _state.asStateFlow()

    private var recorder: MediaRecorder? = null
    private var player: MediaPlayer? = null
    private var activeFile: File? = null
    private var meterJob: Job? = null
    private var playbackJob: Job? = null
    private var accumulatedMs = 0L
    private var segmentStartMs = 0L

    fun startRecording(): Result<File> = runCatching {
        stopPlayback()
        releaseRecorder()
        val dir = File(context.filesDir, "voice_memos").apply { mkdirs() }
        val out = File(dir, "memo_${UUID.randomUUID()}.m4a")
        val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
        mr.apply {
            setAudioSource(MediaRecorder.AudioSource.MIC)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            setAudioEncodingBitRate(128_000)
            setAudioSamplingRate(44_100)
            setOutputFile(out.absolutePath)
            prepare()
            start()
        }
        recorder = mr
        activeFile = out
        accumulatedMs = 0L
        segmentStartMs = System.currentTimeMillis()
        _state.value = _state.value.copy(
            isRecording = true,
            isPaused = false,
            elapsedMs = 0L,
            amplitudes = emptyList()
        )
        startMetering()
        out
    }

    fun togglePauseRecording() {
        val mr = recorder ?: return
        if (!_state.value.isRecording) return
        if (_state.value.isPaused) {
            runCatching { mr.resume() }
            segmentStartMs = System.currentTimeMillis()
            _state.value = _state.value.copy(isPaused = false)
            startMetering()
        } else {
            runCatching { mr.pause() }
            accumulatedMs += (System.currentTimeMillis() - segmentStartMs).coerceAtLeast(0L)
            meterJob?.cancel()
            _state.value = _state.value.copy(isPaused = true, elapsedMs = accumulatedMs)
        }
    }

    fun stopRecording(): Pair<File, Long>? {
        val mr = recorder ?: return null
        val file = activeFile ?: return null
        meterJob?.cancel()
        val totalMs = if (_state.value.isPaused) {
            accumulatedMs
        } else {
            accumulatedMs + (System.currentTimeMillis() - segmentStartMs).coerceAtLeast(0L)
        }
        runCatching {
            mr.stop()
        }
        releaseRecorder()
        activeFile = null
        _state.value = _state.value.copy(isRecording = false, isPaused = false, elapsedMs = totalMs)
        return if (file.isFile && file.length() > 0L) file to totalMs else null
    }

    fun playOrToggle(path: String) {
        if (_state.value.playingPath == path) {
            stopPlayback()
            return
        }
        stopPlayback()
        runCatching {
            val mp = MediaPlayer().apply {
                setDataSource(path)
                prepare()
                setOnCompletionListener { stopPlayback() }
                start()
            }
            player = mp
            _state.value = _state.value.copy(
                playingPath = path,
                playbackDurationMs = mp.duration.coerceAtLeast(1),
                playbackProgressMs = 0
            )
            playbackJob = scope.launch(Dispatchers.Main) {
                while (isActive && player != null) {
                    val current = runCatching { player?.currentPosition ?: 0 }.getOrDefault(0)
                    _state.value = _state.value.copy(playbackProgressMs = current)
                    delay(120)
                }
            }
        }
    }

    fun stopPlayback() {
        playbackJob?.cancel()
        playbackJob = null
        runCatching {
            player?.stop()
            player?.release()
        }
        player = null
        _state.value = _state.value.copy(playingPath = null, playbackProgressMs = 0, playbackDurationMs = 0)
    }

    private fun startMetering() {
        meterJob?.cancel()
        meterJob = scope.launch(Dispatchers.Main) {
            while (isActive && recorder != null && !_state.value.isPaused) {
                val amp = runCatching { (recorder?.maxAmplitude ?: 0) / 32767f }.getOrDefault(0f).coerceIn(0.05f, 1f)
                val elapsed = accumulatedMs + (System.currentTimeMillis() - segmentStartMs).coerceAtLeast(0L)
                val nextAmps = (_state.value.amplitudes + amp).takeLast(48)
                _state.value = _state.value.copy(elapsedMs = elapsed, amplitudes = nextAmps)
                delay(90)
            }
        }
    }

    private fun releaseRecorder() {
        runCatching { recorder?.release() }
        recorder = null
    }

    fun release() {
        meterJob?.cancel()
        releaseRecorder()
        stopPlayback()
    }
}
