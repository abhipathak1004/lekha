package app.lekha

import android.app.PendingIntent
import android.app.StatusBarManager
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.RemoteViews
import app.lekha.core.today.buildToday
import java.time.LocalDate

private const val ACTION_RECORD = "app.lekha.RECORD"
private const val ACTION_ADD_TASK = "app.lekha.ADD_TASK"

/** The home-screen widget: record, add a task, and today's picks. */
object Widgets {
    /** Redraw every widget. Call after anything that changes today's picks. */
    fun update(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        val ids = manager.getAppWidgetIds(ComponentName(context, LekhaWidget::class.java))
        if (ids.isNotEmpty()) manager.updateAppWidget(ids, build(context))
    }

    /** Ask the launcher to offer adding the widget. `false` if it cannot. */
    fun requestPin(context: Context): Boolean {
        val manager = AppWidgetManager.getInstance(context)
        return manager.isRequestPinAppWidgetSupported &&
            manager.requestPinAppWidget(ComponentName(context, LekhaWidget::class.java), null, null)
    }

    private fun build(context: Context): RemoteViews {
        val picks = buildToday(Database.get(context).tasks(), LocalDate.now()).picks.filter { !it.done }
        val views = RemoteViews(context.packageName, R.layout.widget_lekha)
        views.setOnClickPendingIntent(R.id.widget_record, open(context, ACTION_RECORD, 1))
        views.setOnClickPendingIntent(R.id.widget_add, open(context, ACTION_ADD_TASK, 2))
        views.setOnClickPendingIntent(R.id.widget_picks, open(context, ACTION_ADD_TASK, 3))
        val lines = listOf(R.id.widget_pick1, R.id.widget_pick2, R.id.widget_pick3)
        lines.forEachIndexed { index, id ->
            val text = picks.getOrNull(index)?.let { "\u2610  ${it.text}" }
                ?: if (index == 0) context.getString(R.string.widget_nothing_picked) else null
            views.setTextViewText(id, text.orEmpty())
            views.setViewVisibility(id, if (text == null) android.view.View.GONE else android.view.View.VISIBLE)
        }
        return views
    }

    private fun open(context: Context, action: String, code: Int) = PendingIntent.getActivity(
        context,
        code,
        Intent(context, MainActivity::class.java).setAction(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )
}

class LekhaWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        Widgets.update(context)
    }
}

/** A quick-settings tile: tap to record, tap again to stop. */
class RecordTileService : TileService() {
    override fun onStartListening() {
        val recording = RecordingService.status.value.recording
        qsTile?.apply {
            state = if (recording) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            label = getString(if (recording) R.string.recording else R.string.shortcut_record)
            icon = Icon.createWithResource(this@RecordTileService, R.drawable.ic_mic)
            updateTile()
        }
    }

    override fun onClick() {
        if (RecordingService.status.value.recording) {
            RecordingService.stop(this)
            return
        }
        // Recording needs the screen open, so this opens the app and starts there.
        val open = PendingIntent.getActivity(
            this,
            4,
            Intent(this, MainActivity::class.java).setAction(ACTION_RECORD).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        unlockAndRun { startActivityAndCollapse(open) }
    }

    companion object {
        /** Ask Android to offer adding the tile to quick settings. */
        fun requestAdd(context: Context, onResult: (Boolean) -> Unit) {
            context.getSystemService(StatusBarManager::class.java).requestAddTileService(
                ComponentName(context, RecordTileService::class.java),
                context.getString(R.string.shortcut_record),
                Icon.createWithResource(context, R.drawable.ic_mic),
                context.mainExecutor
            ) { result -> onResult(result != StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED) }
        }
    }
}
