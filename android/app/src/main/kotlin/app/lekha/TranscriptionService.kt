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
import android.os.SystemClock
import app.lekha.core.Wav
import app.lekha.core.audioChunks
import app.lekha.core.collapseRepeats
import java.io.File
import java.util.Locale
import kotlin.concurrent.thread
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class TranscriptionStatus(
    val file: File? = null,
    val secondsDone: Long = 0,
    val secondsTotal: Long = 0,
    val failed: Boolean = false
) {
    val running get() = file != null
}

/** Transcribes one recording at a time, and keeps going with the screen off. */
class TranscriptionService : Service() {
    @Volatile
    private var cancelled = false
    private var worker: Thread? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) {
            cancelled = true
            if (worker == null) stopSelf()
            return START_NOT_STICKY
        }
        val path = intent?.getStringExtra(EXTRA_PATH)
        if (path == null) {
            stopSelf()
        } else {
            start(File(path))
        }
        return START_NOT_STICKY
    }

    private fun start(recording: File) {
        // Android requires this for every startForegroundService call.
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING
        } else {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        }
        startForeground(NOTIFICATION_ID, notification(), type)
        if (worker != null) return

        cancelled = false
        state.value = TranscriptionStatus(recording, secondsTotal = Wav.durationSeconds(recording))
        val main = Handler(Looper.getMainLooper())
        worker = thread(name = "transcriber") {
            val wake = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "lekha:transcribing")
            wake.acquire(MAX_WAKE_MILLIS)
            // Errors too: running out of memory must not take the app down silently.
            val failed = runCatching { transcribe(recording) }.isFailure
            if (wake.isHeld) wake.release()
            main.post {
                worker = null
                state.value = TranscriptionStatus(failed = failed && !cancelled)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    private fun transcribe(recording: File) {
        val begun = SystemClock.elapsedRealtime()
        Whisper(SpeechModel.folder(this), THREADS).use { whisper ->
            val loaded = SystemClock.elapsedRealtime()
            val lines = mutableListOf<String>()
            for (chunk in audioChunks(recording)) {
                if (cancelled) return
                if (!chunk.silent) {
                    val text = collapseRepeats(whisper.transcribe(chunk.samples, Wav.SAMPLE_RATE))
                    if (text.isNotEmpty()) lines.add("[${clock(chunk.startSeconds)}] $text")
                }
                val done = (chunk.startSeconds + chunk.samples.size.toDouble() / Wav.SAMPLE_RATE).toLong()
                state.update { it.copy(secondsDone = done) }
            }
            // The recording may have been deleted while we worked.
            if (cancelled || !recording.exists()) return
            writeStats(recording, loaded - begun, SystemClock.elapsedRealtime() - loaded)
            val target = Transcripts.text(this, recording)
            val partial = File(target.path + ".part")
            partial.writeText(lines.joinToString("\n"))
            check(partial.renameTo(target)) { "could not save the transcript" }
            SearchIndex.markStale()
        }
    }

    private fun writeStats(recording: File, loadMillis: Long, workMillis: Long) {
        val audio = (recording.length() - Wav.HEADER_BYTES) / (Wav.SAMPLE_RATE * 2.0)
        Transcripts.stats(this, recording).writeText(
            String.format(
                Locale.ROOT,
                """{"audio_s": %.1f, "load_s": %.1f, "transcribe_s": %.1f, "rtf": %.2f, "peak_rss_mb": %d, "threads": %d}""",
                audio,
                loadMillis / 1000.0,
                workMillis / 1000.0,
                workMillis / 1000.0 / audio.coerceAtLeast(0.1),
                peakMemoryMegabytes(),
                THREADS
            )
        )
    }

    /** Peak resident memory of the app since it started. */
    private fun peakMemoryMegabytes(): Long = File("/proc/self/status")
        .useLines { lines -> lines.firstOrNull { it.startsWith("VmHWM:") } }
        ?.filter(Char::isDigit)
        ?.toLongOrNull()
        ?.div(1024) ?: 0

    private fun clock(seconds: Double): String {
        val whole = seconds.toLong()
        return String.format(Locale.ROOT, "%02d:%02d", whole / 60, whole % 60)
    }

    /** Android limits how long this kind of service may run. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        cancelled = true
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        cancelled = true
        super.onDestroy()
    }

    private fun notification(): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.channel_transcribing), NotificationManager.IMPORTANCE_LOW)
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_recording)
            .setContentTitle(getString(R.string.transcribing))
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val ACTION_CANCEL = "app.lekha.CANCEL_TRANSCRIPTION"
        private const val EXTRA_PATH = "path"
        private const val CHANNEL = "transcribing"
        private const val NOTIFICATION_ID = 2
        private const val MAX_WAKE_MILLIS = 6 * 60 * 60 * 1000L

        /** The OnePlus 11 has five fast cores; leave one free. */
        private const val THREADS = 4

        private val state = MutableStateFlow(TranscriptionStatus())
        val status = state.asStateFlow()

        fun start(context: Context, recording: File) {
            context.startForegroundService(
                Intent(context, TranscriptionService::class.java).putExtra(EXTRA_PATH, recording.path)
            )
        }

        fun cancel(context: Context) {
            context.startService(Intent(context, TranscriptionService::class.java).setAction(ACTION_CANCEL))
        }
    }
}
