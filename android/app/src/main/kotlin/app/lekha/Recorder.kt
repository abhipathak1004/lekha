package app.lekha

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioRecordingConfiguration
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AudioEffect
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import app.lekha.core.Gain
import app.lekha.core.MicInput
import app.lekha.core.RecordingMode
import app.lekha.core.Wav
import app.lekha.core.WavWriter
import java.io.File
import java.io.IOException
import java.util.concurrent.Executor
import kotlin.concurrent.thread

private const val PAUSE_POLL_MILLIS = 50L

/**
 * Reads the microphone on its own thread into a WAV file.
 *
 * What the phone listens for depends on the [RecordingMode]: which input to open, whether
 * the phone's own noise suppression, gain control and echo cancellation are on, and how
 * much software gain to add. The mode can change while recording; the microphone is then
 * reopened (a gap of well under a second) and the same file carries on.
 */
class Recorder(
    context: Context,
    private val file: File,
    mode: RecordingMode,
    private val onLevel: (Float) -> Unit,
    private val onSilenced: (Boolean) -> Unit,
    private val onFailure: () -> Unit
) {
    private val audioManager = context.getSystemService(AudioManager::class.java)

    @Volatile
    private var mode = mode

    @Volatile
    private var pending: RecordingMode? = null

    @Volatile
    private var running = false

    @Volatile
    private var paused = false

    @Volatile
    private var samples = 0L

    /** How far into the audio file recording has got, in seconds. */
    fun positionSeconds(): Long = samples / Wav.SAMPLE_RATE
    private var worker: Thread? = null

    @Volatile
    private var record: AudioRecord? = null

    private class Open(val audio: AudioRecord, val effects: List<AudioEffect>) {
        fun release() {
            effects.forEach { it.release() }
            audio.release()
        }
    }

    private val callbackThread = Executor { it.run() }
    private val callback = object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>) {
            val session = record?.audioSessionId ?: return
            val own = configs.firstOrNull { it.clientAudioSessionId == session } ?: return
            onSilenced(own.isClientSilenced)
        }
    }

    /** Asks for another mode. Takes effect within a moment. */
    fun setMode(next: RecordingMode) {
        if (next != mode) pending = next
    }

    /** @throws IOException or [IllegalStateException] if recording cannot start. */
    @SuppressLint("MissingPermission") // The caller checks RECORD_AUDIO first.
    fun start() {
        var writer: WavWriter? = null
        var open: Open? = null
        try {
            open = open(mode)
            writer = WavWriter(file)
            open.audio.startRecording()
            check(open.audio.recordingState == AudioRecord.RECORDSTATE_RECORDING) { "the microphone is busy" }
        } catch (e: Exception) {
            writer?.close()
            file.delete()
            open?.release()
            record = null
            throw e
        }
        running = true
        val first = checkNotNull(open)
        val output = checkNotNull(writer)
        worker = thread(name = "recorder") { copy(first, output) }
    }

    private fun source(input: MicInput): Int? = when (input) {
        MicInput.UNPROCESSED ->
            if (audioManager.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true") {
                MediaRecorder.AudioSource.UNPROCESSED
            } else {
                null
            }

        MicInput.MIC -> MediaRecorder.AudioSource.MIC

        MicInput.VOICE_RECOGNITION -> MediaRecorder.AudioSource.VOICE_RECOGNITION
    }

    /** Opens the first input of the mode that works and sets the phone's own cleaning as the mode says. */
    @SuppressLint("MissingPermission")
    private fun open(mode: RecordingMode): Open {
        val minimum = AudioRecord.getMinBufferSize(
            Wav.SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        check(minimum > 0) { "16 kHz recording is not available" }
        val format = AudioFormat.Builder()
            .setSampleRate(Wav.SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .build()
        for (input in mode.inputs) {
            val source = source(input) ?: continue
            val audio = try {
                AudioRecord.Builder()
                    .setAudioSource(source)
                    .setAudioFormat(format)
                    // Several seconds of slack, so a busy phone does not drop audio.
                    .setBufferSizeInBytes(maxOf(minimum, Wav.SAMPLE_RATE * 2 * 4))
                    .build()
            } catch (_: UnsupportedOperationException) {
                continue
            }
            if (audio.state != AudioRecord.STATE_INITIALIZED) {
                audio.release()
                continue
            }
            audio.registerAudioRecordingCallback(callbackThread, callback)
            record = audio
            return Open(audio, tune(audio.audioSessionId, mode))
        }
        throw IllegalStateException("the microphone could not be opened")
    }

    /** Switches the phone's noise suppression, gain control and echo cancellation to what the mode wants. */
    private fun tune(session: Int, mode: RecordingMode): List<AudioEffect> {
        val effects = mutableListOf<AudioEffect>()
        fun add(effect: AudioEffect?, on: Boolean) {
            effect ?: return
            // Set explicitly either way: "off" must be asked for, the default may be on.
            effect.enabled = on
            effects += effect
        }
        if (NoiseSuppressor.isAvailable()) add(NoiseSuppressor.create(session), mode.noiseSuppression)
        if (AutomaticGainControl.isAvailable()) add(AutomaticGainControl.create(session), mode.autoGain)
        if (AcousticEchoCanceler.isAvailable()) add(AcousticEchoCanceler.create(session), mode.echoCancellation)
        return effects
    }

    private fun close(open: Open) {
        open.audio.unregisterAudioRecordingCallback(callback)
        try {
            open.audio.stop()
        } catch (_: IllegalStateException) {
            // Already stopped.
        }
        open.release()
    }

    /** Opens [next], or the mode that worked before if [next] cannot be opened. */
    private fun reopen(next: RecordingMode): Open {
        val opened = try {
            open(next).also { mode = next }
        } catch (_: Exception) {
            open(mode)
        }
        opened.audio.startRecording()
        return opened
    }

    private fun copy(first: Open, writer: WavWriter) {
        var current: Open? = first
        val buffer = ShortArray(Wav.SAMPLE_RATE / 10)
        var blocks = 0
        var failed = false
        try {
            writer.use {
                while (running) {
                    if (paused) {
                        // Let go of the microphone while paused, so the phone's indicator goes out too.
                        current?.let(::close)
                        current = null
                        record = null
                        it.updateHeader()
                        while (paused && running) Thread.sleep(PAUSE_POLL_MILLIS)
                        if (!running) break
                    }
                    val audio = current ?: reopen(pending ?: mode).also {
                        current = it
                        pending = null
                    }
                    val next = pending
                    if (next != null) {
                        pending = null
                        close(audio)
                        record = null
                        current = reopen(next)
                        continue
                    }
                    val count = audio.audio.read(buffer, 0, buffer.size)
                    if (count < 0) {
                        failed = running
                        break
                    }
                    Gain.apply(buffer, count, mode.gainDb)
                    it.write(buffer, count)
                    samples += count
                    onLevel(Wav.peakDbfs(buffer, count))
                    // Every five seconds, so a killed process loses little.
                    if (++blocks % 50 == 0) it.updateHeader()
                }
            }
        } catch (_: IOException) {
            failed = true
        } catch (_: IllegalStateException) {
            failed = true
        } catch (_: InterruptedException) {
            failed = false
        }
        current?.let(::close)
        record = null
        if (failed) onFailure()
    }

    /** Stops listening without ending the recording; the same file carries on after [resume]. */
    fun pause() {
        paused = true
    }

    fun resume() {
        paused = false
    }

    /** Finish the file. Safe to call more than once. */
    fun stop() {
        val thread = worker ?: return
        running = false
        try {
            record?.stop() // unblocks a pending read
        } catch (_: IllegalStateException) {
            // Already stopped.
        }
        thread.join()
        worker = null
    }
}
