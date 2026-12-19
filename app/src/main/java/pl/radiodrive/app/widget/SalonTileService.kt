package pl.radiodrive.app.widget

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import pl.radiodrive.app.LaunchActions
import pl.radiodrive.app.MainActivity
import pl.radiodrive.app.R
import pl.radiodrive.app.RadioDriveApp
import pl.radiodrive.app.audio.PlaybackEngineBridge
import pl.radiodrive.app.audio.SalonRuntime
import pl.radiodrive.app.data.SalonSettings
import pl.radiodrive.app.util.quietly

/**
 * Quick Settings tile for Salon mode: one tap forces the dryer correction on or off. Until the
 * module is switched on and the headphones are calibrated, the tap opens its settings instead.
 */
class SalonTileService : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var renderJob: Job? = null

    private val prefs get() = (application as RadioDriveApp).preferencesRepository

    override fun onStartListening() {
        super.onStartListening()
        render()
    }

    override fun onClick() {
        super.onClick()
        scope.launch {
            val salon = prefs.extrasFlow.first().salon
            val key = PlaybackEngineBridge.snapshot.value.activeDeviceKey
            if (!salon.enabled || salon.profiles.isEmpty()) {
                openSettings()
                return@launch
            }
            val next = !salon.manualActive
            prefs.updateExtras { it.copy(salon = it.salon.copy(manualActive = next)) }
            draw(salon.copy(manualActive = next), key)
        }
    }

    private fun openSettings() {
        val intent = Intent(this, MainActivity::class.java)
            .setAction(LaunchActions.SALON_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 7, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
        } else {
            startLegacyActivityAndCollapse(intent)
        }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    @Suppress("DEPRECATION")
    private fun startLegacyActivityAndCollapse(intent: Intent) {
        startActivityAndCollapse(intent)
    }

    private fun render() {
        renderJob?.cancel()
        renderJob = scope.launch {
            draw(prefs.extrasFlow.first().salon, PlaybackEngineBridge.snapshot.value.activeDeviceKey)
        }
    }

    private fun draw(salon: SalonSettings, deviceKey: String) {
        val tile = qsTile ?: return
        val calibrated = salon.profileFor(deviceKey) != null
        val on = salon.enabled && (salon.manualActive || (salon.autoDetect && SalonRuntime.dryerDetected.value))
        tile.state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.icon = Icon.createWithResource(this, R.drawable.ic_salon)
        tile.label = getString(R.string.salon_title)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = getString(
                when {
                    !salon.enabled || !calibrated -> R.string.salon_tile_setup
                    on -> R.string.salon_tile_on
                    salon.autoDetect -> R.string.salon_tile_waiting
                    else -> R.string.salon_tile_off
                }
            )
        }
        tile.updateTile()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        fun requestRefresh(context: Context) {
            quietly { requestListeningState(context, ComponentName(context, SalonTileService::class.java)) }
        }
    }
}
