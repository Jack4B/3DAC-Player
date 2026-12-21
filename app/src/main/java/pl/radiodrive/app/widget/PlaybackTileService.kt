package pl.radiodrive.app.widget

import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import pl.radiodrive.app.LaunchActions
import pl.radiodrive.app.R
import pl.radiodrive.app.audio.PlaybackEngineBridge
import pl.radiodrive.app.util.quietly

/**
 * Quick Settings tile: play / pause. With the playback service alive the tap goes straight to it;
 * otherwise the app is opened with [LaunchActions.RESUME], which restores and starts the last session
 * (a tile tap may launch an activity, but not start a media service from the background).
 */
class PlaybackTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        render()
    }

    override fun onClick() {
        super.onClick()
        val receiver = PlaybackEngineBridge.commandReceiver
        if (receiver != null) {
            receiver.togglePlayPause()
            render()
            return
        }
        openApp(LaunchActions.RESUME)
    }

    private fun render() {
        val tile = qsTile ?: return
        val snap = PlaybackEngineBridge.snapshot.value
        val alive = PlaybackEngineBridge.commandReceiver != null
        val playing = alive && snap.isPlaying
        tile.state = if (playing) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.icon = Icon.createWithResource(this, if (playing) R.drawable.ic_widget_pause else R.drawable.ic_widget_play)
        tile.label = getString(R.string.app_name)
        tile.contentDescription = getString(if (playing) R.string.widget_pause else R.string.widget_play)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val title = snap.liveTitle.ifBlank { snap.currentStation?.name.orEmpty() }
            tile.subtitle = if (alive && title.isNotBlank()) title else getString(R.string.tile_subtitle_idle)
        }
        tile.updateTile()
    }

    companion object {
        /** Asks the system to refresh the tile (it calls onStartListening when it is visible). */
        fun requestRefresh(context: Context) {
            quietly {
                requestListeningState(context, ComponentName(context, PlaybackTileService::class.java))
            }
        }
    }
}
