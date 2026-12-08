package app.lekha

import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
import java.io.File

/**
 * Whisper large-v3-turbo on the phone's CPU, through sherpa-onnx.
 *
 * The language is detected automatically. There is deliberately no "Hindi"
 * setting: forcing it made this model loop on mixed speech.
 */
class Whisper(folder: File, threads: Int, provider: String = "cpu") : AutoCloseable {
    private val recognizer = OfflineRecognizer(
        config = OfflineRecognizerConfig(
            modelConfig = OfflineModelConfig(
                whisper = OfflineWhisperModelConfig(
                    encoder = File(folder, "turbo-encoder.int8.onnx").path,
                    decoder = File(folder, "turbo-decoder.int8.onnx").path,
                    language = "",
                    task = "transcribe"
                ),
                tokens = File(folder, "turbo-tokens.txt").path,
                modelType = "whisper",
                numThreads = threads,
                provider = provider,
                debug = false
            )
        )
    )

    /** Transcribe up to 30 seconds of 16 kHz audio. */
    fun transcribe(samples: FloatArray, sampleRate: Int): String {
        val stream = recognizer.createStream()
        try {
            stream.acceptWaveform(samples, sampleRate)
            recognizer.decode(stream)
            return recognizer.getResult(stream).text.trim()
        } finally {
            stream.release()
        }
    }

    override fun close() {
        recognizer.release()
    }
}
