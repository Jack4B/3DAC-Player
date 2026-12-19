package pl.radiodrive.app.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.radiodrive.app.audio.SalonMic
import pl.radiodrive.app.audio.SalonRuntime
import pl.radiodrive.app.data.AutoEq
import pl.radiodrive.app.data.SalonMode
import pl.radiodrive.app.data.SalonProfile
import pl.radiodrive.app.data.SalonSettings
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.ui.SalonCalibrationController
import pl.radiodrive.app.ui.SalonCalibrationState
import pl.radiodrive.app.ui.SalonCalibrationStep
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/** Everything the Salon mode settings need from the ViewModel. */
class SalonActions(
    val update: ((SalonSettings) -> SalonSettings) -> Unit,
    val openCalibration: () -> Unit,
    val calibration: SalonCalibrationController,
    val saveCalibration: () -> Unit,
    val deleteProfile: (String) -> Unit,
    val startListening: () -> Unit
)

/** Hub card subtitle for Settings → Salon mode. */
internal fun salonHubSubtitle(state: PlayerUiState, salon: SalonSettings): String = when {
    !salon.enabled -> "Wyłączony · korekcja szumu suszarki w słuchawkach"
    state.settings.bitPerfectDirect -> "Nie działa przy Bit-Perfect Direct"
    salon.profileFor(state.activeDeviceKey) == null -> "Skalibruj te słuchawki przy suszarce"
    state.salonActive -> "Korekcja włączona teraz"
    salon.autoDetect -> "Czeka na suszarkę (mikrofon)"
    else -> "Gotowy · włączasz ręcznie lub kafelkiem"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SalonSettingsSection(
    state: PlayerUiState,
    salon: SalonSettings,
    actions: SalonActions
) {
    val context = LocalContext.current
    var micGranted by remember { mutableStateOf(SalonMic.hasPermission(context)) }
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        micGranted = granted
        if (granted && salon.enabled && salon.autoDetect) actions.startListening()
    }
    val listening by SalonRuntime.listening.collectAsStateWithLifecycle()
    val dryer by SalonRuntime.dryerDetected.collectAsStateWithLifecycle()
    val micLevel by SalonRuntime.micLevelDb.collectAsStateWithLifecycle()
    val calibration by actions.calibration.state.collectAsStateWithLifecycle()
    val profile = salon.profileFor(state.activeDeviceKey)
    val deviceLabel = state.activeDeviceProfileLabel.ifBlank { AutoEq.deviceLabel(state.activeDeviceKey) }

    SettingsGroupCard("Tryb Salon (praca przy suszarce)") {
        SettingsSwitchRow(
            title = "Włącz Tryb Salon",
            subtitle = "Podbija pasma, które zagłusza suszarka, tylko gdy suszarka pracuje. " +
                "Gdy jest wyłączony albo czeka, dźwięk jest bit w bit taki sam jak bez niego.",
            checked = salon.enabled,
            onCheckedChange = { on -> actions.update { it.copy(enabled = on) } }
        )
        if (salon.enabled) {
            val status = when {
                state.settings.bitPerfectDirect -> "Bit-Perfect Direct jest włączony, więc Tryb Salon nie zmienia dźwięku."
                profile == null -> "Brak kalibracji dla: $deviceLabel. Skalibruj je poniżej."
                state.salonActive -> "Teraz: korekcja włączona."
                salon.autoDetect && listening -> if (dryer) "Słychać suszarkę." else "Teraz: cisza, korekcja czeka na suszarkę."
                salon.autoDetect -> "Nasłuch ruszy po otwarciu aplikacji (Android wymaga, by mikrofon startował przy otwartej aplikacji)."
                else -> "Teraz: korekcja wyłączona. Włącz ją przełącznikiem, kafelkiem lub widżetem."
            }
            Text(
                status,
                style = MaterialTheme.typography.bodyMedium,
                color = if (state.salonActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = if (state.salonActive) FontWeight.SemiBold else FontWeight.Normal
            )
        }
    }

    if (!salon.enabled) {
        SalonHearingInfo()
        return
    }

    SettingsGroupCard("Kalibracja słuchawek") {
        Text("Słuchawki teraz: $deviceLabel", style = MaterialTheme.typography.bodyLarge)
        if (profile != null) {
            val date = remember(profile.calibratedAtMs) {
                DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.forLanguageTag("pl-PL")).format(Date(profile.calibratedAtMs))
            }
            Text(
                "Skalibrowane $date. Słupki pokazują podbicie pasm przy obecnej sile korekcji (muzyka).",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            SalonBoostChart(SalonMode.targetBoostsDb(profile, salon.strengthPercent, speech = false))
            if (SalonMode.exceedsCorrection(profile)) SalonExceedsWarning()
        } else {
            Text(
                "Kalibracja trwa ok. 3 minuty: załóż słuchawki z ANC jak do pracy, włącz suszarkę i odpowiadaj, czy słyszysz krótkie tony.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (state.activeDeviceKey == "SPEAKER") {
            Text(
                "Teraz gra głośnik telefonu. Podłącz słuchawki przed kalibracją: zapisuje się osobno dla każdych słuchawek.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.tertiary
            )
        }
        Button(onClick = actions.openCalibration, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Rounded.Hearing, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(if (profile == null) "  Kalibruj przy suszarce" else "  Kalibruj ponownie")
        }
        val others = salon.profiles.keys.filter { it != state.activeDeviceKey }
        if (others.isNotEmpty()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            Text("Inne skalibrowane słuchawki", style = MaterialTheme.typography.labelLarge)
        }
        (if (profile != null) listOf(state.activeDeviceKey) + others else others).forEach { key ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(
                    AutoEq.deviceLabel(key) + if (key == state.activeDeviceKey) " (teraz)" else "",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { actions.deleteProfile(key) }) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Usuń kalibrację ${AutoEq.deviceLabel(key)}")
                }
            }
        }
    }

    SettingsGroupCard("Włączanie korekcji") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(
                selected = salon.autoDetect,
                onClick = {
                    actions.update { it.copy(autoDetect = true) }
                    if (micGranted) actions.startListening() else micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                },
                leadingIcon = { Icon(Icons.Rounded.Mic, contentDescription = null, modifier = Modifier.size(18.dp)) },
                label = { Text("Automatycznie (mikrofon)") }
            )
            FilterChip(
                selected = !salon.autoDetect,
                onClick = { actions.update { it.copy(autoDetect = false) } },
                label = { Text("Ręcznie") }
            )
        }
        if (salon.autoDetect) {
            Text(
                "Telefon słucha tylko głośności otoczenia (nic nie jest nagrywane ani zapisywane). Android pokazuje wtedy zieloną kropkę " +
                    "i stałe powiadomienie. Nasłuch startuje przy otwartej aplikacji i działa w tle, dopóki go nie wyłączysz.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!micGranted) {
                FilledTonalButton(onClick = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) }) { Text("Zezwól na mikrofon") }
            } else if (listening) {
                val level = micLevel
                Text(
                    "Mikrofon: " + (if (level != null) "${level.roundToInt()} dBFS" else "…") +
                        if (dryer) " · suszarka: słychać" else " · suszarka: cisza",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            if (profile?.micDryerDb == null && micGranted) {
                Text(
                    "Wskazówka: kalibracja z mikrofonem dopasowuje próg wykrywania do Twojej suszarki.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        SettingsSwitchRow(
            title = "Korekcja włączona teraz",
            subtitle = "Wymusza korekcję bez względu na mikrofon. To samo robi kafelek „Tryb Salon” w szybkich ustawieniach i przycisk na widżecie 2×2.",
            checked = salon.manualActive,
            onCheckedChange = { on -> actions.update { it.copy(manualActive = on) } }
        )
    }

    SettingsGroupCard("Brzmienie") {
        Text("Siła korekcji", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(50, 75, 100, 125, 150).forEach { pct ->
                FilterChip(
                    selected = salon.strengthPercent == pct,
                    onClick = { actions.update { it.copy(strengthPercent = pct) } },
                    label = { Text("$pct%") }
                )
            }
        }
        Text(
            "Podbicie jest ograniczone do +${SalonMode.MAX_BOOST_DB.roundToInt()} dB na pasmo, a całość ściszana o tyle, by nic nie przesterowało. " +
                "Zmiany wchodzą płynnie w ok. 1 s.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        SettingsSwitchRow(
            title = "Wyraźna mowa (audiobooki i podcasty)",
            subtitle = "Dodatkowo lekko podbija zakres 2–3 kHz i wyrównuje głośność lektora, żeby ciche zdania nie ginęły w szumie. Muzyki nie dotyczy.",
            checked = salon.speechClarity,
            onCheckedChange = { on -> actions.update { it.copy(speechClarity = on) } }
        )
    }

    SettingsGroupCard("Ochrona słuchu") {
        Text("Limit głośności, gdy korekcja działa", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(0, 60, 70, 80, 90).forEach { pct ->
                FilterChip(
                    selected = salon.volumeCapPercent == pct,
                    onClick = { actions.update { it.copy(volumeCapPercent = pct) } },
                    label = { Text(if (pct == 0) "Bez limitu" else "$pct%") }
                )
            }
        }
        Text("Przypomnienie o przerwie", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(0, 45, 60, 90, 120).forEach { min ->
                FilterChip(
                    selected = salon.breakReminderMin == min,
                    onClick = { actions.update { it.copy(breakReminderMin = min) } },
                    label = { Text(if (min == 0) "Wyłączone" else "$min min") }
                )
            }
        }
    }
    SalonHearingInfo()

    calibration?.let { SalonCalibrationSheet(it, salon, actions) }
}

@Composable
private fun SalonHearingInfo() {
    SettingsGroupCard("Dobrze wiedzieć") {
        Text(
            "Blaster ma ok. 95–105 dB. Żadna aplikacja nie wytnie go w słuchawkach: to robi ANC Twoich słuchawek. " +
                "Tryb Salon dba o to, żeby muzyka i lektor były zrozumiałe bez podkręcania całej głośności, " +
                "bo przekrzykiwanie suszarki szybko męczy słuch. Najlepiej działa z dobrze dopasowanymi nausznikami i ANC na najwyższym poziomie.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SalonExceedsWarning() {
    Text(
        "Suszarka zagłusza niektóre pasma bardziej, niż korekcja może bezpiecznie nadrobić. Sprawdź dopasowanie nauszników i poziom ANC.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.tertiary
    )
}

@Composable
private fun SalonBoostChart(boostsDb: DoubleArray) {
    val accent = MaterialTheme.colorScheme.primary
    Row(
        modifier = Modifier.fillMaxWidth().height(110.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        boostsDb.forEachIndexed { i, db ->
            Column(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Bottom
            ) {
                Text("+${"%.1f".format(Locale.US, db)}", style = MaterialTheme.typography.labelSmall)
                Box(
                    modifier = Modifier
                        .padding(vertical = 2.dp)
                        .fillMaxWidth()
                        .height((4 + 56 * (db / SalonMode.MAX_BOOST_DB)).dp)
                        .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                        .background(accent.copy(alpha = 0.35f + 0.65f * (db / SalonMode.MAX_BOOST_DB).toFloat().coerceIn(0f, 1f)))
                )
                Text(
                    SalonMode.bandLabel(i).replace(" kHz", "k").replace(" Hz", ""),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SalonCalibrationSheet(
    st: SalonCalibrationState,
    salon: SalonSettings,
    actions: SalonActions
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var micGranted by remember { mutableStateOf(SalonMic.hasPermission(context)) }
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { micGranted = it }
    val c = actions.calibration

    ModalBottomSheet(onDismissRequest = c::close, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Rounded.Air, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Column {
                    Text("Kalibracja przy suszarce", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(st.deviceLabel, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            when (st.step) {
                SalonCalibrationStep.INTRO -> {
                    listOf(
                        "1. Załóż słuchawki i włącz ANC tak, jak przy pracy.",
                        "2. Włącz suszarkę na zwykłej mocy, w typowej odległości (np. na stole).",
                        "3. Ustaw głośność telefonu na poziomie, którego zwykle słuchasz, i nie zmieniaj jej w trakcie.",
                        "4. Usłyszysz po trzy krótkie tony w 8 pasmach. Odpowiadaj, czy je słyszysz. Odtwarzanie zostanie wstrzymane."
                    ).forEach { Text(it, style = MaterialTheme.typography.bodyLarge) }
                    if (st.deviceKey == "SPEAKER") {
                        Text(
                            "Uwaga: teraz gra głośnik telefonu, nie słuchawki.",
                            color = MaterialTheme.colorScheme.tertiary,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    if (!micGranted) {
                        Text(
                            "Opcjonalnie: mikrofon zmierzy głośność suszarki, żeby automatyczne wykrywanie wiedziało, kiedy pracuje.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedButton(onClick = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) }) {
                            Icon(Icons.Rounded.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("  Zezwól na mikrofon")
                        }
                    }
                    Button(onClick = c::begin, modifier = Modifier.fillMaxWidth()) { Text("Suszarka pracuje, zaczynamy") }
                    TextButton(onClick = c::close) { Text("Anuluj") }
                }

                SalonCalibrationStep.BANDS -> {
                    LinearProgressIndicator(progress = { st.progress }, modifier = Modifier.fillMaxWidth())
                    Text(
                        "Pasmo ${st.band + 1} z ${SalonMode.BAND_COUNT}: ${SalonMode.bandLabel(st.band)}",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        if (st.playing) "Słuchaj…" else "Czy słyszysz trzy krótkie tony przez szum suszarki?",
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (st.playing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(onClick = { c.answer(true) }, enabled = !st.playing, modifier = Modifier.weight(1f).height(56.dp)) {
                            Text("Słyszę")
                        }
                        FilledTonalButton(onClick = { c.answer(false) }, enabled = !st.playing, modifier = Modifier.weight(1f).height(56.dp)) {
                            Text("Nie słyszę")
                        }
                    }
                    OutlinedButton(onClick = c::playCurrent, enabled = !st.playing) {
                        Icon(Icons.Rounded.Replay, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("  Powtórz")
                    }
                    Text(
                        "Poziom tonu: ${st.levelDb.roundToInt()} dBFS" + if (st.micOpen) " · mikrofon mierzy suszarkę" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(onClick = c::close) { Text("Przerwij kalibrację") }
                }

                SalonCalibrationStep.QUIET -> {
                    Text(
                        "Pasma gotowe. Teraz wyłącz suszarkę i zmierz ciszę (4 s): dzięki temu wykrywanie lepiej odróżni pracę suszarki od rozmów i muzyki w salonie.",
                        style = MaterialTheme.typography.bodyLarge
                    )
                    if (st.measuringQuiet) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text("Mierzę ciszę…", style = MaterialTheme.typography.bodyMedium)
                    } else {
                        Button(onClick = c::measureQuiet, modifier = Modifier.fillMaxWidth()) { Text("Suszarka wyłączona, zmierz") }
                        TextButton(onClick = c::skipQuiet) { Text("Pomiń") }
                    }
                }

                SalonCalibrationStep.RESULT -> {
                    val profile = remember(st.thresholds, st.micDryerDb, st.micQuietDb) {
                        SalonProfile(st.thresholds, st.micDryerDb, st.micQuietDb)
                    }
                    Text("Wynik: podbicie pasm przy sile ${salon.strengthPercent}%", style = MaterialTheme.typography.titleMedium)
                    SalonBoostChart(SalonMode.targetBoostsDb(profile, salon.strengthPercent, speech = false))
                    if (SalonMode.exceedsCorrection(profile)) SalonExceedsWarning()
                    val dryer = st.micDryerDb
                    if (dryer != null) {
                        Text(
                            "Suszarka w mikrofonie: ${dryer.roundToInt()} dBFS" +
                                (st.micQuietDb?.let { " · cisza: ${it.roundToInt()} dBFS" } ?: ""),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Button(onClick = actions.saveCalibration, modifier = Modifier.fillMaxWidth()) { Text("Zapisz dla tych słuchawek") }
                    TextButton(onClick = c::close) { Text("Odrzuć") }
                }
            }
        }
    }
}
