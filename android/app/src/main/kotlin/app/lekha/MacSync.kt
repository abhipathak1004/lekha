package app.lekha

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import app.lekha.core.mac.MacLink
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val TAG = "LekhaMac"
private const val CHANNEL = "mac_notes"
private const val CHANNEL_QUIET = "mac_notes_quiet"
private const val NOTIFY_ID = 1002
private const val CONNECT_MILLIS = 15_000
private const val LOCAL_CONNECT_MILLIS = 2_500
private const val READ_MILLIS = 60_000
private const val UPLOAD_READ_MILLIS = 10 * 60_000
private const val MAX_ATTEMPTS = 20

/**
 * Sending recordings to the developer's own Mac over Tailscale, and fetching what comes back.
 * Only runs when "Send recordings to my Mac" is on. The token and transcript text are never logged.
 */
object MacSync {
    private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** After a recording ends, or when the user asks to send one again. */
    fun send(context: Context, recording: File) {
        val settings = Settings(context)
        if (!settings.macReady()) return
        val id = recording.nameWithoutExtension
        if (!MacLink.isValidId(id)) return
        Database.get(context).setMacJob(id, "sending")
        if (Database.get(context).projectOf(id) != null) sendContext(context, id)
        val work = OneTimeWorkRequestBuilder<MacUploadWorker>()
            .setConstraints(network)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .setInputData(workDataOf(MacUploadWorker.FILE to recording.absolutePath))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("mac-upload-$id", ExistingWorkPolicy.REPLACE, work)
    }

    /**
     * Tells the Mac which project a recording belongs to and what the user wrote about it, so the notes
     * are written with that background. Sent again whenever the meeting is filed under another project.
     */
    fun sendContext(context: Context, meetingId: String) {
        if (!Settings(context).macReady() || !MacLink.isValidId(meetingId)) return
        val work = OneTimeWorkRequestBuilder<MacContextWorker>()
            .setConstraints(network)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .setInputData(workDataOf(MacContextWorker.ID to meetingId))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("mac-context-$meetingId", ExistingWorkPolicy.REPLACE, work)
    }

