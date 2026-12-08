package app.lekha.core

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AudioChunksTest {
    private val rate = Wav.SAMPLE_RATE

    /** A recording where each second is loud or silent. */
    private fun recording(seconds: Int, quiet: (Int) -> Boolean = { false }): File {
        val file = File.createTempFile("lekha", ".wav").apply { deleteOnExit() }
        WavWriter(file).use { writer ->
            for (second in 0 until seconds) {
                val value: Short = if (quiet(second)) 0 else 8000
                writer.write(ShortArray(rate) { value }, rate)
            }
        }
        return file
    }

    @Test
    fun shortRecordingsAreOnePiece() {
        val chunk = audioChunks(recording(3)).single()
        assertEquals(3 * rate, chunk.samples.size)
        assertEquals(0.0, chunk.startSeconds)
        assertFalse(chunk.silent)
    }

    @Test
    fun cutsAtAPauseAndLosesNothing() {
        val chunks = audioChunks(recording(60) { it == 23 }).toList()
        assertTrue(chunks.first().samples.size in 23 * rate..24 * rate, "cut inside the pause")
        assertTrue(chunks.all { it.samples.size <= 28 * rate })
        assertEquals(60 * rate, chunks.sumOf { it.samples.size })
        assertEquals(chunks[0].samples.size.toDouble() / rate, chunks[1].startSeconds)
    }

    @Test
    fun marksSilence() {
        assertTrue(audioChunks(recording(5) { true }).single().silent)
        assertFalse(audioChunks(recording(5) { it != 2 }).single().silent)
    }

    @Test
    fun anEmptyRecordingHasNoPieces() {
        assertEquals(0, audioChunks(recording(0)).count())
    }
}
