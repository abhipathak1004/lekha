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
import app.lekha.core.RecordingMode
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class RecorderStatus(
    val file: File? = null,
    /** [SystemClock.elapsedRealtime] when recording started. */
    val startedAt: Long = 0,
    val levelDbfs: Float = -90f,
    val mode: RecordingMode = RecordingMode.DEFAULT,
    val silenced: Boolean = false,
    /** How many moments have been marked in this recording. */
    val marks: Int = 0,
    /** A string resource describing why recording failed. */
    val error: Int? = null,
    val paused: Boolean = false,
    /** Time spent paused before the current pause, in milliseconds. */
    val pausedBefore: Long = 0,
    /** [SystemClock.elapsedRealtime] when the current pause began. */
    val pausedAt: Long = 0
) {
    val recording get() = file != null

    /** Time recorded so far at [now], leaving out the time paused. */
    fun elapsedMillis(now: Long): Long = ((if (paused) pausedAt else now) - startedAt - pausedBefore).coerceAtLeast(0)
}

/** A foreground service, so recording continues with the screen off. */
class RecordingService : Service() {
    private var recorder: Recorder? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        live = this
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> start()

            ACTION_STOP -> finish(null)

            ACTION_MODE -> {
                val mode = RecordingMode.fromId(intent.getStringExtra(EXTRA_MODE))
                recorder?.setMode(mode)
                state.update { it.copy(mode = mode) }
                if (recorder == null) stopSelf()
            }

            ACTION_MARK -> {
                mark()
                if (recorder == null) stopSelf()
            }

            ACTION_PAUSE -> {
                togglePause()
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
        val mode = Settings(this).recordingMode
        val main = Handler(Looper.getMainLooper())
        try {
            startForeground(NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            val next = Recorder(
                context = this,
                file = file,
                mode = mode,
                onLevel = { level -> state.update { it.copy(levelDbfs = level) } },
                onSilenced = { silenced -> state.update { it.copy(silenced = silenced) } },
                onFailure = { main.post { finish(R.string.error_write) } }
            )
            state.value = RecorderStatus(
                file = file,
                startedAt = SystemClock.elapsedRealtime(),
                mode = mode
            )
            next.start()
            recorder = next
            // Filed under the project picked on Home; it can be changed later.
            Settings(this).currentProject.takeIf { it >= 0 }?.let {
                Database.get(this).setProject(file.nameWithoutExtension, it)
            }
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

    /** Pauses, or carries on after a pause. The notification says which. */
    private fun togglePause() {
        val active = recorder ?: return
        val now = SystemClock.elapsedRealtime()
        val current = state.value
        if (current.paused) {
            active.resume()
            state.update { it.copy(paused = false, pausedBefore = it.pausedBefore + (now - it.pausedAt)) }
        } else {
            active.pause()
            state.update { it.copy(paused = true, pausedAt = now) }
        }
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification())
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
        if (live === this) live = null
        release()
        state.update { RecorderStatus(error = it.error) }
        super.onDestroy()
    }

    private fun notification(): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.channel_recording), NotificationManager.IMPORTANCE_LOW)
                .apply {
                    // Silent whatever the user's other settings are.
                    setSound(null, null)
                    enableVibration(false)
                    enableLights(false)
                    setShowBadge(false)
                }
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
        val pause = PendingIntent.getService(
            this,
            3,
            intent(this, ACTION_PAUSE),
            PendingIntent.FLAG_IMMUTABLE
        )
        val paused = state.value.paused
        val stop = PendingIntent.getService(
            this,
            1,
            intent(this, ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_recording)
            .setContentTitle(getString(if (paused) R.string.recording_paused else R.string.recording))
            .setContentIntent(open)
            // The clock stops while paused.
            .setUsesChronometer(!paused)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(
                Notification.Action.Builder(null, getString(if (paused) R.string.resume else R.string.pause), pause)
                    .build()
            )
            .addAction(Notification.Action.Builder(null, getString(R.string.mark_moment), mark).build())
            .addAction(Notification.Action.Builder(null, getString(R.string.stop), stop).build())
            .build()
    }

    companion object {
        private const val ACTION_START = "app.lekha.START"
        private const val ACTION_STOP = "app.lekha.STOP"
        private const val ACTION_MARK = "app.lekha.MARK"
        private const val ACTION_MODE = "app.lekha.MODE"
        private const val ACTION_PAUSE = "app.lekha.PAUSE"
        private const val EXTRA_MODE = "mode"
        private const val CHANNEL = "recording"
        private const val NOTIFICATION_ID = 1
        private const val MAX_WAKE_MILLIS = 6 * 60 * 60 * 1000L

        /** The running service, so the accessibility service can stop it without an Intent. */
        @Volatile
        private var live: RecordingService? = null

        /**
         * Stops a recording that is running. Works from the background, because it needs no
         * Intent: the service is in this same process.
         */
        fun requestStop(): Boolean {
            val service = live ?: return false
            Handler(Looper.getMainLooper()).post { service.finish(null) }
            return true
        }

        private val state = MutableStateFlow(RecorderStatus())
        val status = state.asStateFlow()

        private fun intent(context: Context, action: String) =
            Intent(context, RecordingService::class.java).setAction(action)

        /** Must be called while the app is on screen (an Android rule). */
        fun start(context: Context) {
            context.startForegroundService(intent(context, ACTION_START))
        }

        /** Remembers the mode, and changes it right away if a recording is running. */
        fun setMode(context: Context, mode: RecordingMode) {
            Settings(context).recordingMode = mode
            state.update { it.copy(mode = mode) }
            if (state.value.recording) {
                context.startService(intent(context, ACTION_MODE).putExtra(EXTRA_MODE, mode.id))
            }
        }

        fun mark(context: Context) {
            context.startService(intent(context, ACTION_MARK))
        }

        /** Pauses a running recording, or carries on if it is paused. */
        fun togglePause(context: Context) {
            if (state.value.recording) context.startService(intent(context, ACTION_PAUSE))
        }

        fun stop(context: Context) {
            context.startService(intent(context, ACTION_STOP))
        }
    }
}
