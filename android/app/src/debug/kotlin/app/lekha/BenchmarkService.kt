package app.lekha

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import app.lekha.core.Wav
import app.lekha.core.audioChunks
import java.io.File
import java.util.Locale
import kotlin.concurrent.thread

/**
 * Times the speech model on the newest recording with a chosen thread count.
 * Writes numbers only, never transcript text. See `tools/benchmark.sh`.
 */
class BenchmarkService : Service() {
    private var busy = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING
        } else {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        }
        startForeground(NOTIFICATION_ID, notification(), type)
        if (busy) return START_NOT_STICKY
        busy = true

        val name = intent?.getStringExtra("name")?.filter { it.isLetterOrDigit() || it == '-' } ?: "run"
        val threads = intent?.getIntExtra("threads", 4) ?: 4
        val provider = intent?.getStringExtra("provider") ?: "cpu"
        val chunks = intent?.getIntExtra("chunks", 2) ?: 2

        thread(name = "benchmark") {
            val power = getSystemService(PowerManager::class.java)
            val wake = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "lekha:benchmark")
            wake.acquire(WAKE_MILLIS)
            val result = runCatching { measure(threads, provider, chunks) }
                .getOrElse { """"error": "${it.javaClass.simpleName}"""" }
            val folder = File(filesDir, "bench").apply { mkdirs() }
            File(folder, "$name.json").writeText("""{"threads": $threads, "provider": "$provider", $result}""")
            if (wake.isHeld) wake.release()
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun measure(threads: Int, provider: String, count: Int): String {
        val recording = checkNotNull(Recordings.list(this, null).firstOrNull()) { "no recording" }
        // Cut the audio before timing starts.
        val pieces = audioChunks(recording).filterNot { it.silent }.take(count).toList()
        val power = getSystemService(PowerManager::class.java)
        val screenAtStart = power.isInteractive
        val begun = SystemClock.elapsedRealtime()
        Whisper(SpeechModel.folder(this), threads, provider).use { whisper ->
            val loaded = SystemClock.elapsedRealtime()
            val times = pieces.map {
                val start = SystemClock.elapsedRealtime()
                whisper.transcribe(it.samples, Wav.SAMPLE_RATE)
                (SystemClock.elapsedRealtime() - start) / 1000.0
            }
            val audio = pieces.sumOf { it.samples.size }.toDouble() / Wav.SAMPLE_RATE
            return String.format(
                Locale.ROOT,
                """"load_s": %.1f, "audio_s": %.1f, "chunk_s": [%s], "rtf": %.2f, "screen_on": [%b, %b], "thermal": %d""",
                (loaded - begun) / 1000.0,
                audio,
                times.joinToString { String.format(Locale.ROOT, "%.1f", it) },
                times.sum() / audio,
                screenAtStart,
                power.isInteractive,
                power.currentThermalStatus
            )
        }
    }

    private fun notification(): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Benchmark", NotificationManager.IMPORTANCE_LOW)
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_recording)
            .setContentTitle("Measuring speech model speed")
            .build()
    }

    private companion object {
        const val CHANNEL = "benchmark"
        const val NOTIFICATION_ID = 3
        const val WAKE_MILLIS = 30 * 60 * 1000L
    }
}
