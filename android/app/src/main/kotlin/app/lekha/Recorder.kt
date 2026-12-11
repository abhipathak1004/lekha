package app.lekha

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioRecordingConfiguration
import android.media.MediaRecorder
import app.lekha.core.Wav
import app.lekha.core.WavWriter
import java.io.File
import java.io.IOException
import java.util.concurrent.Executor
import kotlin.concurrent.thread

/**
 * Reads the microphone on its own thread into a WAV file.
 *
 * The source is VOICE_RECOGNITION, which is meant for speech recognition. The
 * call-oriented source is avoided because its echo cancellation could remove
 * the very laptop audio this app wants to hear.
 */
class Recorder(
    private val file: File,
    private val onLevel: (Float) -> Unit,
    private val onSilenced: (Boolean) -> Unit,
    private val onFailure: () -> Unit
) {
    @Volatile
    private var running = false

    @Volatile
    private var samples = 0L

    /** How far into the audio file recording has got, in seconds. */
    fun positionSeconds(): Long = samples / Wav.SAMPLE_RATE
    private var worker: Thread? = null
    private var record: AudioRecord? = null

    private val callbackThread = Executor { it.run() }
    private val callback = object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>) {
            val session = record?.audioSessionId ?: return
            val own = configs.firstOrNull { it.clientAudioSessionId == session } ?: return
            onSilenced(own.isClientSilenced)
        }
    }

    /** @throws IOException or [IllegalStateException] if recording cannot start. */
    @SuppressLint("MissingPermission") // The caller checks RECORD_AUDIO first.
    fun start() {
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
        val audio = AudioRecord.Builder()
            .setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
            .setAudioFormat(format)
            // Several seconds of slack, so a busy phone does not drop audio.
            .setBufferSizeInBytes(maxOf(minimum, Wav.SAMPLE_RATE * 2 * 4))
            .build()
        var writer: WavWriter? = null
        try {
            check(audio.state == AudioRecord.STATE_INITIALIZED) { "the microphone could not be opened" }
            writer = WavWriter(file)
            audio.registerAudioRecordingCallback(callbackThread, callback)
            record = audio
            audio.startRecording()
            check(audio.recordingState == AudioRecord.RECORDSTATE_RECORDING) { "the microphone is busy" }
        } catch (e: Exception) {
            writer?.close()
            file.delete()
            audio.release()
            record = null
            throw e
        }

        running = true
        val output = checkNotNull(writer)
        worker = thread(name = "recorder") { copy(audio, output) }
    }

    private fun copy(audio: AudioRecord, writer: WavWriter) {
        val buffer = ShortArray(Wav.SAMPLE_RATE / 10)
        var blocks = 0
        var failed = false
        try {
            writer.use {
                while (running) {
                    val count = audio.read(buffer, 0, buffer.size)
                    if (count < 0) {
                        failed = running
                        break
                    }
                    it.write(buffer, count)
                    samples += count
                    onLevel(Wav.peakDbfs(buffer, count))
                    // Every five seconds, so a killed process loses little.
                    if (++blocks % 50 == 0) it.updateHeader()
                }
            }
        } catch (_: IOException) {
            failed = true
        }
        if (failed) onFailure()
    }

    /** Finish the file. Safe to call more than once. */
    fun stop() {
        val audio = record ?: return
        running = false
        audio.unregisterAudioRecordingCallback(callback)
        audio.stop() // unblocks a pending read
        worker?.join()
        audio.release()
        record = null
    }
}
