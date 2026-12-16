package app.lekha.core

import kotlin.math.pow
import kotlin.math.roundToInt

/** Which microphone input to ask Android for. The app maps these to its own constants. */
enum class MicInput { UNPROCESSED, MIC, VOICE_RECOGNITION }

/**
 * How the phone listens, chosen under the record button.
 *
 * - [ONLINE_CALL]: the other people come out of the laptop speakers. The phone's own noise
 *   suppression and gain control are switched off, because they treat those faint voices as
 *   background noise and cut them. The user's own voice is still recorded.
 * - [ROOM]: people around a table. Wide pickup, and extra gain for voices that are far away.
 * - [JUST_ME]: only the user's voice, with the phone's cleaning left on.
 */
enum class RecordingMode(
    val id: String,
    val inputs: List<MicInput>,
    /** `false` switches the phone's noise suppression off, `true` on. */
    val noiseSuppression: Boolean,
    val autoGain: Boolean,
    val echoCancellation: Boolean,
    /** Applied in software after the microphone, in decibels. */
    val gainDb: Float
) {
    ONLINE_CALL("online", listOf(MicInput.UNPROCESSED, MicInput.MIC), false, false, false, 6f),
    ROOM("room", listOf(MicInput.MIC, MicInput.VOICE_RECOGNITION), false, true, false, 12f),
    JUST_ME("me", listOf(MicInput.VOICE_RECOGNITION), true, false, false, 0f);

    companion object {
        val DEFAULT = ONLINE_CALL

        fun fromId(id: String?): RecordingMode = entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}

/** Software gain for 16-bit samples. */
object Gain {
    fun factor(db: Float): Float = 10f.pow(db / 20f)

    /** Multiplies the first [count] samples in place, clipping instead of wrapping around. */
    fun apply(samples: ShortArray, count: Int, db: Float) {
        if (db == 0f) return
        val factor = factor(db)
        for (i in 0 until count) {
            samples[i] = (samples[i] * factor).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()
        }
    }
}
