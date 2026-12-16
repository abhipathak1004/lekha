package app.lekha.core

/**
 * Spots a double press: two presses within [windowMillis]. A third quick press starts again,
 * so three presses are one double press and one single, not two doubles.
 */
class DoublePress(private val windowMillis: Long = 500) {
    private var last = NONE

    /** Call with the time of each press. True when this press completes a double press. */
    fun onPress(at: Long): Boolean {
        val double = last != NONE && at - last in 0..windowMillis
        last = if (double) NONE else at
        return double
    }

    private companion object {
        const val NONE = Long.MIN_VALUE
    }
}
