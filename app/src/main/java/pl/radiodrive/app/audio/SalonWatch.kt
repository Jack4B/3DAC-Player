package pl.radiodrive.app.audio

import android.content.Context
import android.media.AudioManager
import pl.radiodrive.app.LaunchActions
import pl.radiodrive.app.R
import pl.radiodrive.app.data.BreakTracker
import pl.radiodrive.app.data.SalonMode
import pl.radiodrive.app.data.SalonSettings
import pl.radiodrive.app.util.quietly
import pl.radiodrive.app.work.MaintenanceWorker

/** Salon mode while something plays: the volume cap and the reminder of a break. */
internal class SalonWatch(private val context: Context, private val audioManager: () -> AudioManager?) {
    /** The dryer runs and the sound is corrected for it (set by the service). */
    var active = false
    private var breaks: BreakTracker? = null
    private var breakLimit = 0

    /** Once a second: Salon mode volume cap and break reminder. */
    fun tick(salon: SalonSettings, audible: Boolean) {
        if (active && salon.volumeCapPercent > 0) {
            val am = audioManager()
            if (am != null) {
                quietly {
                    val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                    val cap = SalonMode.volumeCapIndex(salon.volumeCapPercent, max)
                    if (am.getStreamVolume(AudioManager.STREAM_MUSIC) > cap) am.setStreamVolume(AudioManager.STREAM_MUSIC, cap, 0)
                }
            }
        }
        val limit = if (salon.enabled) salon.breakReminderMin else 0
        if (limit != breakLimit) {
            breakLimit = limit
            breaks = if (limit > 0) BreakTracker(limit) else null
        }
        if (breaks?.tick(1_000L, audible && active) == true) {
            MaintenanceWorker.notify(
                context, BREAK_NOTIFICATION_ID,
                context.getString(R.string.salon_break_title),
                context.getString(R.string.salon_break_text, limit),
                open = LaunchActions.openPlayer(context),
                channelId = "salon_break", channelName = "Tryb Salon: przerwy"
            )
        }
    }

    private companion object {
        const val BREAK_NOTIFICATION_ID = 3602
    }
}
