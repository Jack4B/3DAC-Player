package pl.radiodrive.app.ui.screens

import pl.radiodrive.app.audio.ReplayGainMode
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import pl.radiodrive.app.audio.AudiophileDspConfig
import pl.radiodrive.app.audio.SonoraAudiophileDspCore
import pl.radiodrive.app.model.AppSettings
import pl.radiodrive.app.model.AudioFormatBadge
import pl.radiodrive.app.model.CarCabinProfile
import pl.radiodrive.app.model.EqPreset
import pl.radiodrive.app.model.LosslessAuditVerdict
import pl.radiodrive.app.model.MasteringTelemetrySnapshot
import pl.radiodrive.app.system.AudioOutputRouteInfo
import java.util.Locale

private val BandLabels = listOf("60 Hz", "230 Hz", "910 Hz", "3.6 kHz", "14 kHz")

/**
 * 3DAC Player Studio 64-bit Float Audiophile DSP Sheet:
 * Clean, zero-clipping layout with properly weighted label/value headers,
 * non-wrapping value pills, live cubic-Bézier EQ curve, and Signal Path HUD.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EqualizerSheet(
    settings: AppSettings,
    audioFormat: AudioFormatBadge,
    masteringTelemetry: MasteringTelemetrySnapshot = MasteringTelemetrySnapshot(),
    activeVehicleSpeedKmh: Float = 0f,
    roadSubBassBoostDb: Float = 0f,
    roadVocalBoostDb: Float = 0f,
    outputRoute: AudioOutputRouteInfo = AudioOutputRouteInfo(),
    activeDeviceProfileLabel: String = "",
    onDismiss: () -> Unit,
    onToggleBitPerfect: (Boolean) -> Unit = {},
    onToggleEq: (Boolean) -> Unit,
    onSelectPreset: (EqPreset) -> Unit,
    onChangeBands: (List<Float>) -> Unit,
    onChangeBassBoost: (Int) -> Unit,
    onToggleAutoHeadroom: (Boolean) -> Unit = {},
    onTogglePsychoacousticContour: (Boolean) -> Unit = {},
    onToggleRoadNoiseDsp: (Boolean) -> Unit = {},
    onSelectCarCabinProfile: (CarCabinProfile) -> Unit = {},
    onChangeSimulatedSpeedKmh: (Int) -> Unit = {},
    onChangeStereoWidth: (Int) -> Unit = {},
    onToggleCrossfeed: (Boolean) -> Unit = {},
    onSelectReplayGainMode: (ReplayGainMode) -> Unit = {},
    onChangeReplayGainPreamp: (Int) -> Unit = {},
    onChangeTubeWarmth: (Int) -> Unit = {},
    onToggleCarCompressor: (Boolean) -> Unit = {},
    onToggleLimiter: (Boolean) -> Unit = {},
    onRefreshOutputRoute: () -> Unit = {},
    activeDeviceKey: String = "SPEAKER",
    autoEqProfiles: Map<String, String> = emptyMap(),
    onImportAutoEq: () -> Unit = {},
    onRemoveAutoEq: (String) -> Unit = {}
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val bands = if (settings.eqBandGainsDb.size == 5) settings.eqBandGainsDb else EqPreset.FLAT.bandGainsDb
    val pureDirect = settings.bitPerfectDirect

    val autoHeadroomDb = SonoraAudiophileDspCore.computeAutoHeadroomDb(
        AudiophileDspConfig(
            bitPerfectDirect = pureDirect,
            eqEnabled = settings.eqEnabled,
            tenBandGainsDb = SonoraAudiophileDspCore.expandFiveBandsToTen(bands),
            subBassShelfDb = if (settings.eqEnabled) (settings.bassBoostStrength / 1000.0) * 5.0 else 0.0,
            autoHeadroomEnabled = settings.autoHeadroomEnabled,
            stereoWidth = settings.stereoWidthPercent / 100.0,
            roadSubBassBoostDb = roadSubBassBoostDb.toDouble(),
            roadVocalPresenceBoostDb = roadVocalBoostDb.toDouble()
        )
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.statusBarsPadding(),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Silnik Audio 64-bit DSP",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = when {
                            pureDirect -> "Bit-Perfect Pure Direct · 0 modyfikacji PCM"
                            settings.eqEnabled -> "64-bit Float · ${settings.eqPreset.labelPl}" +
                                if (autoHeadroomDb < -0.05) String.format(Locale.US, " · Pre-Amp %.1f dB", autoHeadroomDb) else ""
                            else -> "64-bit Float · Korektor wyłączony (Flat)"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = if (pureDirect) Color(0xFF10B981)
                        else if (settings.eqEnabled) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Switch(
                    checked = !pureDirect && settings.eqEnabled,
                    enabled = !pureDirect,
                    onCheckedChange = onToggleEq
                )
            }

            // 1. Live Audio Signal Path HUD
            SignalPathCard(
                audioFormat = audioFormat,
                settings = settings,
                autoHeadroomDb = autoHeadroomDb,
                outputRoute = outputRoute,
                activeDeviceProfileLabel = activeDeviceProfileLabel,
                onRefresh = onRefreshOutputRoute
            )

            AutoEqCard(
                activeDeviceKey = activeDeviceKey,
                profiles = autoEqProfiles,
                pureDirect = pureDirect,
                onImport = onImportAutoEq,
                onRemove = onRemoveAutoEq
            )

            // 1B. Live Studio Mastering HUD & Forensic Fake-FLAC Spectral Auditor (works even in Bit-Perfect!)
            MasteringAuditHudCard(
                telemetry = masteringTelemetry,
                audioFormat = audioFormat
            )

            // 2. Bit-Perfect Pure Direct Master Switch
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = if (pureDirect) Color(0xFF10B981).copy(alpha = 0.14f)
                else MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(
                    1.dp,
                    if (pureDirect) Color(0xFF10B981).copy(alpha = 0.55f)
                    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.HighQuality,
                        contentDescription = null,
                        tint = if (pureDirect) Color(0xFF10B981) else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Bit-Perfect Pure Direct",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (pureDirect) Color(0xFF10B981) else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Omija 100% efektów — czysty strumień 32-bit Float / 24-bit FLAC prosto na DAC.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = pureDirect, onCheckedChange = onToggleBitPerfect)
                }
            }

            // DSP Controls (dimmed cleanly when Bit-Perfect Pure Direct is active)
            Column(
                modifier = Modifier.alpha(if (pureDirect) 0.42f else 1f),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // 3. Live Interactive EQ Frequency Curve
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Krzywa EQ (10 pasm · 64-bit)",
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            DspValuePill(
                                text = if (!pureDirect && settings.eqEnabled) "±6 dB" else "Bypass",
                                highlighted = !pureDirect && settings.eqEnabled
                            )
                        }
                        EqCurveCanvas(
                            bands = if (!pureDirect && settings.eqEnabled) bands else listOf(0f, 0f, 0f, 0f, 0f),
                            accentColor = if (!pureDirect && settings.eqEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            gridColor = MaterialTheme.colorScheme.outlineVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(84.dp)
                        )
                    }
                }

                // 4. Audiophile & Car Presets
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Presety brzmienia", style = MaterialTheme.typography.labelLarge)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        EqPreset.entries.filter { it != EqPreset.CUSTOM }.forEach { preset ->
                            FilterChip(
                                selected = !pureDirect && settings.eqEnabled && settings.eqPreset == preset,
                                enabled = !pureDirect,
                                onClick = { onSelectPreset(preset) },
                                label = { Text(preset.labelPl, maxLines = 1, softWrap = false) }
                            )
                        }
                    }
                }

                // 5. 5-band manual sliders (-6 dB .. +6 dB) -> fixed-width non-wrapping labels
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        BandLabels.forEachIndexed { idx, freqLabel ->
                            val gain = bands[idx]
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = freqLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.width(52.dp)
                                )
                                Slider(
                                    value = gain.coerceIn(-6f, 6f),
                                    enabled = !pureDirect,
                                    onValueChange = { newVal ->
                                        val snapped = Math.round(newVal * 2f) / 2f
                                        val updated = bands.toMutableList().apply { set(idx, snapped) }
                                        onChangeBands(updated)
                                    },
                                    valueRange = -6f..6f,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = String.format(Locale.US, "%+.1f dB", gain),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (gain != 0f) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.End,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.width(56.dp)
                                )
                            }
                        }
                    }
                }

                // 6. Autorski Silnik Sceny 3D, Lampy i Crossfeedu (FLAC Mastering 64-bit)
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Scena 3D, Lampa i Mastering",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        // Analog Tube Warmth (Class-A 2nd Harmonic)
                        DspSliderControlBlock(
                            title = "Ocieplenie lampowe (Klasa A)",
                            subtitle = "Subtelna 2. harmoniczna z filtrem DC-Blocker — aksamitna głębia wokalu i basu.",
                            valueLabel = if (settings.tubeWarmthPercent == 0) "Wył." else "${settings.tubeWarmthPercent}%",
                            highlighted = settings.tubeWarmthPercent > 0,
                            value = settings.tubeWarmthPercent.toFloat(),
                            valueRange = 0f..100f,
                            enabled = !pureDirect,
                            onValueChange = { onChangeTubeWarmth((Math.round(it / 5f) * 5).coerceIn(0, 100)) }
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                        // 3D Mid/Side Stereo Soundstage Width with 120 Hz Bass Mono-Lock
                        DspSliderControlBlock(
                            title = "Szerokość sceny 3D (Mid/Side)",
                            subtitle = "Poszerza przestrzeń powyżej 120 Hz, trzymając subbas punktowo w centrum (Bass Mono-Lock).",
                            valueLabel = "${settings.stereoWidthPercent}%",
                            highlighted = settings.stereoWidthPercent != 100,
                            value = settings.stereoWidthPercent.toFloat(),
                            valueRange = 60f..160f,
                            enabled = !pureDirect,
                            onValueChange = { onChangeStereoWidth((Math.round(it / 5f) * 5).coerceIn(60, 160)) }
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                        // Bauer BS2B Crossfeed
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Headphones,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("BS2B Crossfeed (Słuchawki)", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                Text(
                                    text = "Miesza pasmo poniżej 700 Hz L↔R jak w pokoju odsłuchowym — zero zmęczenia ucha.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(checked = settings.crossfeedEnabled, enabled = !pureDirect, onCheckedChange = onToggleCrossfeed)
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                        // ISO-226 Fletcher-Munson Psychoacoustic Contour
                        DspToggleRow(
                            title = "Kontur ISO-226 (Cichy odsłuch)",
                            subtitle = "Adaptacyjna krzywa Fletcher-Munson — przy niskiej głośności dodaje głęboki bas i powietrze, a głośno znika do 0 dB.",
                            checked = settings.psychoacousticContourEnabled,
                            enabled = !pureDirect,
                            onCheckedChange = onTogglePsychoacousticContour
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                        // ReplayGain / EBU R128 loudness normalisation (local music)
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Wyrównanie głośności (ReplayGain / R128)", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                            Text(
                                text = if (pureDirect) "Niedostępne w trybie Bit-Perfect (sygnał bez zmian)."
                                else "Czyta tagi ReplayGain i R128 z plików FLAC/MP3/M4A/Opus. „Album” zachowuje różnice głośności między utworami płyty. Ochrona przed przesterowaniem według wartości szczytowej.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ReplayGainMode.entries.forEach { mode ->
                                    FilterChip(
                                        selected = settings.replayGainMode == mode,
                                        enabled = !pureDirect,
                                        onClick = { onSelectReplayGainMode(mode) },
                                        label = { Text(mode.labelPl) }
                                    )
                                }
                            }
                            if (settings.replayGainMode != ReplayGainMode.OFF) {
                                Text("Przedwzmacniacz", style = MaterialTheme.typography.labelLarge)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf(-3, 0, 3, 6).forEach { db ->
                                        FilterChip(
                                            selected = settings.replayGainPreampDb == db,
                                            enabled = !pureDirect,
                                            onClick = { onChangeReplayGainPreamp(db) },
                                            label = { Text(if (db > 0) "+$db dB" else "$db dB") }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 6B. Akustyka Jazdy GPS (Speed-Adaptive Road-Noise Car DSP)
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = if (settings.roadNoiseDspEnabled && !pureDirect) {
                        Color(0xFF00F0FF).copy(alpha = 0.08f)
                    } else MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(
                        1.dp,
                        if (settings.roadNoiseDspEnabled && !pureDirect) Color(0xFF00F0FF).copy(alpha = 0.42f)
                        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Speed,
                                contentDescription = null,
                                tint = Color(0xFF00C2D1),
                                modifier = Modifier.size(20.dp)
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "Akustyka Jazdy GPS (Road-Noise DSP)",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (settings.roadNoiseDspEnabled) Color(0xFF00C2D1) else MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Powyżej 35 km/h płynnie kompensuje w 64-bit szum opon (62 Hz) i wiatru (2.8 kHz), nie zmieniając presetu EQ.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = settings.roadNoiseDspEnabled,
                                enabled = !pureDirect,
                                onCheckedChange = onToggleRoadNoiseDsp
                            )
                        }

                        if (settings.roadNoiseDspEnabled) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                CarCabinProfile.entries.forEach { profile ->
                                    FilterChip(
                                        selected = settings.carCabinProfile == profile,
                                        enabled = !pureDirect,
                                        onClick = { onSelectCarCabinProfile(profile) },
                                        label = { Text(profile.labelPl, maxLines = 1, softWrap = false) }
                                    )
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Prędkość: ${activeVehicleSpeedKmh.toInt()} km/h",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF00C2D1)
                                    )
                                    Text(
                                        text = String.format(
                                            Locale.US,
                                            "Bas %+.1f dB · Wokal %+.1f dB",
                                            roadSubBassBoostDb,
                                            roadVocalBoostDb
                                        ),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }

                            DspSliderControlBlock(
                                title = "Symulator prędkości (podgląd na żywo)",
                                subtitle = "Przetestuj krzywą kompensacji autostradowej nawet na postoju (0 = czysty GPS).",
                                valueLabel = if (settings.simulatedSpeedKmh == 0) "GPS" else "${settings.simulatedSpeedKmh} km/h",
                                highlighted = settings.simulatedSpeedKmh > 0,
                                value = settings.simulatedSpeedKmh.toFloat(),
                                valueRange = 0f..150f,
                                enabled = !pureDirect,
                                onValueChange = { onChangeSimulatedSpeedKmh((Math.round(it / 5f) * 5).coerceIn(0, 150)) }
                            )
                        }
                    }
                }

                // 7. Dynamika, Auto-Headroom, Sub-Bass Shelf & Limiter
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Dynamika, Headroom i Sub-Bas",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        DspToggleRow(
                            title = "Auto-Headroom (Zero clippingu)",
                            subtitle = "Automatycznie obniża Pre-Amp o podbicie EQ, chroniąc pełną dynamikę FLAC.",
                            checked = settings.autoHeadroomEnabled,
                            enabled = !pureDirect,
                            onCheckedChange = onToggleAutoHeadroom
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                        DspToggleRow(
                            title = "Kompresor kabinowy (Tryb Auta)",
                            subtitle = "3-pasmowe wyrównanie głośności wydobywa cichy wokal i dialogi ponad szum drogi.",
                            checked = settings.carCompressorEnabled,
                            enabled = !pureDirect,
                            onCheckedChange = onToggleCarCompressor
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                        DspToggleRow(
                            title = "True-Peak Soft Limiter (-0.5 dBFS)",
                            subtitle = "Miękka krzywa tanh chroni DAC i głośniki przed przesterem szczytowym.",
                            checked = settings.limiterEnabled,
                            enabled = !pureDirect,
                            onCheckedChange = onToggleLimiter
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                        DspSliderControlBlock(
                            title = "Sub-Bas Analog Shelf (55 Hz)",
                            subtitle = "Czyste analogowe dociążenie najniższego basu bez dudnienia średnicy.",
                            valueLabel = "${settings.bassBoostStrength / 10}%",
                            highlighted = settings.bassBoostStrength > 0,
                            value = settings.bassBoostStrength.toFloat(),
                            valueRange = 0f..1000f,
                            enabled = !pureDirect,
                            onValueChange = { onChangeBassBoost(it.toInt()) }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

@Composable
private fun DspValuePill(
    text: String,
    highlighted: Boolean
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (highlighted) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = if (highlighted) MaterialTheme.colorScheme.onPrimaryContainer
            else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun DspSliderControlBlock(
    title: String,
    subtitle: String,
    valueLabel: String,
    highlighted: Boolean,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    enabled: Boolean,
    onValueChange: (Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            DspValuePill(text = valueLabel, highlighted = highlighted)
        }
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            enabled = enabled,
            onValueChange = onValueChange,
            valueRange = valueRange
        )
    }
}

@Composable
private fun DspToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, enabled = enabled, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SignalPathCard(
    audioFormat: AudioFormatBadge,
    settings: AppSettings,
    autoHeadroomDb: Double,
    outputRoute: AudioOutputRouteInfo,
    activeDeviceProfileLabel: String = "",
    onRefresh: () -> Unit
) {
    val sourceStr = audioFormat.toDisplayString().ifBlank { "Oczekiwanie na strumień" }
    val dspStr = if (settings.bitPerfectDirect) {
        "Bit-Perfect Pure Direct (32-bit Float Bypass)"
    } else {
        val parts = buildList {
            add("64-bit Float")
            if (settings.eqEnabled) add("10-band EQ")
            if (autoHeadroomDb < -0.05) add(String.format(Locale.US, "Headroom %.1fdB", autoHeadroomDb))
            if (settings.psychoacousticContourEnabled) add("ISO-226")
            if (settings.roadNoiseDspEnabled) add("GPS-Road")
            if (settings.tubeWarmthPercent > 0) add("Lampa ${settings.tubeWarmthPercent}%")
            if (settings.stereoWidthPercent != 100) add("3D ${settings.stereoWidthPercent}%")
            if (settings.crossfeedEnabled) add("BS2B")
            if (settings.carCompressorEnabled) add("Kompresor")
            if (settings.limiterEnabled) add("Limiter")
        }
        parts.joinToString(" · ")
    }
    val isBt = outputRoute.deviceTypeLabel.contains("Bluetooth", ignoreCase = true) ||
        outputRoute.bluetoothCodec.isNotBlank()

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (audioFormat.isHiRes || settings.bitPerfectDirect) {
            Color(0xFF10B981).copy(alpha = 0.14f)
        } else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
        border = BorderStroke(
            1.dp,
            if (audioFormat.isHiRes || settings.bitPerfectDirect) Color(0xFF10B981).copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (isBt) Icons.Rounded.BluetoothAudio else Icons.Rounded.Speaker,
                        contentDescription = null,
                        tint = if (audioFormat.isHiRes || settings.bitPerfectDirect) Color(0xFF10B981) else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (audioFormat.isHiRes) "Ścieżka sygnału · HI-RES" else "Ścieżka sygnału (Signal Path)",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (audioFormat.isHiRes || settings.bitPerfectDirect) Color(0xFF10B981) else MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onRefresh, modifier = Modifier.size(28.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Odśwież wyjście audio",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
                Text(
                    text = "Źródło: $sourceStr",
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = "Silnik: $dspStr",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "Wyjście: ${outputRoute.routeName} (${outputRoute.toCompactBadge()})",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (settings.perDeviceAudioProfilesEnabled && activeDeviceProfileLabel.isNotBlank()) {
                Text(
                    text = "Auto-profil urządzenia: $activeDeviceProfileLabel (zapisywany automatycznie)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun MasteringAuditHudCard(
    telemetry: MasteringTelemetrySnapshot,
    audioFormat: AudioFormatBadge
) {
    val verdictColor = when (telemetry.auditVerdict) {
        LosslessAuditVerdict.VERIFIED_LOSSLESS -> Color(0xFF10B981)
        LosslessAuditVerdict.POSSIBLE_TRANSCODE_320K -> Color(0xFFF59E0B)
        LosslessAuditVerdict.SUSPECT_FAKE_FLAC_128K -> Color(0xFFEF4444)
        LosslessAuditVerdict.LOSSY_SOURCE -> MaterialTheme.colorScheme.onSurfaceVariant
        LosslessAuditVerdict.ANALYZING -> Color(0xFF00C2D1)
    }

    val drColor = when {
        telemetry.dynamicRangeDr >= 12 -> Color(0xFF10B981)
        telemetry.dynamicRangeDr >= 8 -> Color(0xFF00C2D1)
        telemetry.dynamicRangeDr > 0 -> Color(0xFFF59E0B)
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, verdictColor.copy(alpha = 0.38f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Verified,
                    contentDescription = null,
                    tint = verdictColor,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Studio Mastering HUD & Audytor FLAC",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = verdictColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                DspValuePill(
                    text = if (telemetry.dynamicRangeDr > 0) "DR${telemetry.dynamicRangeDr}" else "DR--",
                    highlighted = telemetry.dynamicRangeDr >= 10
                )
            }

            // Live 3-metric telemetry strip: LUFS | True Peak | Cutoff
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MasteringMetricTile(
                    label = "Głośność",
                    value = if (telemetry.momentaryLufs <= -58f) "-- LUFS"
                    else String.format(Locale.US, "%.1f LUFS", telemetry.momentaryLufs),
                    accent = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
                MasteringMetricTile(
                    label = "True Peak",
                    value = if (telemetry.truePeakDbfs <= -58f) "-- dB"
                    else String.format(Locale.US, "%.1f dB", telemetry.truePeakDbfs),
                    accent = if (telemetry.isClippingRisk) Color(0xFFEF4444) else Color(0xFF10B981),
                    modifier = Modifier.weight(1f)
                )
                MasteringMetricTile(
                    label = "Pasmo FFT",
                    value = if (telemetry.detectedCutoffKhz <= 0.5f) "-- kHz"
                    else String.format(Locale.US, "%.1f kHz", telemetry.detectedCutoffKhz),
                    accent = verdictColor,
                    modifier = Modifier.weight(1f)
                )
            }

            // Live Stereo Phase Correlation Meter (-1.0 .. 0 .. +1.0)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Korelacja fazy stereo L↔R",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = String.format(Locale.US, "%+.2f", telemetry.phaseCorrelation),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (telemetry.phaseCorrelation < 0f) Color(0xFFEF4444) else Color(0xFF10B981)
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                ) {
                    Canvas(modifier = Modifier.fillMaxWidth().height(8.dp)) {
                        val midX = size.width * 0.5f
                        val norm = telemetry.phaseCorrelation.coerceIn(-1f, 1f)
                        val barEnd = midX + norm * (size.width * 0.5f)
                        val left = minOf(midX, barEnd)
                        val width = kotlin.math.abs(barEnd - midX).coerceAtLeast(3.dp.toPx())
                        drawRect(
                            color = if (norm < 0f) Color(0xFFEF4444) else Color(0xFF10B981),
                            topLeft = Offset(left, 0f),
                            size = androidx.compose.ui.geometry.Size(width, size.height)
                        )
                        // Center 0.0 reference tick
                        drawLine(
                            color = Color.White.copy(alpha = 0.55f),
                            start = Offset(midX, 0f),
                            end = Offset(midX, size.height),
                            strokeWidth = 1.5.dp.toPx()
                        )
                    }
                }
            }

            // Verdict & DR grade footer
            Text(
                text = buildString {
                    if (telemetry.momentaryLufs <= -58f && telemetry.analyzedFrames == 0) {
                        append("Włącz muzykę, radio lub audiobooka, aby uruchomić audyt 64-bit na żywo.")
                    } else {
                        append(telemetry.dynamicRangeGradePl())
                        append(" · ")
                        if (telemetry.auditVerdict == LosslessAuditVerdict.ANALYZING) {
                            append("Analizuję spektrum 64-bit (${telemetry.analyzedFrames.coerceAtMost(10)}/10)...")
                        } else {
                            append(telemetry.auditVerdict.labelPl)
                        }
                    }
                },
                style = MaterialTheme.typography.labelMedium,
                color = if (telemetry.dynamicRangeDr > 0) drColor else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun MasteringMetricTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = accent,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun EqCurveCanvas(
    bands: List<Float>,
    accentColor: Color,
    gridColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val padX = 14.dp.toPx()
        val padY = 10.dp.toPx()
        val usableW = (w - padX * 2).coerceAtLeast(1f)
        val usableH = (h - padY * 2).coerceAtLeast(1f)
        val midY = padY + usableH / 2f

        drawLine(
            color = gridColor.copy(alpha = 0.65f),
            start = Offset(padX, midY),
            end = Offset(w - padX, midY),
            strokeWidth = 1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
        )

        val count = bands.size.coerceAtLeast(2)
        val points = bands.mapIndexed { i, db ->
            val x = padX + usableW * (i.toFloat() / (count - 1).toFloat())
            val norm = (db.coerceIn(-6f, 6f) / 6f)
            val y = midY - norm * (usableH / 2f)
            Offset(x, y)
        }

        points.forEach { pt ->
            drawLine(
                color = gridColor.copy(alpha = 0.3f),
                start = Offset(pt.x, padY),
                end = Offset(pt.x, h - padY),
                strokeWidth = 1.dp.toPx()
            )
        }

        val curvePath = Path().apply {
            moveTo(points.first().x, points.first().y)
            for (i in 0 until points.lastIndex) {
                val p0 = points[i]
                val p1 = points[i + 1]
                val cx = (p0.x + p1.x) / 2f
                cubicTo(cx, p0.y, cx, p1.y, p1.x, p1.y)
            }
        }

        val fillPath = Path().apply {
            addPath(curvePath)
            lineTo(points.last().x, h - padY)
            lineTo(points.first().x, h - padY)
            close()
        }

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(accentColor.copy(alpha = 0.30f), Color.Transparent),
                startY = padY,
                endY = h - padY
            )
        )

        drawPath(
            path = curvePath,
            color = accentColor,
            style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round)
        )

        points.forEach { pt ->
            drawCircle(color = accentColor.copy(alpha = 0.25f), radius = 7.dp.toPx(), center = pt)
            drawCircle(color = accentColor, radius = 3.8.dp.toPx(), center = pt)
        }
    }
}


/** Per-device headphone correction imported from AutoEQ (ParametricEQ.txt). */
@Composable
private fun AutoEqCard(
    activeDeviceKey: String,
    profiles: Map<String, String>,
    pureDirect: Boolean,
    onImport: () -> Unit,
    onRemove: (String) -> Unit
) {
    val current = remember(profiles, activeDeviceKey) { pl.radiodrive.app.data.AutoEq.decode(profiles[activeDeviceKey]) }
    val others = remember(profiles, activeDeviceKey) {
        profiles.filterKeys { it != activeDeviceKey }.mapNotNull { (k, v) -> pl.radiodrive.app.data.AutoEq.decode(v)?.let { k to it } }
    }
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("AutoEQ · korekcja słuchawek", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                "Teraz gra: ${pl.radiodrive.app.data.AutoEq.deviceLabel(activeDeviceKey)}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (current != null) {
                Text(
                    "Aktywny profil: ${current.name} · ${current.filters.size} filtrów · preamp " +
                        String.format(Locale.US, "%.1f dB", current.preampDb) +
                        if (pureDirect) " (wyłączony w Bit-Perfect)" else "",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (pureDirect) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary
                )
            } else {
                Text(
                    "Pobierz plik „ParametricEQ.txt” dla swoich słuchawek z autoeq.app (lub repozytorium AutoEQ) i zaimportuj go. " +
                        "Profil włącza się sam, gdy te słuchawki są podłączone.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                androidx.compose.material3.FilledTonalButton(onClick = onImport) {
                    Text(if (current == null) "Importuj ParametricEQ.txt" else "Zmień profil")
                }
                if (current != null) {
                    androidx.compose.material3.OutlinedButton(onClick = { onRemove(activeDeviceKey) }) { Text("Usuń") }
                }
            }
            if (others.isNotEmpty()) {
                Text("Inne urządzenia", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                others.forEach { (key, eq) ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "${pl.radiodrive.app.data.AutoEq.deviceLabel(key)} · ${eq.name}",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        androidx.compose.material3.TextButton(onClick = { onRemove(key) }) { Text("Usuń") }
                    }
                }
            }
        }
    }
}
