package pl.radiodrive.app.ui

import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.radiodrive.app.RadioDriveApp
import pl.radiodrive.app.audio.PlaybackEngineBridge
import pl.radiodrive.app.data.AppPreferencesRepository
import pl.radiodrive.app.data.BackupManager
import pl.radiodrive.app.data.ExtrasSettings
import pl.radiodrive.app.data.ProgressSync
import pl.radiodrive.app.util.plural
import pl.radiodrive.app.util.quietly
import pl.radiodrive.app.work.MaintenanceWorker

/** Copies of the settings and progress: by hand, on their own, and the file shared between phones. */
class BackupController(
    private val app: RadioDriveApp,
    private val prefs: AppPreferencesRepository,
    private val scope: CoroutineScope,
    private val feedback: MutableStateFlow<String?>,
    private val extras: StateFlow<ExtrasSettings>,
    private val audiobookRootUris: () -> Set<String>,
    private val reloadAudiobooksFromDb: () -> Unit
) {
    private val db = app.libraryDatabase
    private val backupManager = BackupManager(app, prefs, db)

    /** Folder picked for weekly automatic backups: keep the permission and make the first copy now. */
    fun setAutoBackupFolder(uri: Uri) {
        quietly {
            app.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        }
        scope.launch {
            prefs.updateExtras { it.copy(autoBackupEnabled = true, autoBackupTreeUri = uri.toString()) }
            runAutoBackupNow()
        }
    }

    fun runAutoBackupNow() {
        val tree = extras.value.autoBackupTreeUri.ifBlank { null }
        scope.launch {
            val treeUri = tree ?: prefs.extrasFlow.first().autoBackupTreeUri.ifBlank { return@launch }
            val result = runCatching {
                withContext(Dispatchers.IO) { MaintenanceWorker.writeBackup(app, treeUri) }
            }
            prefs.updateExtras {
                it.copy(
                    lastAutoBackupMs = if (result.isSuccess) System.currentTimeMillis() else it.lastAutoBackupMs,
                    lastAutoBackupResult = result.fold({ n -> "OK: $n" }, { e -> "Błąd: ${e.localizedMessage ?: "brak dostępu"}" })
                )
            }
            feedback.value = result.fold(
                { n -> "Zapisano kopię $n." },
                { e -> "Nie udało się zapisać kopii: ${e.localizedMessage ?: "błąd"}" }
            )
        }
    }

    fun exportBackup(uri: Uri) {
        scope.launch {
            feedback.value = runCatching {
                val books = backupManager.exportTo(uri, audiobookRootUris())
                "Zapisano kopię zapasową (ustawienia + postęp ${plural(books, "książki", "książek", "książek")})."
            }.getOrElse { "Nie udało się zapisać kopii: ${it.localizedMessage ?: "błąd"}" }
        }
    }

    fun importBackup(uri: Uri) {
        scope.launch {
            feedback.value = runCatching {
                val summary = backupManager.importFrom(uri, audiobookRootUris())
                withContext(Dispatchers.IO) { reloadAudiobooksFromDb() }
                buildString {
                    append("Przywrócono ${plural(summary.settingsCount, "ustawienie", "ustawienia", "ustawień")}")
                    if (summary.restoredBooks > 0) append(", postęp ${plural(summary.restoredBooks, "książki", "książek", "książek")}")
                    if (summary.addedBookmarks > 0) append(", dodano ${plural(summary.addedBookmarks, "zakładkę", "zakładki", "zakładek")}")
                    append(". Wskaż ponownie foldery z muzyką, jeśli to nowy telefon.")
                }
            }.getOrElse { "Nie udało się wczytać kopii: ${it.localizedMessage ?: "błąd"}" }
        }
    }

    private var lastSyncStartMs = 0L

    fun setSyncFile(uri: Uri) {
        quietly {
            app.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        }
        scope.launch {
            prefs.updateExtras { it.copy(syncUri = uri.toString(), lastSyncResult = "") }
            syncProgressNow()
        }
    }

    fun setSyncAuto(enabled: Boolean) {
        scope.launch { prefs.updateExtras { it.copy(syncAuto = enabled) } }
    }

    fun disconnectSync() {
        scope.launch {
            val old = extras.value.syncUri
            if (old.isNotBlank()) quietly {
                app.contentResolver.releasePersistableUriPermission(
                    old.toUri(),
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            prefs.updateExtras { it.copy(syncUri = "", lastSyncMs = 0L, lastSyncResult = "") }
        }
    }

    /** Manual sync shows the result; the automatic one (app start / leaving the app) stays quiet unless it changed something. */
    fun syncProgressNow(silent: Boolean = false) {
        val now = System.currentTimeMillis()
        if (silent && now - lastSyncStartMs < 15_000L) return
        lastSyncStartMs = now
        app.applicationScope.launch {
            val ex = prefs.extrasFlow.first()
            if (ex.syncUri.isBlank() || (silent && !ex.syncAuto)) return@launch
            val result = runCatching {
                ProgressSync.run(app, prefs, db, ex.syncUri.toUri())
            }
            val message = result.fold(
                onSuccess = { it.first },
                onFailure = { "Błąd synchronizacji: ${it.message ?: it.javaClass.simpleName}" }
            )
            prefs.updateExtras { it.copy(lastSyncMs = System.currentTimeMillis(), lastSyncResult = message) }
            val changes = result.getOrNull()?.second
            if (changes != null && changes.books.isNotEmpty()) {
                withContext(Dispatchers.IO) { reloadAudiobooksFromDb() }
            }
            if (!silent || (changes != null && !changes.isEmpty)) PlaybackEngineBridge.postUserMessage(message)
        }
    }
}
