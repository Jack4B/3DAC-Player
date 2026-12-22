package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.net.URLDecoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import pl.radiodrive.app.data.ExtrasSettings
import pl.radiodrive.app.data.ListenBrainzState
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.ui.theme.AppShapes
import pl.radiodrive.app.util.TimeFormatters
import pl.radiodrive.app.util.plural

/** "Biblioteka i kopie zapasowe". */
@Composable
internal fun LibrarySettings(
    state: PlayerUiState,
    hiddenLibraryCount: Int,
    onFetchCoversOnlineChange: (Boolean) -> Unit,
    onAudiobookAutoRewindChange: (Int) -> Unit,
    onAddMusicFolder: () -> Unit,
    onRemoveMusicFolder: (String) -> Unit,
    onAddAudiobookFolder: () -> Unit,
    onRemoveAudiobookFolder: (String) -> Unit,
    onRefreshAllLibraries: () -> Unit,
    onRestoreHiddenLibraryItems: () -> Unit,
    onResetMusicCoversAndRescan: () -> Unit,
    onClearMetadataCache: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    extras: ExtrasSettings,
    onPickAutoBackupFolder: () -> Unit,
    onAutoBackupEnabledChange: (Boolean) -> Unit,
    onAutoBackupNow: () -> Unit,
    syncActions: ProgressSyncActions,
    listeningStatsLabel: String,
    listenBrainz: ListenBrainzState,
    onConnectListenBrainz: (String) -> Unit,
    onDisconnectListenBrainz: () -> Unit,
    onListenBrainzEnabledChange: (Boolean) -> Unit,
    onFlushListenBrainz: () -> Unit,
    onOpenLibraryAudit: () -> Unit,
    onOpenListeningStats: () -> Unit,
    onOpenYearSummary: (() -> Unit)?,
    totalTracks: Int,
    totalMusicMs: Long,
    totalBooksMs: Long,
    cacheLabel: String
) {
    SettingsGroupCard("Zawartość biblioteki") {
        Text(
            text = "Muzyka: ${plural(totalTracks, "utwór", "utwory", "utworów")} w ${plural(state.offlineFolders.size, "folderze", "folderach", "folderach")}" +
                if (totalMusicMs > 0L) " (${TimeFormatters.formatCompactRemaining(totalMusicMs)})" else "",
            style = MaterialTheme.typography.bodyLarge
        )
        Text(
            text = "Audiobooki: ${plural(state.audiobooks.size, "książka", "książki", "książek")} w ${plural(state.audiobookFolderUris.size, "folderze", "folderach", "folderach")}" +
                if (totalBooksMs > 0L) " (${TimeFormatters.formatCompactRemaining(totalBooksMs)})" else "",
            style = MaterialTheme.typography.bodyLarge
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(
                onClick = onAddMusicFolder,
                shape = AppShapes.medium,
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.Folder, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(5.dp))
                Text("+ Muzyka", maxLines = 1)
            }
            FilledTonalButton(
                onClick = onAddAudiobookFolder,
                shape = AppShapes.medium,
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.Folder, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(5.dp))
                Text("+ Książki", maxLines = 1)
            }
        }

        Button(
            onClick = onRefreshAllLibraries,
            shape = AppShapes.medium,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Szukaj nowych plików")
        }
    }

    if (state.offlineFolders.isNotEmpty() || state.audiobookFolderUris.isNotEmpty()) {
        SettingsGroupCard("Podpięte foldery biblioteki") {
            if (state.offlineFolders.isNotEmpty()) {
                Text("Foldery z muzyką", style = MaterialTheme.typography.labelLarge)
                state.offlineFolders.forEach { folder ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(folder.displayName, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(plural(folder.trackCount, "plik", "pliki", "plików"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { onRemoveMusicFolder(folder.uriString) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Odepnij folder muzyki")
                        }
                    }
                }
            }

            if (state.audiobookFolderUris.isNotEmpty()) {
                if (state.offlineFolders.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                }
                Text("Foldery z audiobookami", style = MaterialTheme.typography.labelLarge)
                state.audiobookFolderUris.forEach { uri ->
                    val label = state.audiobooks.firstOrNull { it.rootFolderUri == uri }?.rootFolderName
                        ?: "Katalog książek"
                    val count = state.audiobooks.count { it.rootFolderUri == uri }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(plural(count, "książka", "książki", "książek"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { onRemoveAudiobookFolder(uri) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Odepnij folder książek")
                        }
                    }
                }
            }
        }
    }

    SettingsGroupCard("Okładki i audiobooki") {
        SettingsSwitchRow(
            title = "Pobieraj brakujące okładki z internetu",
            subtitle = "Automatycznie uzupełnia okładki płyt i książek (zapisują się w telefonie).",
            checked = state.settings.fetchCoversOnline,
            onCheckedChange = onFetchCoversOnlineChange
        )

        Text("Cofnij audiobook przy wznowieniu", style = MaterialTheme.typography.labelLarge)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(0 to "Brak", 3 to "3 s", 5 to "5 s", 10 to "10 s").forEach { (sec, label) ->
                FilterChip(
                    selected = state.settings.audiobookAutoRewindSec == sec,
                    onClick = { onAudiobookAutoRewindChange(sec) },
                    label = { Text(label, maxLines = 1, softWrap = false) }
                )
            }
        }

        if (hiddenLibraryCount > 0) {
            FilledTonalButton(
                onClick = onRestoreHiddenLibraryItems,
                shape = AppShapes.medium,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Przywróć ukryte pozycje biblioteki ($hiddenLibraryCount)")
            }
        }
    }

    SettingsGroupCard("Kopia zapasowa") {
        Text(
            "Ustawienia, stacje, ulubione, utwory zapisane z radia oraz postęp i zakładki audiobooków. " +
                "Foldery z muzyką trzeba po przywróceniu wskazać ponownie (Android nie przenosi uprawnień).",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            FilledTonalButton(
                onClick = onExportBackup,
                shape = AppShapes.medium,
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.Upload, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Eksportuj")
            }
            OutlinedButton(
                onClick = onImportBackup,
                shape = AppShapes.medium,
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Importuj")
            }
        }
        AutoBackupSettings(
            extras = extras,
            onPickFolder = onPickAutoBackupFolder,
            onEnabledChange = onAutoBackupEnabledChange,
            onBackupNow = onAutoBackupNow
        )
    }

    SettingsGroupCard("Synchronizacja postępów") {
        ProgressSyncSettings(extras, syncActions)
    }

    if (listeningStatsLabel.isNotBlank()) {
        SettingsGroupCard("Statystyki słuchania") {
            Text(listeningStatsLabel, style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = onOpenListeningStats) { Text("Wykres, seria i najczęściej słuchane") }
            if (onOpenYearSummary != null) TextButton(onClick = onOpenYearSummary) { Text("Podsumowanie roku") }
        }
    }

    SettingsGroupCard("Audyt biblioteki") {
        Text(
            "Znajdzie duplikaty, albumy bez okładek, braki w tagach, uszkodzone pliki i nagrania w niskiej jakości. " +
                "Tagi poprawisz od razu w pliku (także z menu ⋮ przy każdym utworze).",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FilledTonalButton(onClick = onOpenLibraryAudit, shape = AppShapes.medium) { Text("Sprawdź bibliotekę") }
    }

    SettingsAdvanced("Pamięć podręczna i wysyłanie odsłuchów do ListenBrainz") {
        SettingsGroupCard("Pamięć podręczna") {
            Text(
                text = "Okładki, teksty i opisy zajmują $cacheLabel.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(
                onClick = onResetMusicCoversAndRescan,
                shape = AppShapes.medium,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Pobierz od nowa okładki płyt")
            }

            OutlinedButton(
                onClick = onClearMetadataCache,
                shape = AppShapes.medium,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Pobierz od nowa teksty i opisy płyt")
            }
        }

        SettingsGroupCard("ListenBrainz") {
            ListenBrainzSettings(
                state = listenBrainz,
                onConnect = onConnectListenBrainz,
                onDisconnect = onDisconnectListenBrainz,
                onEnabledChange = onListenBrainzEnabledChange,
                onFlush = onFlushListenBrainz
            )
        }
    }
}

@Composable
private fun ListenBrainzSettings(
    state: ListenBrainzState,
    onConnect: (String) -> Unit,
    onDisconnect: () -> Unit,
    onEnabledChange: (Boolean) -> Unit,
    onFlush: () -> Unit
) {
    if (state.token.isBlank()) {
        val tokenState = rememberTextFieldState()
        val token = tokenState.text.toString().trim().take(64)
        Text(
            "Wysyłaj odsłuchane utwory z biblioteki do swojego profilu ListenBrainz (otwarta alternatywa Last.fm). " +
                "Token znajdziesz na listenbrainz.org w ustawieniach konta. Token nie trafia do kopii zapasowej.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedSecureTextField(
            state = tokenState,
            label = { Text("Token użytkownika") },
            inputTransformation = InputTransformation.maxLengthTrim(80),
            modifier = Modifier.fillMaxWidth()
        )
        Button(onClick = { onConnect(token) }, enabled = token.length >= 8) { Text("Połącz") }
    } else {
        SettingsSwitchRow(
            title = "Wysyłaj odsłuchy jako ${state.userName.ifBlank { "?" }}",
            subtitle = "Utwór liczy się po połowie długości lub 4 minutach. Bez sieci odsłuchy czekają w kolejce.",
            checked = state.enabled,
            onCheckedChange = onEnabledChange
        )
        if (state.queued > 0 || state.lastError.isNotBlank()) {
            Text(
                buildString {
                    if (state.queued > 0) append("W kolejce: ${state.queued}. ")
                    append(state.lastError)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state.queued > 0) OutlinedButton(onClick = onFlush) { Text("Wyślij teraz") }
            TextButton(onClick = onDisconnect) { Text("Rozłącz") }
        }
    }
}

@Composable
private fun AutoBackupSettings(
    extras: ExtrasSettings,
    onPickFolder: () -> Unit,
    onEnabledChange: (Boolean) -> Unit,
    onBackupNow: () -> Unit
) {
    val hasFolder = extras.autoBackupTreeUri.isNotBlank()
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f)) {
            Text("Automatyczna kopia co tydzień", style = MaterialTheme.typography.bodyLarge)
            Text(
                text = when {
                    !hasFolder -> "Wskaż folder (np. na karcie SD lub w Dysku Google). Trzymane jest 5 ostatnich kopii."
                    else -> {
                        val folder = runCatching {
                            URLDecoder.decode(extras.autoBackupTreeUri.substringAfterLast('/'), "UTF-8").substringAfter(':')
                        }.getOrDefault("").ifBlank { "wybrany folder" }
                        val last = if (extras.lastAutoBackupMs > 0) {
                            SimpleDateFormat("d.MM.yyyy HH:mm", Locale.forLanguageTag("pl")).format(Date(extras.lastAutoBackupMs))
                        } else "jeszcze nie było"
                        "Folder: $folder · ostatnia: $last" +
                            (if (extras.lastAutoBackupResult.startsWith("Błąd")) "\n${extras.lastAutoBackupResult}" else "")
                    }
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (extras.lastAutoBackupResult.startsWith("Błąd")) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = extras.autoBackupEnabled && hasFolder,
            onCheckedChange = { on -> if (on && !hasFolder) onPickFolder() else onEnabledChange(on) }
        )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        OutlinedButton(onClick = onPickFolder, shape = AppShapes.medium, modifier = Modifier.weight(1f)) {
            Text(if (hasFolder) "Zmień folder" else "Wybierz folder")
        }
        if (hasFolder) {
            OutlinedButton(onClick = onBackupNow, shape = AppShapes.medium, modifier = Modifier.weight(1f)) {
                Text("Kopia teraz")
            }
        }
    }
}

@Composable
private fun ProgressSyncSettings(extras: ExtrasSettings, actions: ProgressSyncActions) {
    val connected = extras.syncUri.isNotBlank()
    Text(
        if (!connected) {
            "Jeden plik w Dysku Google (lub folderze synchronizowanym z innym telefonem) trzyma miejsca w audiobookach, " +
                "postęp odcinków, ulubione stacje i subskrypcje podcastów. Na pierwszym urządzeniu utwórz plik, " +
                "na kolejnych wskaż ten sam."
        } else {
            val last = if (extras.lastSyncMs > 0) {
                SimpleDateFormat("d.MM.yyyy HH:mm", Locale.forLanguageTag("pl")).format(Date(extras.lastSyncMs))
            } else "jeszcze nie było"
            "Ostatnia synchronizacja: $last" + (if (extras.lastSyncResult.isNotBlank()) "\n${extras.lastSyncResult}" else "")
        },
        style = MaterialTheme.typography.bodySmall,
        color = if (extras.lastSyncResult.startsWith("Błąd")) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    )
    if (connected) {
        SettingsSwitchRow(
            title = "Synchronizuj automatycznie",
            subtitle = "Przy otwarciu aplikacji i po wyjściu z niej.",
            checked = extras.syncAuto,
            onCheckedChange = actions.setAuto
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            FilledTonalButton(onClick = actions.syncNow, shape = AppShapes.medium, modifier = Modifier.weight(1f)) { Text("Synchronizuj teraz") }
            TextButton(onClick = actions.disconnect) { Text("Odłącz") }
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = actions.createFile, shape = AppShapes.medium, modifier = Modifier.weight(1f)) { Text("Utwórz plik") }
            OutlinedButton(onClick = actions.pickFile, shape = AppShapes.medium, modifier = Modifier.weight(1f)) { Text("Wskaż istniejący") }
        }
    }
}
