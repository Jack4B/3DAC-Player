package pl.radiodrive.app.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class ListenBrainzState(
    val enabled: Boolean = false,
    val token: String = "",
    val userName: String = "",
    val queued: Int = 0,
    val lastError: String = ""
) {
    val active: Boolean get() = enabled && token.isNotBlank()
}

/**
 * Sends "now playing" and listens to ListenBrainz. Every listen is first written to a persisted
 * queue, so listens made offline are sent later (on the next listen, app start, or "Wyślij teraz").
 */
class ListenBrainzScrobbler(
    private val prefs: AppPreferencesRepository,
    private val scope: CoroutineScope
) {
    private val mutex = Mutex()

    fun nowPlaying(listen: LbListen) {
        if (!ListenBrainzPayload.isSubmittable(listen.artist, listen.track)) return
        scope.launch {
            val state = prefs.listenBrainzFlow.first()
            if (state.active) ListenBrainzClient(state.token).submit(ListenBrainzPayload.playingNow(listen))
        }
    }

    fun scrobble(listen: LbListen) {
        if (!ListenBrainzPayload.isSubmittable(listen.artist, listen.track)) return
        scope.launch {
            if (!prefs.listenBrainzFlow.first().active) return@launch
            mutex.withLock {
                prefs.updateListenBrainzQueue { it + listen }
                flushLocked()
            }
        }
    }

    fun flush() {
        scope.launch { mutex.withLock { flushLocked() } }
    }

    private suspend fun flushLocked() {
        val state = prefs.listenBrainzFlow.first()
        if (!state.active) return
        val client = ListenBrainzClient(state.token)
        while (true) {
            val queue = prefs.listenBrainzQueue()
            if (queue.isEmpty()) {
                prefs.setListenBrainzError("")
                return
            }
            val batch = queue.take(ListenBrainzPayload.batchSize())
            when (val result = client.submit(ListenBrainzPayload.listens(batch))) {
                ListenBrainzClient.Result.Ok -> prefs.updateListenBrainzQueue { it.drop(batch.size) }
                ListenBrainzClient.Result.Unauthorized -> {
                    prefs.setListenBrainzError("Token odrzucony – wklej go ponownie.")
                    return
                }
                is ListenBrainzClient.Result.Failed -> {
                    if (result.retryable) {
                        prefs.setListenBrainzError("Czeka na wysłanie: ${result.message}")
                        return
                    }
                    // Malformed entries would block the queue forever: drop this batch.
                    prefs.updateListenBrainzQueue { it.drop(batch.size) }
                    prefs.setListenBrainzError(result.message)
                }
            }
        }
    }
}
