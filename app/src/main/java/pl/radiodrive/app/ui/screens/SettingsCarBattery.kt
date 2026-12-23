package pl.radiodrive.app.ui.screens

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.util.Locale
import pl.radiodrive.app.system.DeviceBrand
import pl.radiodrive.app.model.CarCabinProfile
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.system.BatteryGuardHelper
import pl.radiodrive.app.system.ShizukuConnectionState
import pl.radiodrive.app.system.ShizukuStatusSnapshot
import pl.radiodrive.app.ui.theme.AppShapes
import pl.radiodrive.app.ui.theme.StatusColors

/** "Samochód i praca w tle". */
@Composable
internal fun CarAndBatterySettings(
    state: PlayerUiState,
    shizukuStatus: ShizukuStatusSnapshot,
    onRoadNoiseDspChange: (Boolean) -> Unit,
    onCarCabinProfileChange: (CarCabinProfile) -> Unit,
    onAutoParkingBookmarkChange: (Boolean) -> Unit,
    onCarKeepScreenOnChange: (Boolean) -> Unit,
    onBluetoothAutoPlayChange: (Boolean) -> Unit,
    onRefreshBatteryStatus: () -> Unit,
    onRefreshShizuku: () -> Unit,
    onRequestShizukuPermission: () -> Unit,
    onApplyShizukuOemGuard: () -> Unit,
    onInspectShizukuAudio: () -> Unit,
    context: Context,
    brand: DeviceBrand
) {
    SettingsGroupCard("Samochód i Bluetooth") {
        SettingsSwitchRow(
            title = "Graj po połączeniu z autem",
            subtitle = "Wznawia to, co grało ostatnio, gdy telefon połączy się z samochodem przez Bluetooth.",
            checked = state.settings.bluetoothAutoPlay,
            onCheckedChange = onBluetoothAutoPlayChange
        )
        SettingsSwitchRow(
            title = "Nie wygaszaj ekranu w Trybie Auta",
            subtitle = "Utrzymuje podświetlenie ekranu podczas jazdy w Trybie Auta.",
            checked = state.settings.carModeKeepScreenOn,
            onCheckedChange = onCarKeepScreenOnChange
        )
        SettingsSwitchRow(
            title = "Zakładka po zgaszeniu silnika",
            subtitle = "Gdy samochód rozłączy Bluetooth, w audiobooku zapisze się zakładka „Postój (Bluetooth)”.",
            checked = state.settings.autoParkingBookmarkEnabled,
            onCheckedChange = onAutoParkingBookmarkChange
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
        SettingsSwitchRow(
            title = "Dopasowanie do szumu jazdy",
            subtitle = "Powyżej 35 km/h (prędkość z GPS) podbija to, co zagłuszają opony i wiatr. Twój korektor się nie zmienia.",
            checked = state.settings.roadNoiseDspEnabled,
            onCheckedChange = onRoadNoiseDspChange
        )
        if (state.settings.roadNoiseDspEnabled) {
            Text("Rodzaj auta", style = MaterialTheme.typography.labelLarge)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CarCabinProfile.entries.forEach { profile ->
                    FilterChip(
                        selected = state.settings.carCabinProfile == profile,
                        onClick = { onCarCabinProfileChange(profile) },
                        label = { Text(profile.labelPl, maxLines = 1, softWrap = false) }
                    )
                }
            }
            Text(
                text = String.format(
                    Locale.US,
                    "Aktywne: %d km/h · Bas %+.1f dB · Wokal %+.1f dB",
                    state.activeVehicleSpeedKmh.toInt(),
                    state.roadSubBassBoostDb,
                    state.roadVocalBoostDb
                ),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }

    SettingsGroupCard("Praca w tle", "Telefon ${brand.displayName} może sam zamykać aplikacje, które grają w tle.") {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = if (state.isBatteryUnrestricted) Icons.Rounded.CheckCircle else Icons.Rounded.Shield,
                contentDescription = null,
                tint = if (state.isBatteryUnrestricted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary
            )
            Text(
                text = if (state.isBatteryUnrestricted) "Bateria: Bez ograniczeń (aktywna ochrona)"
                else "Zalecane wyłączenie optymalizacji baterii dla płynnego grania w tle",
                style = MaterialTheme.typography.titleMedium
            )
        }

        brand.tipsPl.forEachIndexed { idx, tip ->
            Text(text = "${idx + 1}. $tip", style = MaterialTheme.typography.bodyMedium)
        }

        Button(
            onClick = {
                BatteryGuardHelper.openIgnoreBatteryOptimizationDialog(context)
                onRefreshBatteryStatus()
            },
            shape = AppShapes.medium,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Rounded.BatteryChargingFull, contentDescription = null)
            Spacer(modifier = Modifier.width(6.dp))
            Text(if (state.isBatteryUnrestricted) "1. Optymalizacja baterii (OK)" else "1. Wyłącz optymalizację baterii")
        }

        FlowRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(
                onClick = { BatteryGuardHelper.openOemAutostartSettings(context) },
                shape = AppShapes.medium,
                modifier = Modifier.weight(1f)
            ) { Text("2. Autostart", maxLines = 1) }

            OutlinedButton(
                onClick = { BatteryGuardHelper.openOemBatterySettings(context) },
                shape = AppShapes.medium,
                modifier = Modifier.weight(1f)
            ) { Text("3. Bateria", maxLines = 1) }
        }
    }

    SettingsAdvanced("Shizuku: ochrona w tle i podgląd jakości Bluetooth") {
        SettingsGroupCard("Shizuku") {
            val isReady = shizukuStatus.state == ShizukuConnectionState.READY
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Terminal,
                        contentDescription = null,
                        tint = if (isReady) StatusColors.good else MaterialTheme.colorScheme.primary
                    )
                    Column {
                        Text(
                            text = shizukuStatus.state.labelPl,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isReady) StatusColors.good else MaterialTheme.colorScheme.onSurface
                        )
                        if (shizukuStatus.shizukuVersion.isNotBlank()) {
                            Text(
                                text = "Shizuku ${shizukuStatus.shizukuVersion}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                IconButton(onClick = onRefreshShizuku) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Sprawdź status Shizuku")
                }
            }

            Text(
                text = "Z Shizuku (bez roota) 3DAC Player jednym przyciskiem wyłącza zamykanie aplikacji w tle (Realme, Xiaomi, OPPO) i pokazuje, w jakiej jakości telefon wysyła dźwięk przez Bluetooth (LDAC, aptX, AAC).",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Surface(
                shape = AppShapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        Icons.Rounded.BluetoothAudio,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${shizukuStatus.outputRoute.routeName} · ${shizukuStatus.outputRoute.toCompactBadge()}",
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Źródło odczytu: ${shizukuStatus.outputRoute.sourceLabel}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (shizukuStatus.lastGuardSummary.isNotBlank()) {
                Text(
                    text = shizukuStatus.lastGuardSummary,
                    style = MaterialTheme.typography.labelLarge,
                    color = StatusColors.good
                )
            }

            when (shizukuStatus.state) {
                ShizukuConnectionState.READY -> {
                    Button(
                        onClick = onApplyShizukuOemGuard,
                        shape = AppShapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Shield, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Wyłącz zamykanie w tle")
                    }
                    FilledTonalButton(
                        onClick = onInspectShizukuAudio,
                        shape = AppShapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.BluetoothAudio, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Sprawdź jakość dźwięku Bluetooth")
                    }
                }
                ShizukuConnectionState.PERMISSION_REQUIRED -> {
                    Button(
                        onClick = onRequestShizukuPermission,
                        shape = AppShapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Przyznaj dostęp Shizuku dla 3DAC Player")
                    }
                }
                else -> {
                    OutlinedButton(
                        onClick = onInspectShizukuAudio,
                        shape = AppShapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Sprawdź, gdzie gra dźwięk")
                    }
                }
            }
        }
    }
}
