package pl.radiodrive.app.widget

import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import pl.radiodrive.app.LaunchActions
import pl.radiodrive.app.R
import pl.radiodrive.app.audio.PlaybackEngineBridge
import pl.radiodrive.app.data.PodcastCodec
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.util.quietly

/**
 * Quick Settings tile "Słuchaj dalej": starts the podcasts, also over the radio or music, and pauses
 * or resumes the episode in the player. With the player closed it opens the app, which starts them
 * (like [PlaybackTileService], a tile cannot count on starting sound from the background).
 */
class ListenNextTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        render()
    }

    override fun onClick() {
        super.onClick()
        val receiver = PlaybackEngineBridge.commandReceiver
        if (receiver != null) receiver.toggleListenNext() else openApp(LaunchActions.LISTEN_NEXT)
    }

    private fun render() {
        val tile = qsTile ?: return
        val snap = PlaybackEngineBridge.snapshot.value
        val episode = snap.currentTrack.takeIf {
            PlaybackEngineBridge.commandReceiver != null && snap.activeSource == PlaybackSource.OFFLINE && PodcastCodec.isEpisode(it)
        }
        tile.state = if (episode != null && snap.isPlaying) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(R.string.listen_next_title)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = episode?.title?.takeIf { it.isNotBlank() } ?: getString(R.string.listen_next_tile_idle)
        }
        tile.updateTile()
    }

    companion object {
        /** Asks the system to refresh the tile (it calls onStartListening when it is visible). */
        fun requestRefresh(context: Context) {
            quietly {
                requestListeningState(context, ComponentName(context, ListenNextTileService::class.java))
            }
        }
    }
}
