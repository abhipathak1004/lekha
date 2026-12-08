package app.lekha.core

import java.io.DataInputStream
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

/** A stretch of a recording, short enough for one model pass. */
class AudioChunk(
    val startSeconds: Double,
    /** Samples scaled to -1..1. */
    val samples: FloatArray,
    /** Nothing but background noise: not worth transcribing. */
    val silent: Boolean
)

private const val WINDOW = Wav.SAMPLE_RATE / 5 // 0.2 s
private const val SILENCE_RMS = 0.0018f // about -55 dBFS

/**
 * Cut a recording into pieces of at most [maxSeconds], each cut at the quietest
 * moment after [minSeconds] so that words are rarely split. Whisper reads at most
 * 30 seconds at a time. Reads the file as it goes, so length does not matter.
 *
 * Expects a file written by [WavWriter].
 */
fun audioChunks(file: File, minSeconds: Int = 20, maxSeconds: Int = 28): Sequence<AudioChunk> = sequence {
    require(minSeconds in 1 until maxSeconds)
    val buffer = FloatArray(maxSeconds * Wav.SAMPLE_RATE)
    var filled = 0
    var consumed = 0L
    file.inputStream().buffered().use { input ->
        DataInputStream(input).readFully(ByteArray(Wav.HEADER_BYTES))
        while (true) {
            filled += readSamples(input, buffer, filled)
            if (filled == 0) break
            val last = filled < buffer.size
            val cut = if (last) filled else quietestCut(buffer, minSeconds * Wav.SAMPLE_RATE)
            val samples = buffer.copyOfRange(0, cut)
            yield(AudioChunk(consumed.toDouble() / Wav.SAMPLE_RATE, samples, isSilent(samples)))
            consumed += cut
            buffer.copyInto(buffer, 0, cut, filled)
            filled -= cut
            if (last) break
        }
    }
}

/** Fill [buffer] from [offset] as far as the input allows; returns samples added. */
private fun readSamples(input: InputStream, buffer: FloatArray, offset: Int): Int {
    val bytes = ByteArray((buffer.size - offset) * 2)
    var length = 0
    while (length < bytes.size) {
        val read = input.read(bytes, length, bytes.size - length)
        if (read < 0) break
        length += read
    }
    val shorts = ByteBuffer.wrap(bytes, 0, length).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
    val count = shorts.remaining()
    for (i in 0 until count) buffer[offset + i] = shorts.get(i) / 32768f
    return count
}

private fun rms(samples: FloatArray, start: Int, end: Int): Float {
    var sum = 0.0
    for (i in start until end) sum += samples[i] * samples[i]
    return sqrt(sum / (end - start).coerceAtLeast(1)).toFloat()
}

/** The middle of the quietest window at or after [from]. */
private fun quietestCut(samples: FloatArray, from: Int): Int {
    var best = samples.size
    var quietest = Float.MAX_VALUE
    var start = from
    while (start + WINDOW <= samples.size) {
        val level = rms(samples, start, start + WINDOW)
        // "<=" prefers the later of equally quiet moments: longer chunks.
        if (level <= quietest) {
            quietest = level
            best = start + WINDOW / 2
        }
        start += WINDOW / 2
    }
    return best
}

private fun isSilent(samples: FloatArray): Boolean =
    (samples.indices step WINDOW).all { rms(samples, it, minOf(it + WINDOW, samples.size)) < SILENCE_RMS }
