package pl.radiodrive.app.widget

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.TileService
import pl.radiodrive.app.MainActivity

/** Opens the app with a [pl.radiodrive.app.LaunchActions] action and closes the Quick Settings panel. */
internal fun TileService.openApp(action: String) {
    val intent = Intent(this, MainActivity::class.java)
        .setAction(action)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        startActivityAndCollapse(
            PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        )
    } else {
        startLegacyActivityAndCollapse(intent)
    }
}

@SuppressLint("StartActivityAndCollapseDeprecated")
@Suppress("DEPRECATION")
private fun TileService.startLegacyActivityAndCollapse(intent: Intent) {
    startActivityAndCollapse(intent)
}
