package app.lekha

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class RecorderStatus(
    val file: File? = null,
    /** [SystemClock.elapsedRealtime] when recording started. */
    val startedAt: Long = 0,
    val levelDbfs: Float = -90f,
    val silenced: Boolean = false,
    /** How many moments have been marked in this recording. */
    val marks: Int = 0,
    /** A string resource describing why recording failed. */
    val error: Int? = null
) {
    val recording get() = file != null
}

/** A foreground service, so recording continues with the screen off. */
class RecordingService : Service() {
    private var recorder: Recorder? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> start()

            ACTION_STOP -> finish(null)

            ACTION_MARK -> {
                mark()
                if (recorder == null) stopSelf()
            }

            else -> stopSelf()
        }
        // Never restart on our own: recording is always the user's action.
        return START_NOT_STICKY
    }

    private fun start() {
        if (recorder != null) return
        val file = Recordings.newFile(this)
        val main = Handler(Looper.getMainLooper())
        try {
            startForeground(NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            val next = Recorder(
                file = file,
                onLevel = { level -> state.update { it.copy(levelDbfs = level) } },
                onSilenced = { silenced -> state.update { it.copy(silenced = silenced) } },
                onFailure = { main.post { finish(R.string.error_write) } }
            )
            state.value = RecorderStatus(file = file, startedAt = SystemClock.elapsedRealtime())
            next.start()
            recorder = next
            wakeLock = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "lekha:recording")
                .apply { acquire(MAX_WAKE_MILLIS) }
        } catch (_: Exception) {
            finish(R.string.error_start)
        }
    }

    /** Remember this moment, so the notes can pay it extra attention. */
    private fun mark() {
        val file = state.value.file ?: return
        val seconds = recorder?.positionSeconds() ?: return
        Database.get(this).addBookmark(file.nameWithoutExtension, seconds)
        state.update { it.copy(marks = it.marks + 1) }
    }

    private fun finish(error: Int?) {
        val recording = state.value.file
        release()
        // Only with the switch on in Settings; MacSync does nothing otherwise.
        if (error == null && recording != null && recording.length() > 0) MacSync.send(this, recording)
        state.value = RecorderStatus(error = error)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun release() {
        recorder?.stop()
        recorder = null
        wakeLock?.takeIf { it.isHeld }?.release()
        wakeLock = null
    }

    override fun onDestroy() {
        release()
        state.update { RecorderStatus(error = it.error) }
        super.onDestroy()
    }

    private fun notification(): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.channel_recording), NotificationManager.IMPORTANCE_LOW)
        )
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        val mark = PendingIntent.getService(
            this,
            2,
            intent(this, ACTION_MARK),
            PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this,
            1,
            intent(this, ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_recording)
            .setContentTitle(getString(R.string.recording))
            .setContentIntent(open)
            .setUsesChronometer(true)
            .setOngoing(true)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(Notification.Action.Builder(null, getString(R.string.mark_moment), mark).build())
            .addAction(Notification.Action.Builder(null, getString(R.string.stop), stop).build())
            .build()
    }

    companion object {
        private const val ACTION_START = "app.lekha.START"
        private const val ACTION_STOP = "app.lekha.STOP"
        private const val ACTION_MARK = "app.lekha.MARK"
        private const val CHANNEL = "recording"
        private const val NOTIFICATION_ID = 1
        private const val MAX_WAKE_MILLIS = 6 * 60 * 60 * 1000L

        private val state = MutableStateFlow(RecorderStatus())
        val status = state.asStateFlow()

        private fun intent(context: Context, action: String) =
            Intent(context, RecordingService::class.java).setAction(action)

        /** Must be called while the app is on screen (an Android rule). */
        fun start(context: Context) {
            context.startForegroundService(intent(context, ACTION_START))
        }

        fun mark(context: Context) {
            context.startService(intent(context, ACTION_MARK))
        }

        fun stop(context: Context) {
            context.startService(intent(context, ACTION_STOP))
        }
    }
}
