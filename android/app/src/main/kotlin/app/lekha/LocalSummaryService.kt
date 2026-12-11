package app.lekha

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import app.lekha.core.local.LocalNotes
import kotlin.concurrent.thread
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What the on-phone model is doing. [step] counts from 1; [steps] is 0 while the model loads. */
data class LocalStatus(val meetingId: String? = null, val step: Int = 0, val steps: Int = 0) {
    val running get() = meetingId != null
}

/** The outcome of a job, for the screen that asked. It holds the notes text only until it is taken. */
class LocalResult(val meetingId: String, val text: String?, val reason: String)

/** The text to work on. It is handed over in memory, never through an intent or a file. */
class LocalJob(val meetingId: String, val instructions: String, val transcript: String)

/** Writes notes from a transcript with the model on the phone. Nothing leaves the phone. */
class LocalSummaryService : Service() {
    @Volatile
    private var engine: LlamaEngine? = null

    @Volatile
    private var cancelled = false
    private var worker: Thread? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) {
            cancelled = true
            engine?.cancel()
            if (worker == null) stopSelf()
            return START_NOT_STICKY
        }
        val job = pending
        pending = null
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING
        } else {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        }
        startForeground(NOTIFICATION_ID, notification(), type)
        if (job == null || worker != null) {
            if (worker == null) stopSelf()
            return START_NOT_STICKY
        }
        run(job)
        return START_NOT_STICKY
    }

    private fun run(job: LocalJob) {
        cancelled = false
        failure = ""
        state.value = LocalStatus(job.meetingId)
        val main = Handler(Looper.getMainLooper())
        worker = thread(name = "summariser") {
            val wake = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "lekha:summarising")
            wake.acquire(MAX_WAKE_MILLIS)
            // Errors too: running out of memory must not take the app down silently.
            var text: String? = null
            var reason = ""
            try {
                text = summarise(job)
                if (text == null) reason = if (cancelled) "cancelled" else failure
            } catch (error: Throwable) {
                reason = error.javaClass.simpleName
            }
            engine?.close()
            engine = null
            if (wake.isHeld) wake.release()
            main.post {
                worker = null
                state.value = LocalStatus()
                result.value = LocalResult(job.meetingId, text, reason)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    /** The finished notes, or null if cancelled or failed. */
    private fun summarise(job: LocalJob): String? {
        val loaded = LlamaEngine.load(LocalModel.file(this).path, THREADS, CONTEXT)
        if (loaded == null) {
            failure = LlamaEngine.lastError()
            return null
        }
        engine = loaded
        val parts = LocalNotes.parts(job.transcript, loaded::tokens)
        val steps = if (parts.size == 1) 1 else parts.size + 1
        val condensed = mutableListOf<String>()
        if (parts.size > 1) {
            parts.forEachIndexed { index, part ->
                state.value = LocalStatus(job.meetingId, index + 1, steps)
                val notes = loaded.generate(
                    LocalNotes.partPrompt(index + 1, parts.size, part),
                    LocalNotes.PART_REPLY_TOKENS
                )
                if (notes == null || cancelled) {
                    failure = loaded.error()
                    return null
                }
                condensed.add(LocalNotes.clean(notes))
            }
        }
        state.value = LocalStatus(job.meetingId, steps, steps)
        val body = if (parts.size == 1) parts[0] else LocalNotes.join(condensed)
        val prompt = LocalNotes.notesPrompt(job.instructions, body, condensed = parts.size > 1)
        val reply = loaded.generate(prompt, LocalNotes.REPLY_TOKENS)
        if (reply == null) {
            failure = loaded.error()
            return null
        }
        return LocalNotes.clean(reply).ifEmpty { null }
    }

    /** Android limits how long this kind of service may run. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        cancelled = true
        engine?.cancel()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        cancelled = true
        engine?.cancel()
        super.onDestroy()
    }

    private fun notification(): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.channel_summarising), NotificationManager.IMPORTANCE_LOW)
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_recording)
            .setContentTitle(getString(R.string.summarising))
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val ACTION_CANCEL = "app.lekha.CANCEL_SUMMARY"
        private const val CHANNEL = "summarising"
        private const val NOTIFICATION_ID = 3
        private const val MAX_WAKE_MILLIS = 2 * 60 * 60 * 1000L
        private const val THREADS = 4
        private const val CONTEXT = 6144

        @Volatile
        private var pending: LocalJob? = null

        @Volatile
        private var failure = ""

        private val state = MutableStateFlow(LocalStatus())
        val status = state.asStateFlow()

        /** Set when a job ends; the screen that asked takes it with [takeResult]. */
        private val result = MutableStateFlow<LocalResult?>(null)
        val finished = result.asStateFlow()

        fun takeResult(meetingId: String): LocalResult? {
            val current = result.value
            if (current?.meetingId != meetingId) return null
            result.value = null
            return current
        }

        fun start(context: Context, job: LocalJob) {
            pending = job
            result.value = null
            context.startForegroundService(Intent(context, LocalSummaryService::class.java))
        }

        fun cancel(context: Context) {
            context.startService(Intent(context, LocalSummaryService::class.java).setAction(ACTION_CANCEL))
        }
    }
}
