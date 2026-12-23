package pl.radiodrive.app.ui.screens

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.radiodrive.app.cast.RemoteKind
import pl.radiodrive.app.cast.RemotePlayback
import pl.radiodrive.app.ui.components.rememberExpandedSheetState
import pl.radiodrive.app.ui.theme.AppShapes

private const val LOCAL_NETWORK_PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"

private fun hasLocalNetworkAccess(context: Context): Boolean =
    Build.VERSION.SDK_INT < 37 ||
        ContextCompat.checkSelfPermission(context, LOCAL_NETWORK_PERMISSION) == PackageManager.PERMISSION_GRANTED

/** "Odtwarzaj na urządzeniu": Chromecast and DLNA devices on the same Wi‑Fi. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemotePlaybackSheet(remote: RemotePlayback, onDismiss: () -> Unit) {
    val st by remote.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // Android 17+: reaching Wi‑Fi speakers and TVs needs the runtime "local network" permission.
    var localNetworkAllowed by remember { mutableStateOf(hasLocalNetworkAccess(context)) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        localNetworkAllowed = granted
    }
    LaunchedEffect(Unit) {
        if (!localNetworkAllowed) permissionLauncher.launch(LOCAL_NETWORK_PERMISSION)
    }
    DisposableEffect(remote, localNetworkAllowed) {
        if (localNetworkAllowed) remote.startDiscovery()
        onDispose { if (localNetworkAllowed) remote.stopDiscovery() }
    }
    val sheetState = rememberExpandedSheetState()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (st.connected != null) Icons.Rounded.CastConnected else Icons.Rounded.Cast,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    "Odtwarzaj na urządzeniu",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f).padding(start = 10.dp)
                )
                if (st.scanning) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                } else {
                    IconButton(onClick = remote::scanDlna) { Icon(Icons.Rounded.Refresh, contentDescription = "Szukaj ponownie") }
                }
            }

            st.message?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            }

            val connected = st.connected
            if (connected != null) {
                Surface(shape = AppShapes.large, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            if (st.connecting) "Łączę z: ${connected.name}…" else "Gra na: ${connected.name}",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        st.media?.let { m ->
                            Text(
                                listOf(m.title, m.subtitle).filter { it.isNotBlank() }.joinToString(" · "),
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            FilledTonalIconButton(onClick = { remote.changeVolume(-5) }) {
                                Icon(Icons.AutoMirrored.Rounded.VolumeDown, contentDescription = "Ciszej")
                            }
                            FilledIconButton(onClick = remote::togglePlay, enabled = !st.connecting, modifier = Modifier.size(56.dp)) {
                                Icon(
                                    if (st.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (st.playing) "Pauza" else "Graj"
                                )
                            }
                            FilledTonalIconButton(onClick = { remote.changeVolume(5) }) {
                                Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = "Głośniej")
                            }
                            st.volume?.let { Text("$it%", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer) }
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { remote.stop(resumeHere = true) }) { Text("Wróć na telefon") }
                            OutlinedButton(onClick = { remote.stop(resumeHere = false) }) { Text("Zatrzymaj") }
                        }
                    }
                }
                Text(
                    "Wysyłam to, co gra teraz. Gdy zmienisz utwór na telefonie, wyślij go ponownie, stukając w urządzenie.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Text("Urządzenia w tej sieci", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (!localNetworkAllowed) {
                Text(
                    "Bez zgody na dostęp do sieci lokalnej aplikacja nie zobaczy głośników ani telewizorów.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
                OutlinedButton(onClick = { permissionLauncher.launch(LOCAL_NETWORK_PERMISSION) }) { Text("Zezwól na sieć lokalną") }
            } else if (st.devices.isEmpty()) {
                Text(
                    if (st.scanning) "Szukam Chromecastów, telewizorów i głośników DLNA…"
                    else "Nic nie znaleziono. Telefon i urządzenie muszą być w tej samej sieci Wi‑Fi, a telewizor włączony (DLNA / „udostępnianie multimediów”).",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            st.devices.forEach { d ->
                val isCurrent = d.id == connected?.id
                Surface(
                    onClick = { remote.playOn(d) },
                    shape = AppShapes.medium,
                    color = if (isCurrent) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            when (d.kind) {
                                RemoteKind.CAST -> Icons.Rounded.Cast
                                RemoteKind.DLNA -> if (d.name.contains("TV", ignoreCase = true)) Icons.Rounded.Tv else Icons.Rounded.Speaker
                            },
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(d.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                if (d.kind == RemoteKind.CAST) "Google Cast" else "DLNA / UPnP",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            if (!st.castAvailable) {
                Text(
                    "Chromecast wymaga Usług Google Play — na tym telefonie widać tylko urządzenia DLNA.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                "Na urządzeniu gra oryginalny plik lub strumień: korekcje 3DAC (EQ, Salon, korekcja słuchu) działają tylko na telefonie.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