    /** Ask the Mac for finished notes now (on opening the app, and soon after an upload). */
    fun fetchNow(context: Context, delaySeconds: Long = 0) {
        if (!Settings(context).macReady()) return
        val work = OneTimeWorkRequestBuilder<MacFetchWorker>()
            .setConstraints(network)
            .setInitialDelay(delaySeconds, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("mac-fetch-now", ExistingWorkPolicy.REPLACE, work)
    }

    /** Every 15 minutes while the setting is on; nothing is scheduled while it is off. */
    fun schedule(context: Context) {
        val manager = WorkManager.getInstance(context)
        if (Settings(context).macReady()) {
            val work = PeriodicWorkRequestBuilder<MacFetchWorker>(15, TimeUnit.MINUTES)
                .setConstraints(network)
                .build()
            manager.enqueueUniquePeriodicWork("mac-fetch", ExistingPeriodicWorkPolicy.UPDATE, work)
        } else {
            manager.cancelUniqueWork("mac-fetch")
        }
    }

    /** Which way to the Mac worked: its base address and whether it is the home-network one. */
    internal class Route(val base: String, val local: Boolean)

    /**
     * The home-network address is tried first, then Tailscale. An address is used only after it has
     * answered a fresh challenge that only the Mac, holding the token, can answer; until then neither
     * the token nor any audio is sent to it.
     */
    internal fun route(settings: Settings): Route? {
        val token = settings.macToken() ?: return null
        val candidates = listOfNotNull(
            settings.macLocalAddress()?.let { Route(it.baseUrl, true) },
            settings.mac()?.let { Route(it.baseUrl, false) }
        )
        for (candidate in candidates) {
            val nonce = UUID.randomUUID().toString().replace("-", "")
            val connection = try {
                URL("${candidate.base}/v1/hello?nonce=$nonce").openConnection() as HttpURLConnection
            } catch (_: IOException) {
                continue
            }
            try {
                connection.connectTimeout = if (candidate.local) LOCAL_CONNECT_MILLIS else CONNECT_MILLIS
                connection.readTimeout = READ_MILLIS
                connection.instanceFollowRedirects = false
                if (connection.responseCode != 200) continue
                val body = connection.inputStream.bufferedReader().use { it.readText() }
                if (MacLink.verifyHello(body, token, nonce)) return candidate
            } catch (_: IOException) {
                // Not reachable this way; try the next.
            } finally {
                connection.disconnect()
            }
        }
        return null
    }

    /** Null if the Mac cannot be reached or proved to be the Mac. */
    internal fun connect(settings: Settings, path: String, method: String): HttpURLConnection? {
        val token = settings.macToken() ?: return null
        val route = route(settings) ?: return null
        val connection = URL(route.base + path).openConnection() as HttpURLConnection
        connection.requestMethod = method
        connection.connectTimeout = CONNECT_MILLIS
        connection.readTimeout = READ_MILLIS
        // A redirect must not carry the token somewhere else.
        connection.instanceFollowRedirects = false
        connection.setRequestProperty("Authorization", "Bearer $token")
        return connection
    }

    /** For the Settings "Test" button: which way reached the Mac, as a message resource. */
    suspend fun test(context: Context): Int = withContext(Dispatchers.IO) {
        val settings = Settings(context)
        if (settings.macToken() == null || (settings.mac() == null && settings.macLocalAddress() == null)) {
            return@withContext R.string.mac_test_incomplete
        }
        when (route(settings)?.local) {
            true -> R.string.mac_test_ok_local
            false -> R.string.mac_test_ok_tailscale
            null -> R.string.mac_test_failed
        }
    }

    internal fun notifyReady(context: Context, count: Int) {
        val manager = context.getSystemService(NotificationManager::class.java)
        // Quiet recording: no sound and no pop-up over what the user is doing.
        val quiet = Settings(context).quiet
        val channel = if (quiet) CHANNEL_QUIET else CHANNEL
        manager.createNotificationChannel(
            NotificationChannel(
                channel,
                context.getString(R.string.channel_mac),
                if (quiet) NotificationManager.IMPORTANCE_LOW else NotificationManager.IMPORTANCE_DEFAULT
            )
        )
        val open = PendingIntent.getActivity(
            context,
            NOTIFY_ID,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        manager.notify(
            NOTIFY_ID,
            android.app.Notification.Builder(context, channel)
                .setSmallIcon(R.drawable.ic_stat_recording)
                .setContentTitle(context.getString(R.string.mac_notes_ready))
                .setContentText(context.resources.getQuantityString(R.plurals.mac_notes_ready_text, count, count))
                .setAutoCancel(true)
                .setContentIntent(open)
                .build()
        )
    }
}

class MacUploadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val settings = Settings(applicationContext)
        val file = File(inputData.getString(FILE).orEmpty())
        val id = file.nameWithoutExtension
        val database = Database.get(applicationContext)
        if (!settings.macReady()) return@withContext Result.success()
        if (!file.exists()) {
            database.setMacJob(id, "failed", "the recording is gone")
            return@withContext Result.failure()
        }
        val title = database.titles()[id].orEmpty().take(100)
        val connection = try {
            MacSync.connect(settings, "/v1/recordings/$id?title=${java.net.URLEncoder.encode(title, "UTF-8")}", "PUT")
        } catch (_: IOException) {
            null
        } ?: return@withContext Result.retry()
        try {
            connection.doOutput = true
            connection.readTimeout = UPLOAD_READ_MILLIS
            connection.setFixedLengthStreamingMode(file.length())
            connection.setRequestProperty("Content-Type", "audio/wav")
            file.inputStream().use { input -> connection.outputStream.use { input.copyTo(it) } }
            when (val code = connection.responseCode) {
                200, 202 -> {
                    database.setMacJob(id, "on_mac")
                    // The Mac needs time; ask for the result a little later.
                    MacSync.fetchNow(applicationContext, delaySeconds = 60)
                    Result.success()
                }

                // The token is wrong, the id or file was refused, or the file is too large: retrying will not help.
                400, 401, 413 -> {
                    database.setMacJob(id, "failed", "the Mac refused it ($code)")
                    Result.failure()
                }

                else -> retryOrGiveUp(database, id, "the Mac answered $code")
            }
        } catch (error: IOException) {
            Log.w(TAG, "upload failed: ${error.javaClass.simpleName}")
            retryOrGiveUp(database, id, "could not reach the Mac")
        } finally {
            connection.disconnect()
        }
    }

