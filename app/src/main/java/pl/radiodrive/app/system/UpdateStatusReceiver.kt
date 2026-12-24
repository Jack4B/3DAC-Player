package pl.radiodrive.app.system

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.launch
import pl.radiodrive.app.RadioDriveApp

/** The system's answer to an update installed by the app itself. */
class UpdateStatusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as RadioDriveApp
        val pending = goAsync()
        app.applicationScope.launch {
            try {
                app.updates.onSessionStatus(intent)
            } finally {
                pending.finish()
            }
        }
    }
}
