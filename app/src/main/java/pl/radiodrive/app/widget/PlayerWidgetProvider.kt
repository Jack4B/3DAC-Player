package pl.radiodrive.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import pl.radiodrive.app.MainActivity
import pl.radiodrive.app.R
import pl.radiodrive.app.audio.PlaybackEngineBridge

/**
 * 4x1 home-screen widget: title / subtitle + previous, play/pause, next.
 *
 * While the playback service is alive, the buttons send broadcasts back to this provider, which
 * forwards them to the service through [PlaybackEngineBridge.commandReceiver]. When the service
 * is not running every tap simply opens the app (starting a media service from the background is
 * restricted on modern Android, an activity launch from a widget tap is not).
 */
class PlayerWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        render(context, appWidgetManager, appWidgetIds, lastState)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val action = intent.action ?: return
        if (action !in CONTROL_ACTIONS) return
        val receiver = PlaybackEngineBridge.commandReceiver
        if (receiver == null) {
            // Service died since the last render: switch the widget to "open app" mode.
            update(context, lastState.copy(serviceAlive = false, isPlaying = false))
            return
        }
        when (action) {
            ACTION_TOGGLE -> receiver.togglePlayPause()
            ACTION_NEXT -> receiver.skipNext()
            ACTION_PREVIOUS -> receiver.skipPrevious()
        }
    }

    data class WidgetState(
        val title: String = "",
        val subtitle: String = "",
        val isPlaying: Boolean = false,
        val serviceAlive: Boolean = false
    )

    companion object {
        private const val ACTION_TOGGLE = "pl.radiodrive.app.widget.TOGGLE"
        private const val ACTION_NEXT = "pl.radiodrive.app.widget.NEXT"
        private const val ACTION_PREVIOUS = "pl.radiodrive.app.widget.PREVIOUS"
        private val CONTROL_ACTIONS = setOf(ACTION_TOGGLE, ACTION_NEXT, ACTION_PREVIOUS)

        @Volatile
        private var lastState = WidgetState()

        /** Pushes [state] to every placed widget. Cheap no-op when no widget is placed. */
        fun update(context: Context, state: WidgetState) {
            lastState = state
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = runCatching {
                manager.getAppWidgetIds(ComponentName(context, PlayerWidgetProvider::class.java))
            }.getOrNull() ?: return
            if (ids.isEmpty()) return
            render(context, manager, ids, state)
        }

        private fun render(context: Context, manager: AppWidgetManager, ids: IntArray, state: WidgetState) {
            val views = RemoteViews(context.packageName, R.layout.widget_player)
            views.setTextViewText(
                R.id.widget_title,
                state.title.ifBlank { context.getString(R.string.app_name) }
            )
            views.setTextViewText(
                R.id.widget_subtitle,
                if (state.serviceAlive) state.subtitle else context.getString(R.string.widget_idle_subtitle)
            )
            views.setImageViewResource(
                R.id.widget_play_pause,
                if (state.isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play
            )
            views.setContentDescription(
                R.id.widget_play_pause,
                context.getString(if (state.isPlaying) R.string.widget_pause else R.string.widget_play)
            )

            val openApp = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, openApp)
            if (state.serviceAlive) {
                views.setOnClickPendingIntent(R.id.widget_play_pause, controlIntent(context, ACTION_TOGGLE, 1))
                views.setOnClickPendingIntent(R.id.widget_next, controlIntent(context, ACTION_NEXT, 2))
                views.setOnClickPendingIntent(R.id.widget_prev, controlIntent(context, ACTION_PREVIOUS, 3))
            } else {
                views.setOnClickPendingIntent(R.id.widget_play_pause, openApp)
                views.setOnClickPendingIntent(R.id.widget_next, openApp)
                views.setOnClickPendingIntent(R.id.widget_prev, openApp)
            }
            runCatching { manager.updateAppWidget(ids, views) }
        }

        private fun controlIntent(context: Context, action: String, requestCode: Int): PendingIntent =
            PendingIntent.getBroadcast(
                context,
                requestCode,
                Intent(context, PlayerWidgetProvider::class.java).setAction(action),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
    }
}