    private fun retryOrGiveUp(database: Database, id: String, reason: String): Result =
        if (runAttemptCount >= MAX_ATTEMPTS) {
            database.setMacJob(id, "failed", reason)
            Result.failure()
        } else {
            Result.retry()
        }

    companion object {
        const val FILE = "file"
    }
}

/** Sends a recording's project name and background to the Mac. The text is never logged. */
class MacContextWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val settings = Settings(applicationContext)
        if (!settings.macReady()) return@withContext Result.success()
        val id = inputData.getString(ID).orEmpty()
        val project = Database.get(applicationContext).projectOf(id)
        val body = org.json.JSONObject()
            .put("project", project?.name.orEmpty())
            .put("context", project?.context.orEmpty())
            .toString()
            .toByteArray(Charsets.UTF_8)
        val connection = try {
            MacSync.connect(settings, "/v1/recordings/$id/context", "PUT")
        } catch (_: IOException) {
            null
        } ?: return@withContext retryOrStop()
        try {
            connection.doOutput = true
            connection.setFixedLengthStreamingMode(body.size)
            connection.setRequestProperty("Content-Type", "application/json")
            connection.outputStream.use { it.write(body) }
            when (connection.responseCode) {
                200, 202, 204 -> Result.success()

                // Wrong token, a refused id, or a Mac that does not know this yet: retrying will not help.
                400, 401, 404, 405 -> Result.failure()

                else -> retryOrStop()
            }
        } catch (error: IOException) {
            Log.w(TAG, "context upload failed: ${error.javaClass.simpleName}")
            retryOrStop()
        } finally {
            connection.disconnect()
        }
    }

    private fun retryOrStop(): Result = if (runAttemptCount >= MAX_ATTEMPTS) Result.failure() else Result.retry()

    companion object {
        const val ID = "id"
    }
}

class MacFetchWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val settings = Settings(applicationContext)
        if (!settings.macReady()) return@withContext Result.success()
        val database = Database.get(applicationContext)
        val since = settings.macSince
        val connection = try {
            MacSync.connect(settings, "/v1/results?since=$since", "GET")
        } catch (_: IOException) {
            null
        } ?: return@withContext Result.retry()
        val body = try {
            if (connection.responseCode != 200) return@withContext Result.retry()
            connection.inputStream.bufferedReader().use { it.readText() }
        } catch (error: IOException) {
            Log.w(TAG, "fetch failed: ${error.javaClass.simpleName}")
            return@withContext Result.retry()
        } finally {
            connection.disconnect()
        }
        val answer = MacLink.parseResults(body) ?: return@withContext Result.retry()
        var ready = 0
        for (result in answer.results) {
            // Only recordings this phone sent, and not ones already reviewed.
            val known = database.macJob(result.id) ?: continue
            if (known.status == "reviewed" || known.status == "ready") continue
            if (result.transcript.isNotBlank()) {
                val target = Transcripts.text(applicationContext, File("${result.id}.wav"))
                if (!target.exists()) {
                    target.writeText(result.transcript)
                    SearchIndex.markStale()
                }
            }
            if (result.done) {
                database.setMacJob(result.id, "ready", notes = result.notesText)
                ready++
            } else {
                database.setMacJob(result.id, "failed", result.error.ifBlank { "the Mac could not finish" })
            }
        }
        answer.results.maxOfOrNull { it.finished }?.let { settings.macSince = it }
        if (ready > 0) MacSync.notifyReady(applicationContext, ready)
        Result.success()
    }
}
