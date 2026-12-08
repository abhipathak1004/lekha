package app.lekha.core

import java.io.Closeable
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.log10

/** Mono 16-bit PCM at 16 kHz, which is what the speech models expect. */
object Wav {
    const val SAMPLE_RATE = 16_000
    const val HEADER_BYTES = 44
    private const val BYTES_PER_SECOND = SAMPLE_RATE * 2

    fun durationSeconds(file: File): Long = (file.length() - HEADER_BYTES).coerceAtLeast(0) / BYTES_PER_SECOND

    fun header(dataBytes: Long): ByteArray {
        val data = dataBytes.coerceAtMost(Int.MAX_VALUE.toLong() - HEADER_BYTES).toInt()
        return ByteBuffer.allocate(HEADER_BYTES).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray())
            putInt(data + HEADER_BYTES - 8)
            put("WAVEfmt ".toByteArray())
            putInt(16) // size of the format block
            putShort(1) // PCM
            putShort(1) // one channel
            putInt(SAMPLE_RATE)
            putInt(BYTES_PER_SECOND)
            putShort(2) // bytes per frame
            putShort(16) // bits per sample
            put("data".toByteArray())
            putInt(data)
        }.array()
    }

    /**
     * Make the header match the file, for a recording that was cut off by a
     * crash or a killed process.
     */
    fun repair(file: File) {
        if (file.length() < HEADER_BYTES) return
        RandomAccessFile(file, "rw").use {
            val wanted = header(file.length() - HEADER_BYTES)
            val found = ByteArray(HEADER_BYTES)
            it.readFully(found)
            if (!found.contentEquals(wanted)) {
                it.seek(0)
                it.write(wanted)
            }
        }
    }

    /** Peak level in dB relative to full scale; -90 for silence. */
    fun peakDbfs(samples: ShortArray, count: Int): Float {
        var peak = 0
        for (i in 0 until count) peak = maxOf(peak, abs(samples[i].toInt()))
        if (peak == 0) return -90f
        return (20 * log10(peak / 32768.0)).toFloat()
    }
}

/** Writes audio as it arrives, so little is lost if recording stops abruptly. */
class WavWriter(file: File) : Closeable {
    private val output = RandomAccessFile(file, "rw")
    private var dataBytes = 0L

    init {
        output.setLength(0)
        output.write(Wav.header(0))
    }

    fun write(samples: ShortArray, count: Int) {
        val bytes = ByteBuffer.allocate(count * 2).order(ByteOrder.LITTLE_ENDIAN)
        bytes.asShortBuffer().put(samples, 0, count)
        output.write(bytes.array())
        dataBytes += count * 2
    }

    /** Record the current length in the header. */
    fun updateHeader() {
        val end = output.filePointer
        output.seek(0)
        output.write(Wav.header(dataBytes))
        output.seek(end)
    }

    override fun close() {
        output.use { updateHeader() }
    }
}
