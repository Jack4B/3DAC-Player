package pl.radiodrive.app.ui.screens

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Hearing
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.radiodrive.app.data.AutoEq
import pl.radiodrive.app.data.HearingCorrection
import pl.radiodrive.app.data.HearingProfile
import pl.radiodrive.app.data.HearingSettings
import pl.radiodrive.app.data.SalonMode
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.ui.HearingTestController
import pl.radiodrive.app.ui.HearingTestState
import pl.radiodrive.app.ui.HearingTestStep
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import pl.radiodrive.app.ui.components.rememberExpandedSheetState
import pl.radiodrive.app.ui.theme.AppShapes

/** Everything the hearing correction settings need from the ViewModel. */
class HearingActions(
    val update: ((HearingSettings) -> HearingSettings) -> Unit,
    val openTest: () -> Unit,
    val test: HearingTestController,
    val saveTest: () -> Unit,
    val deleteProfile: (String) -> Unit
)

private val LeftEarColor = Color(0xFF3B82F6)
private val RightEarColor = Color(0xFFEF4444)

internal fun hearingHubSubtitle(state: PlayerUiState, hearing: HearingSettings): String = when {
    !hearing.enabled -> "Wyłączona · test słuchu w ciszy, korekcja dla każdego ucha"
    state.settings.bitPerfectDirect -> "Nie działa przy „Dźwięk bez żadnych zmian”"
    hearing.profileFor(state.activeDeviceKey) == null -> "Zrób test w tych słuchawkach"
    else -> "Działa · siła ${hearing.strengthPercent}%"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HearingSettingsSection(state: PlayerUiState, hearing: HearingSettings, actions: HearingActions) {
    val test by actions.test.state.collectAsStateWithLifecycle()
    val profile = hearing.profileFor(state.activeDeviceKey)
    val deviceLabel = state.activeDeviceProfileLabel.ifBlank { AutoEq.deviceLabel(state.activeDeviceKey) }

    SettingsGroupCard("Korekcja słuchu") {
        SettingsSwitchRow(
            title = "Włącz korekcję słuchu",
            subtitle = "Wyrównuje pasma i balans lewe/prawe ucho według Twojego testu, osobno dla każdych słuchawek. " +
                "Wyłączona nie zmienia dźwięku ani o bit.",
            checked = hearing.enabled,
            onCheckedChange = { on -> actions.update { it.copy(enabled = on) } }
        )
        if (hearing.enabled && state.settings.bitPerfectDirect) {
            Text(
                "„Dźwięk bez żadnych zmian” jest włączony, więc korekcja nie działa.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.tertiary
            )
        }
    }

    SettingsGroupCard("Test słuchu") {
        Text("Słuchawki teraz: $deviceLabel", style = MaterialTheme.typography.bodyLarge)
        if (profile != null) {
            val date = remember(profile.testedAtMs) {
                DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.forLanguageTag("pl-PL")).format(Date(profile.testedAtMs))
            }
            Text("Test z $date. ${HearingCorrection.summary(profile)}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            HearingBoostChart(profile, hearing.strengthPercent)
        } else {
            Text(
                "Ok. 4 minuty w cichym miejscu: krótkie tony najpierw w lewym, potem w prawym uchu, w 8 pasmach. " +
                    "Odpowiadasz, czy je słyszysz.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (state.activeDeviceKey == "SPEAKER") {
            Text(
                "Teraz gra głośnik telefonu. Test wymaga słuchawek: każde ucho jest badane osobno.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.tertiary
            )
        }
        Button(onClick = actions.openTest, modifier = Modifier.fillMaxWidth(), enabled = state.activeDeviceKey != "SPEAKER") {
            Icon(Icons.Rounded.Hearing, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(if (profile == null) "  Zrób test słuchu" else "  Powtórz test")
        }
        val keys = hearing.profiles.keys.sortedBy { it != state.activeDeviceKey }
        if (keys.isNotEmpty()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            Text("Zapisane testy", style = MaterialTheme.typography.labelLarge)
        }
        keys.forEach { key ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(
                    AutoEq.deviceLabel(key) + if (key == state.activeDeviceKey) " (teraz)" else "",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { actions.deleteProfile(key) }) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Usuń test ${AutoEq.deviceLabel(key)}")
                }
            }
        }
    }

    if (profile != null) {
        SettingsGroupCard("Siła korekcji") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(25, 50, 75, 100, 125, 150).forEach { pct ->
                    FilterChip(
                        selected = hearing.strengthPercent == pct,
                        onClick = { actions.update { it.copy(strengthPercent = pct) } },
                        label = { Text("$pct%") }
                    )
                }
            }
            Text(
                "Podbicie do +${HearingCorrection.MAX_BOOST_DB.roundToInt()} dB na pasmo, całość ściszana tak, by nic nie przesterowało. " +
                    "Różnice mniejsze niż ${HearingCorrection.DEAD_ZONE_DB.roundToInt()} dB są pomijane jako błąd pomiaru.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    SettingsGroupCard("Dobrze wiedzieć") {
        Text(
            "To nie jest badanie lekarskie: telefon i słuchawki nie są skalibrowane, więc liczą się tylko różnice między pasmami i uszami. " +
                "Jeśli słyszysz wyraźnie gorzej jednym uchem albo masz szumy w uszach, idź do laryngologa lub audiologa. " +
                "Korekcja działa razem z Trybem Salon: najpierw wyrównuje słuch, a Salon dokłada swoje przy suszarce.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    test?.let { HearingTestSheet(it, hearing, actions) }
}

/** Boost per band for both ears, side by side (left blue, right red). */
@Composable
private fun HearingBoostChart(profile: HearingProfile, strengthPercent: Int) {
    val (lossL, lossR) = remember(profile) { HearingCorrection.relativeLossDb(profile) }
    val bL = HearingCorrection.targetBoostsDb(lossL, strengthPercent)
    val bR = HearingCorrection.targetBoostsDb(lossR, strengthPercent)
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        EarLegend(LeftEarColor, "Lewe ucho")
        EarLegend(RightEarColor, "Prawe ucho")
    }
    Row(
        modifier = Modifier.fillMaxWidth().height(110.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        for (i in 0 until SalonMode.BAND_COUNT) {
            Column(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Bottom
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
                    EarBar(bL[i], LeftEarColor)
                    EarBar(bR[i], RightEarColor)
                }
                Text(
                    SalonMode.bandLabel(i).replace(" kHz", "k").replace(" Hz", ""),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun EarBar(db: Double, color: Color) {
    Box(
        modifier = Modifier
            .padding(vertical = 2.dp)
            .width(10.dp)
            .height((3 + 64 * (db / HearingCorrection.MAX_BOOST_DB)).dp)
            .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
            .background(color.copy(alpha = 0.45f + 0.55f * (db / HearingCorrection.MAX_BOOST_DB).toFloat().coerceIn(0f, 1f)))
    )
}

@Composable
private fun EarLegend(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(10.dp).clip(AppShapes.bar).background(color))
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HearingTestSheet(st: HearingTestState, hearing: HearingSettings, actions: HearingActions) {
    val sheetState = rememberExpandedSheetState()
    val c = actions.test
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
                Icon(Icons.Rounded.Hearing, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Column {
                    Text("Test słuchu", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(st.deviceLabel, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            when (st.step) {
                HearingTestStep.INTRO -> {
                    listOf(
                        "1. Usiądź w cichym miejscu. Wyłącz ANC lub tryb przezroczystości, jeśli słuchawki je mają.",
                        "2. Załóż słuchawki prawidłowo: lewa na lewe ucho (L), prawa na prawe (R).",
                        "3. Ustaw głośność na zwykły poziom słuchania (ok. połowy) i nie zmieniaj jej do końca testu.",
                        "4. Usłyszysz po trzy ciche tony, najpierw w lewym, potem w prawym uchu. Odpowiadaj uczciwie — zgadywanie psuje wynik."
                    ).forEach { Text(it, style = MaterialTheme.typography.bodyLarge) }
                    Button(onClick = c::begin, modifier = Modifier.fillMaxWidth()) { Text("Jest cicho, zaczynamy") }
                    TextButton(onClick = c::close) { Text("Anuluj") }
                }

                HearingTestStep.TONES -> {
                    LinearProgressIndicator(progress = { st.progress }, modifier = Modifier.fillMaxWidth())
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.size(12.dp).clip(AppShapes.bar).background(if (st.rightEar) RightEarColor else LeftEarColor))
                        Text(
                            (if (st.rightEar) "Prawe ucho" else "Lewe ucho") +
                                " · pasmo ${st.band + 1} z ${SalonMode.BAND_COUNT}: ${SalonMode.bandLabel(st.band)}",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    Text(
                        if (st.playing) "Słuchaj…" else "Czy słyszysz trzy krótkie tony?",
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (st.playing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(onClick = { c.answer(true) }, enabled = !st.playing, modifier = Modifier.weight(1f).height(56.dp)) { Text("Słyszę") }
                        FilledTonalButton(onClick = { c.answer(false) }, enabled = !st.playing, modifier = Modifier.weight(1f).height(56.dp)) { Text("Nie słyszę") }
                    }
                    OutlinedButton(onClick = c::playCurrent, enabled = !st.playing) {
                        Icon(Icons.Rounded.Replay, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("  Powtórz")
                    }
                    Text(
                        "Poziom tonu: ${st.levelDb.roundToInt()} dBFS",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(onClick = c::close) { Text("Przerwij test") }
                }

                HearingTestStep.RESULT -> {
                    val profile = remember(st.left, st.right) { HearingProfile(st.left, st.right) }
                    Text("Wynik", style = MaterialTheme.typography.titleMedium)
                    Text(HearingCorrection.summary(profile), style = MaterialTheme.typography.bodyLarge)
                    HearingBoostChart(profile, hearing.strengthPercent)
                    Button(onClick = actions.saveTest, modifier = Modifier.fillMaxWidth()) { Text("Zapisz i włącz dla tych słuchawek") }
                    TextButton(onClick = c::close) { Text("Odrzuć") }
                }
            }
        }
    }
}
