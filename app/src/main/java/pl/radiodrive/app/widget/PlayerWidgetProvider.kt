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
import kotlinx.coroutines.launch
import pl.radiodrive.app.audio.PlaybackEngineBridge
import pl.radiodrive.app.util.quietly

/**
 * 4x1 home-screen widget: title / subtitle + previous, play/pause, next.
 * The 2x2 [PlayerWidgetLargeProvider] shares the state and the control broadcasts.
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
        if (action == ACTION_SALON) {
            toggleSalon(context)
            return
        }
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
            ACTION_BACK30 -> receiver.seekByDelta(-30_000L)
            ACTION_FWD30 -> receiver.seekByDelta(30_000L)
        }
    }

    /** Forces the Salon correction on or off (the playback service re-renders the widget). */
    private fun toggleSalon(context: Context) {
        val app = context.applicationContext as? pl.radiodrive.app.RadioDriveApp ?: return
        val pending = goAsync()
        app.applicationScope.launch {
            try {
                app.preferencesRepository.updateExtras { it.copy(salon = it.salon.copy(manualActive = !it.salon.manualActive)) }
            } finally {
                pending.finish()
            }
        }
    }

    data class WidgetState(
        val title: String = "",
        val subtitle: String = "",
        val isPlaying: Boolean = false,
        val serviceAlive: Boolean = false,
        val artworkPath: String = "",
        /** 0..1000, or -1 when there is no progress to show (live radio). */
        val progressPermille: Int = -1,
        /** Radio: the side buttons change station instead of skipping 30 s. */
        val isRadio: Boolean = false,
        /** Salon mode button on the 2x2 widget: hidden when the module is off, else correction on/off. */
        val salonShown: Boolean = false,
        val salonOn: Boolean = false
    )

    companion object {
        private const val ACTION_TOGGLE = "pl.radiodrive.app.widget.TOGGLE"
        private const val ACTION_NEXT = "pl.radiodrive.app.widget.NEXT"
        private const val ACTION_PREVIOUS = "pl.radiodrive.app.widget.PREVIOUS"
        private const val ACTION_BACK30 = "pl.radiodrive.app.widget.BACK30"
        private const val ACTION_FWD30 = "pl.radiodrive.app.widget.FWD30"
        private const val ACTION_SALON = "pl.radiodrive.app.widget.SALON"
        private val CONTROL_ACTIONS = setOf(ACTION_TOGGLE, ACTION_NEXT, ACTION_PREVIOUS, ACTION_BACK30, ACTION_FWD30)

        @Volatile
        private var lastState = WidgetState()

        @Volatile
        private var lastArt: android.graphics.Bitmap? = null

        /** Pushes [state] to every placed widget. Cheap no-op when no widget is placed. */
        fun update(context: Context, state: WidgetState, artwork: android.graphics.Bitmap? = lastArt) {
            lastState = state
            lastArt = artwork
            val manager = AppWidgetManager.getInstance(context) ?: return
            idsOf(context, manager, PlayerWidgetProvider::class.java)?.let { render(context, manager, it, state) }
            idsOf(context, manager, PlayerWidgetLargeProvider::class.java)?.let { renderLarge(context, manager, it, state, artwork) }
        }

        /** True when a 2x2 widget is placed, so the service only decodes artwork when it is shown. */
        fun hasLargeWidget(context: Context): Boolean =
            AppWidgetManager.getInstance(context)?.let { idsOf(context, it, PlayerWidgetLargeProvider::class.java) } != null

        private fun idsOf(context: Context, manager: AppWidgetManager, cls: Class<*>): IntArray? =
            runCatching { manager.getAppWidgetIds(ComponentName(context, cls)) }.getOrNull()?.takeIf { it.isNotEmpty() }

        internal fun renderLargeFromCache(context: Context, manager: AppWidgetManager, ids: IntArray) =
            renderLarge(context, manager, ids, lastState, lastArt)

        private fun renderLarge(
            context: Context,
            manager: AppWidgetManager,
            ids: IntArray,
            state: WidgetState,
            artwork: android.graphics.Bitmap?
        ) {
            val views = RemoteViews(context.packageName, R.layout.widget_player_large)
            views.setTextViewText(R.id.widget_title, state.title.ifBlank { context.getString(R.string.app_name) })
            views.setTextViewText(
                R.id.widget_subtitle,
                if (state.serviceAlive) state.subtitle else context.getString(R.string.widget_idle_subtitle)
            )
            if (artwork != null) views.setImageViewBitmap(R.id.widget_art, artwork)
            else views.setImageViewResource(R.id.widget_art, R.mipmap.ic_launcher)
            if (state.progressPermille >= 0 && state.serviceAlive) {
                views.setViewVisibility(R.id.widget_progress, android.view.View.VISIBLE)
                views.setProgressBar(R.id.widget_progress, 1000, state.progressPermille.coerceIn(0, 1000), false)
            } else {
                views.setViewVisibility(R.id.widget_progress, android.view.View.INVISIBLE)
            }
            views.setImageViewResource(
                R.id.widget_play_pause,
                if (state.isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play
            )
            views.setContentDescription(
                R.id.widget_play_pause,
                context.getString(if (state.isPlaying) R.string.widget_pause else R.string.widget_play)
            )
            views.setImageViewResource(R.id.widget_back, if (state.isRadio) R.drawable.ic_widget_prev else R.drawable.ic_widget_back30)
            views.setImageViewResource(R.id.widget_forward, if (state.isRadio) R.drawable.ic_widget_next else R.drawable.ic_widget_fwd30)
            views.setContentDescription(R.id.widget_back, context.getString(if (state.isRadio) R.string.widget_prev else R.string.widget_back30))
            views.setContentDescription(R.id.widget_forward, context.getString(if (state.isRadio) R.string.widget_next else R.string.widget_fwd30))

            val openApp = openAppIntent(context)
            views.setOnClickPendingIntent(R.id.widget_root, openApp)
            views.setOnClickPendingIntent(R.id.widget_art, openApp)
            if (state.serviceAlive) {
                views.setOnClickPendingIntent(R.id.widget_play_pause, controlIntent(context, ACTION_TOGGLE, 1))
                views.setOnClickPendingIntent(
                    R.id.widget_back,
                    if (state.isRadio) controlIntent(context, ACTION_PREVIOUS, 3) else controlIntent(context, ACTION_BACK30, 4)
                )
                views.setOnClickPendingIntent(
                    R.id.widget_forward,
                    if (state.isRadio) controlIntent(context, ACTION_NEXT, 2) else controlIntent(context, ACTION_FWD30, 5)
                )
            } else {
                views.setOnClickPendingIntent(R.id.widget_play_pause, openApp)
                views.setOnClickPendingIntent(R.id.widget_back, openApp)
                views.setOnClickPendingIntent(R.id.widget_forward, openApp)
            }
            views.setViewVisibility(R.id.widget_salon, if (state.salonShown) android.view.View.VISIBLE else android.view.View.GONE)
            views.setImageViewResource(R.id.widget_salon, if (state.salonOn) R.drawable.ic_salon else R.drawable.ic_salon_off)
            views.setOnClickPendingIntent(R.id.widget_salon, controlIntent(context, ACTION_SALON, 6))
            quietly { manager.updateAppWidget(ids, views) }
        }

        private fun openAppIntent(context: Context): PendingIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        /** Progress in permille, rounded to 2 % steps so the widget is not redrawn every second. */
        fun progressPermille(positionMs: Long, durationMs: Long): Int {
            if (durationMs <= 0L) return -1
            val permille = (positionMs.coerceIn(0L, durationMs) * 1000L / durationMs).toInt()
            return permille / 20 * 20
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

            val openApp = openAppIntent(context)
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
            quietly { manager.updateAppWidget(ids, views) }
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
