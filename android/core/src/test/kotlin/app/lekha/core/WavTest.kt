package app.lekha.core

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

class WavTest {
    private fun temp() = File.createTempFile("lekha", ".wav").apply { deleteOnExit() }

    private fun dataLength(file: File) = ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN).getInt(40)

    @Test
    fun writesSamplesWithAMatchingHeader() {
        val file = temp()
        WavWriter(file).use { it.write(shortArrayOf(1, -1, 256), 3) }
        assertEquals(Wav.HEADER_BYTES + 6L, file.length())
        assertEquals(6, dataLength(file))
        assertContentEquals(byteArrayOf(1, 0, -1, -1, 0, 1), file.readBytes().drop(Wav.HEADER_BYTES).toByteArray())
    }

    @Test
    fun repairsARecordingThatWasNeverClosed() {
        val file = temp()
        val writer = WavWriter(file)
        writer.write(ShortArray(Wav.SAMPLE_RATE), Wav.SAMPLE_RATE)
        writer.updateHeader()
        writer.write(ShortArray(Wav.SAMPLE_RATE), Wav.SAMPLE_RATE)
        // Not closed: the header still says one second.
        assertEquals(32_000, dataLength(file))
        Wav.repair(file)
        assertEquals(64_000, dataLength(file))
        assertEquals(2, Wav.durationSeconds(file))
        writer.close()
    }

    @Test
    fun measuresPeakLevel() {
        assertEquals(-90f, Wav.peakDbfs(ShortArray(4), 4))
        assertEquals(0f, Wav.peakDbfs(shortArrayOf(Short.MIN_VALUE), 1))
        assertEquals(-6.0f, Wav.peakDbfs(shortArrayOf(16_384, 0), 2), 0.1f)
    }

    private fun assertEquals(expected: Float, actual: Float, tolerance: Float) =
        kotlin.test.assertEquals(expected.toDouble(), actual.toDouble(), tolerance.toDouble())
}
