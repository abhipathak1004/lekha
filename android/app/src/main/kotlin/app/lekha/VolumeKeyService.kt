package app.lekha

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import app.lekha.core.DoublePress

/**
 * Starts and stops recording when the volume-down button is pressed twice.
 *
 * The user switches this on once in Android's accessibility settings. It only sees key presses
 * (and only the volume-down button matters); it reads no screen content and sends nothing anywhere.
 * The first press still turns the volume down; the second is used up.
 */
class VolumeKeyService : AccessibilityService() {
    private val press = DoublePress()
    private val main = Handler(Looper.getMainLooper())
    private var consuming = false

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_VOLUME_DOWN) return false
        if (event.action == KeyEvent.ACTION_UP) return consuming.also { consuming = false }
        // A held button repeats; it is not another press.
        if (event.repeatCount > 0) return consuming
        consuming = press.onPress(event.eventTime)
        if (consuming) toggle()
        return consuming
    }

    private fun toggle() {
        if (RecordingService.status.value.recording) {
            if (RecordingService.requestStop()) buzz(STOPPED) else buzz(FAILED)
            return
        }
        if (!canStart()) {
            buzz(FAILED)
            return
        }
        buzz(STARTED)
        startRecording(this, main)
    }

    private fun canStart(): Boolean =
        checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED &&
            // The first recording is started from the app, where the consent reminder is shown.
            getSharedPreferences("lekha", MODE_PRIVATE).getBoolean("consent_seen", false)

    private fun buzz(pattern: LongArray) {
        getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createWaveform(pattern, -1))
    }

    companion object {
        private val STARTED = longArrayOf(0, 60)
        private val STOPPED = longArrayOf(0, 60, 70, 60)
        private val FAILED = longArrayOf(0, 40, 60, 40, 60, 40)

        /**
         * Android only lets an app start a microphone service from the background in a few cases,
         * and an accessibility service is not one. So: try directly (works while Lekha is on
         * screen), then through a see-through screen that closes at once, and if the phone refuses
         * both, buzz three times so the user knows nothing is recording.
         */
        private fun startRecording(context: Context, main: Handler) {
            try {
                RecordingService.start(context)
            } catch (_: IllegalStateException) {
                // Not allowed from the background: the see-through screen below is the next try.
            }
            main.postDelayed({
                if (RecordingService.status.value.recording) return@postDelayed
                context.startActivity(
                    Intent(context, QuickRecordActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                main.postDelayed({
                    if (!RecordingService.status.value.recording) {
                        context.getSystemService(Vibrator::class.java)
                            ?.vibrate(VibrationEffect.createWaveform(FAILED, -1))
                    }
                }, CHECK_MILLIS)
            }, CHECK_MILLIS)
        }

        private const val CHECK_MILLIS = 1_500L

        /** Whether the user has switched the service on in Android's accessibility settings. */
        fun enabled(context: Context): Boolean {
            val me = ComponentName(context, VolumeKeyService::class.java).flattenToString()
            val list = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            )
            return list.orEmpty().split(':').any { it.equals(me, ignoreCase = true) }
        }
    }
}
