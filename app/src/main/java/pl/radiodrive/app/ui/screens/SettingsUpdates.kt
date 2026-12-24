package pl.radiodrive.app.ui.screens

import android.content.ClipData
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import pl.radiodrive.app.BuildConfig
import pl.radiodrive.app.data.SilentInstall
import pl.radiodrive.app.data.UpdateMode
import pl.radiodrive.app.data.UpdateSettings
import pl.radiodrive.app.system.AppUpdateUiState
import pl.radiodrive.app.system.GitHubReleaseInfo
import pl.radiodrive.app.ui.theme.AppShapes
import pl.radiodrive.app.ui.theme.StatusColors
import pl.radiodrive.app.util.AppLog
import pl.radiodrive.app.util.quietly

/** "Aktualizacje i pomoc". */
@Composable
internal fun UpdatesSettings(
    appUpdateState: AppUpdateUiState,
    settings: UpdateSettings,
    options: UpdateOptions,
    onCheckForUpdates: () -> Unit,
    onDownloadUpdate: (GitHubReleaseInfo) -> Unit,
    onInstallUpdate: () -> Unit,
    onOpenGitHubReleases: () -> Unit
) {
    // opened to see a version found before: there is something to press right away
    LaunchedEffect(Unit) {
        if (appUpdateState is AppUpdateUiState.Idle && settings.isNewer(BuildConfig.VERSION_NAME)) onCheckForUpdates()
    }
    SettingsGroupCard("Aktualizacje") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "3DAC Player v${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Kanał: github.com/Jack4B/3DAC-Player",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Surface(
                shape = AppShapes.pill,
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Text(
                    text = "build ${BuildConfig.VERSION_CODE}",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

        when (val upd = appUpdateState) {
            is AppUpdateUiState.Idle -> {
                Text(
                    text = "Sprawdź, czy na GitHub Releases pojawiła się nowsza wersja aplikacji i zainstaluj ją bezpośrednio stąd.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = onCheckForUpdates,
                    shape = AppShapes.medium,
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Sprawdź aktualizacje teraz")
                }
            }
            is AppUpdateUiState.Checking -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                    Text("Łączenie z GitHub Releases...", style = MaterialTheme.typography.bodyMedium)
                }
            }
            is AppUpdateUiState.UpToDate -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = StatusColors.good)
                    Text(
                        text = "Aplikacja jest aktualna (najnowsze wydanie: ${upd.latestTag}).",
                        style = MaterialTheme.typography.bodyMedium,
                        color = StatusColors.good,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                FilledTonalButton(
                    onClick = onCheckForUpdates,
                    shape = AppShapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Sprawdź ponownie")
                }
            }
            is AppUpdateUiState.UpdateAvailable -> {
                val rel = upd.release
                Text(
                    text = "Nowa wersja dostępna: ${rel.releaseTitle} (${rel.tagName})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = StatusColors.info
                )
                if (rel.apkSizeBytes > 0L) {
                    Text(
                        text = "Plik: ${rel.apkName} · ${formatCacheSize(rel.apkSizeBytes)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (rel.changelog.isNotBlank()) {
                    Surface(
                        shape = AppShapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = UpdateSettings.plainNotes(rel.changelog),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
                Button(
                    onClick = { onDownloadUpdate(rel) },
                    shape = AppShapes.medium,
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Pobierz i zainstaluj ${rel.tagName}")
                }
            }
            is AppUpdateUiState.Downloading -> {
                Text(
                    text = "Pobieranie ${upd.release.tagName} (${(upd.progress * 100).toInt()}%)...",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
                LinearProgressIndicator(
                    progress = { upd.progress.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(AppShapes.pill)
                )
                Text(
                    text = "${formatCacheSize(upd.downloadedBytes)} / ${formatCacheSize(upd.totalBytes)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            is AppUpdateUiState.ReadyToInstall -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = StatusColors.good)
                    Text(
                        text = "Pobrano ${upd.release.tagName} (${formatCacheSize(upd.apkFile.length())}) — gotowe do instalacji!",
                        style = MaterialTheme.typography.bodyMedium,
                        color = StatusColors.good,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Button(
                    onClick = onInstallUpdate,
                    shape = AppShapes.medium,
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Icon(Icons.Rounded.SystemUpdate, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Zainstaluj aktualizację teraz")
                }
            }
            is AppUpdateUiState.Installing -> {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                    Text(
                        "Instaluję ${upd.release.tagName}. Aplikacja zaraz się zamknie. Jeśli nie wróci sama, otwórz ją ponownie.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
            is AppUpdateUiState.Error -> {
                Text(
                    text = upd.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
                FilledTonalButton(
                    onClick = onCheckForUpdates,
                    shape = AppShapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Spróbuj ponownie")
                }
            }
        }

        OutlinedButton(
            onClick = onOpenGitHubReleases,
            shape = AppShapes.medium,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Otwórz wydania na GitHub w przeglądarce")
        }
    }
    NewVersionCard(settings, options)
    settings.notesOf(BuildConfig.VERSION_NAME).takeIf { it.isNotBlank() }?.let { notes ->
        SettingsGroupCard("Co nowego w ${BuildConfig.VERSION_NAME}") { Text(notes, style = MaterialTheme.typography.bodyMedium) }
    }
    DiagnosticsCard()
}

/** What happens when a new version comes out. */
class UpdateOptions(
    val silentInstall: SilentInstall = SilentInstall.NONE,
    /** Shizuku runs, but has not been asked for its consent yet. */
    val canAskShizuku: Boolean = false,
    val setMode: (UpdateMode) -> Unit = {},
    val askShizuku: () -> Unit = {},
    val allowInstalls: () -> Unit = {}
)

@Composable
private fun NewVersionCard(settings: UpdateSettings, options: UpdateOptions) {
    SettingsGroupCard("Gdy wyjdzie nowa wersja") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            UpdateMode.entries.forEach { mode ->
                FilterChip(selected = settings.mode == mode, onClick = { options.setMode(mode) }, label = { Text(mode.labelPl, maxLines = 1) })
            }
        }
        Text(
            when (settings.mode) {
                UpdateMode.AUTO -> "Pobiera się przez Wi‑Fi i instaluje bez pytania, gdy nic nie gra i aplikacja jest zamknięta. Potem powiadomienie powie, co się zmieniło."
                UpdateMode.NOTIFY -> "Dostaniesz powiadomienie i pasek na ekranie Start. Instalujesz, kiedy chcesz."
                UpdateMode.OFF -> "Nowe wersje znajdziesz tylko po stuknięciu „Sprawdź aktualizacje teraz”."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (settings.mode != UpdateMode.OFF) {
            Text(
                when (options.silentInstall) {
                    SilentInstall.SHIZUKU -> "Instalacja bez klikania: gotowa, przez Shizuku."
                    SilentInstall.ANDROID -> "Instalacja bez klikania: gotowa, przez Androida. Jeśli telefon mimo to zapyta, włącz Shizuku."
                    SilentInstall.ANDROID_NOT_ALLOWED -> "Instalacja bez klikania: zezwól aplikacji na instalowanie albo włącz Shizuku."
                    SilentInstall.NONE -> "Instalacja bez klikania: na tym telefonie potrzebne jest działające Shizuku. Bez niego dostaniesz powiadomienie."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (options.silentInstall.isReady) StatusColors.good else MaterialTheme.colorScheme.onSurface
            )
            if (options.canAskShizuku) FilledTonalButton(onClick = options.askShizuku, modifier = Modifier.fillMaxWidth()) { Text("Zezwól w Shizuku") }
            if (options.silentInstall == SilentInstall.ANDROID_NOT_ALLOWED) {
                FilledTonalButton(onClick = options.allowInstalls, modifier = Modifier.fillMaxWidth()) { Text("Zezwól na instalowanie") }
            }
        }
        if (settings.mode == UpdateMode.AUTO && settings.failed.isNotBlank() && settings.failed == settings.found) {
            Text(
                "Wersji ${settings.failed} nie udało się zainstalować w tle. Zainstaluj ją przyciskiem powyżej.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error
            )
        }
    }
}

/** "Zgłoś problem": the diagnostic log (device, versions, last crash, recent events) to copy or share. */
@Composable
private fun DiagnosticsCard() {
    val context = LocalContext.current
    var preview by remember { mutableStateOf<String?>(null) }
    SettingsGroupCard("Zgłoś problem") {
        Text(
            "Gdy coś nie działa (YouTube, odświeżanie podcastów, radio), skopiuj dziennik i wklej go w zgłoszeniu. " +
                "Zawiera model telefonu, wersje i ostatnie zdarzenia aplikacji, w tym tytuły tego, co grało. Nic nie jest wysyłane samo.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = {
                val text = AppLog.report(context, BuildConfig.VERSION_NAME)
                context.getSystemService(android.content.ClipboardManager::class.java)
                    ?.setPrimaryClip(ClipData.newPlainText("3DAC – diagnostyka", text))
                preview = text
            }, modifier = Modifier.weight(1f)) { Text("Kopiuj dziennik") }
            OutlinedButton(onClick = {
                val text = AppLog.report(context, BuildConfig.VERSION_NAME)
                val send = Intent(Intent.ACTION_SEND)
                    .setType("text/plain")
                    .putExtra(Intent.EXTRA_SUBJECT, "3DAC Player – zgłoszenie problemu")
                    .putExtra(Intent.EXTRA_TEXT, text)
                quietly { context.startActivity(Intent.createChooser(send, "Udostępnij dziennik")) }
            }, modifier = Modifier.weight(1f)) { Text("Udostępnij", maxLines = 1, softWrap = false) }
        }
        preview?.let { text ->
            Text("Skopiowano. Ostatnie wpisy:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            Text(
                text.lines().takeLast(12).joinToString("\n"),
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(onClick = { AppLog.clear(); preview = null }) { Text("Wyczyść dziennik") }
        }
    }
}
