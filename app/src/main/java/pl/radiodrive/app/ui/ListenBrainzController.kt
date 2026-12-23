package pl.radiodrive.app.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.radiodrive.app.RadioDriveApp
import pl.radiodrive.app.data.AppPreferencesRepository
import pl.radiodrive.app.data.ListenBrainzClient
import pl.radiodrive.app.data.ListenBrainzState

/** The ListenBrainz account and what waits to be sent there. */
class ListenBrainzController(
    private val app: RadioDriveApp,
    private val prefs: AppPreferencesRepository,
    private val scope: CoroutineScope,
    private val feedback: MutableStateFlow<String?>
) {
    val state: StateFlow<ListenBrainzState> = prefs.listenBrainzFlow
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), ListenBrainzState())

    fun connect(token: String) {
        val clean = token.trim()
        if (clean.isEmpty()) return
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { ListenBrainzClient(clean).validate() }
            }
            feedback.value = when {
                result.isFailure -> "ListenBrainz: brak połączenia z serwerem, spróbuj później."
                result.getOrNull() == null -> "ListenBrainz: nieprawidłowy token."
                else -> {
                    prefs.setListenBrainzAccount(clean, result.getOrNull().orEmpty())
                    app.listenBrainz.flush()
                    "ListenBrainz: połączono jako ${result.getOrNull()}."
                }
            }
        }
    }

    fun disconnect() {
        scope.launch { prefs.setListenBrainzAccount("", "") }
    }

    fun setEnabled(enabled: Boolean) {
        scope.launch { prefs.setListenBrainzEnabled(enabled) }
    }

    fun flush() = app.listenBrainz.flush()
}
