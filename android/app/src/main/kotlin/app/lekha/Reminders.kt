package app.lekha

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.lekha.core.notes.Task
import app.lekha.core.today.buildToday
import app.lekha.core.today.dailyIsDue
import app.lekha.core.today.nextAlarm
import app.lekha.core.today.tomorrowAt
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

private const val CHANNEL = "reminders"
private const val ACTION_ALARM = "app.lekha.REMINDER_ALARM"
private const val ACTION_DONE = "app.lekha.TASK_DONE"
private const val ACTION_HOUR = "app.lekha.TASK_HOUR"
private const val ACTION_TOMORROW = "app.lekha.TASK_TOMORROW"
private const val EXTRA_TASK = "task"
private const val MORNING_ID = 1001
private const val EVENING_ID = 1002
private const val MORE_ID = 1003
private const val TASK_ID_BASE = 2000
private const val MAX_SEPARATE = 3
const val EXTRA_PAGE = "page"

/**
 * Reminders: one inexact alarm set for whichever comes first of the two daily
 * nudges and any reminder on a task. Inexact alarms need no special permission and
 * can be a few minutes late, which suits reminders.
 */
object Reminders {
    /** Set, move or cancel the single alarm. Call after anything that changes a reminder. */
    fun reschedule(context: Context) {
        val settings = Settings(context)
        val tasks = Database.get(context).tasks()
            .filter { !it.done && !it.dropped }
            .mapNotNull { it.remindAt }
        val manager = context.getSystemService(AlarmManager::class.java)
        val pending = alarmIntent(context)
        val next = nextAlarm(LocalDateTime.now(), settings.dailyReminders(), tasks)
        if (next == null) {
            manager.cancel(pending)
        } else {
            val millis = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pending)
        }
    }

    private fun alarmIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context,
        0,
        Intent(context, ReminderReceiver::class.java).setAction(ACTION_ALARM),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    /** The alarm went off: post what is due, then set the next one. */
    internal fun fire(context: Context) {
        val settings = Settings(context)
        val database = Database.get(context)
        val now = LocalDateTime.now()
        val today = now.toLocalDate()
        val tasks = database.tasks()

        val due = tasks.filter { task ->
            !task.done && !task.dropped && task.remindAt?.isAfter(now) == false
        }
        due.forEach { database.setRemind(it.id, null) }
        due.take(MAX_SEPARATE).forEach { post(context, taskNotification(context, it), TASK_ID_BASE + it.id.toInt()) }
        if (due.size > MAX_SEPARATE) {
            val more = context.resources.getQuantityString(
                R.plurals.more_reminders,
                due.size - MAX_SEPARATE,
                due.size - MAX_SEPARATE
            )
            post(context, plain(context, more, context.getString(R.string.tap_to_open_today)), MORE_ID)
        }

        val plan = buildToday(tasks, today)
        val daily = settings.dailyReminders()
        if (dailyIsDue(now, daily.morning, settings.lastPosted("morning"))) {
            settings.setLastPosted("morning", today)
            morning(context, plan.picks, plan.suggestions.size + plan.decisions.size)
        }
        if (dailyIsDue(now, daily.evening, settings.lastPosted("evening"))) {
            settings.setLastPosted("evening", today)
            val open = plan.picks.size + plan.decisions.size
            if (open > 0) {
                val title = context.getString(R.string.evening_title)
                val text = context.resources.getQuantityString(R.plurals.evening_text, open, open)
                post(context, plain(context, title, text), EVENING_ID)
            }
        }
        reschedule(context)
    }

    private fun morning(context: Context, picks: List<Task>, waiting: Int) {
        val (title, text) = when {
            picks.isNotEmpty() -> {
                val first = picks.first().text
                context.getString(R.string.morning_planned) to
                    context.resources.getQuantityString(
                        R.plurals.morning_planned_text,
                        picks.size - 1,
                        first,
                        picks.size - 1
                    )
            }

            waiting > 0 -> context.getString(R.string.morning_plan) to
                context.resources.getQuantityString(R.plurals.morning_plan_text, waiting, waiting)

            // Nothing to plan: stay quiet rather than nag.
            else -> return
        }
        post(context, plain(context, title, text), MORNING_ID)
    }

    private fun builder(context: Context): Notification.Builder {
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(
                CHANNEL,
                context.getString(R.string.channel_reminders),
                NotificationManager.IMPORTANCE_DEFAULT
            )
        )
        return Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_recording)
            .setAutoCancel(true)
            .setContentIntent(openToday(context))
    }

    private fun plain(context: Context, title: String, text: String): Notification =
        builder(context).setContentTitle(title).setContentText(text).build()

    private fun taskNotification(context: Context, task: Task): Notification {
        fun action(label: Int, name: String, offset: Int) = Notification.Action.Builder(
            null,
            context.getString(label),
            PendingIntent.getBroadcast(
                context,
                task.id.toInt() * 10 + offset,
                Intent(context, TaskActionReceiver::class.java).setAction(name).putExtra(EXTRA_TASK, task.id),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
        ).build()
        return builder(context)
            .setContentTitle(task.text)
            .setContentText(context.getString(R.string.reminder_text))
            .addAction(action(R.string.action_done, ACTION_DONE, 1))
            .addAction(action(R.string.action_hour, ACTION_HOUR, 2))
            .addAction(action(R.string.action_tomorrow, ACTION_TOMORROW, 3))
            .build()
    }

    private fun openToday(context: Context): PendingIntent = PendingIntent.getActivity(
        context,
        7,
        Intent(
            context,
            MainActivity::class.java
        ).putExtra(EXTRA_PAGE, "today").addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun post(context: Context, notification: Notification, id: Int) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (manager.areNotificationsEnabled()) manager.notify(id, notification)
    }

    internal fun act(context: Context, action: String, taskId: Long) {
        val database = Database.get(context)
        val now = LocalDateTime.now()
        when (action) {
            ACTION_DONE -> database.setDone(taskId, true)

            ACTION_HOUR -> database.setRemind(taskId, now.plusHours(1))

            ACTION_TOMORROW -> {
                val morning = Settings(context).dailyReminders().morning
                database.setRemind(taskId, tomorrowAt(now, morning))
                database.setPlan(taskId, null)
            }
        }
        context.getSystemService(NotificationManager::class.java).cancel(TASK_ID_BASE + taskId.toInt())
        reschedule(context)
        Widgets.update(context)
    }

    internal fun today(): LocalDate = LocalDate.now()
}

/** Wakes up for the alarm, and sets it again after a restart or an update. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_ALARM) Reminders.fire(context) else Reminders.reschedule(context)
    }
}

/** The Done, one hour and Tomorrow buttons on a reminder. */
class TaskActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(EXTRA_TASK, -1)
        val action = intent.action
        if (id >= 0 && action != null) Reminders.act(context, action, id)
    }
}
