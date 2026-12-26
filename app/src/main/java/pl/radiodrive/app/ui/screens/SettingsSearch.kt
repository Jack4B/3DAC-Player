package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.text.Normalizer
import kotlinx.coroutines.delay
import pl.radiodrive.app.ui.theme.AppShapes

/** What can be found by typing in the settings. Titles are the same as on the screens. */
internal object SettingsSearch {
    /** [words] are other names people use for it, the technical one included. No [section]: it opens by itself (statistics). */
    data class Entry(val section: SettingsSection?, val title: String, val words: String, val advanced: Boolean = false)

    val entries = listOf(
        Entry(SettingsSection.APPEARANCE, "Motyw i paleta barw", "ciemny jasny kolor akcent wygląd dark"),
        Entry(SettingsSection.APPEARANCE, "Czarne tło", "amoled oled czerń ciemny bateria"),
        Entry(SettingsSection.APPEARANCE, "Efekty szkła", "glass rozmycie blur przezroczystość dolny pasek płynność"),
        Entry(SettingsSection.APPEARANCE, "Wibracje przy dotyku", "haptyka drganie wibracja dotyk przyciski"),
        Entry(SettingsSection.APPEARANCE, "Tło w rytm muzyki", "animacja kolory okładki puls bit wizualizacja bateria"),
        Entry(SettingsSection.APPEARANCE, "„Na biurko” na ładowarce", "zegar stacja dokująca ładowanie nocny stolik wygaszacz ekran"),
        Entry(SettingsSection.APPEARANCE, "Neonowe intro przy uruchomieniu", "animacja start"),
        Entry(SettingsSection.APPEARANCE, "Dolny pasek nawigacji (kolejność)", "zakładki karty menu"),
        Entry(SettingsSection.APPEARANCE, "Zawartość ekranu Start", "sekcje kolejność ukryj kontynuuj miks dojazd strona główna"),
        Entry(SettingsSection.APPEARANCE, "Domyślne ekrany i siatka", "startowa zakładka kolumny kafelki"),
        Entry(SettingsSection.AUDIO, "Korektor i brzmienie", "eq equalizer bas preset dsp studio"),
        Entry(SettingsSection.AUDIO, "Dźwięk bez żadnych zmian", "bit-perfect pure direct flac hi-res dac usb", advanced = true),
        Entry(SettingsSection.AUDIO, "Osobne ustawienia dla każdego urządzenia", "profil bluetooth słuchawki głośnik dac auto-profile dsp", advanced = true),
        Entry(SettingsSection.AUDIO, "Pełny dźwięk przy cichym słuchaniu", "iso-226 kontur loudness fletcher bas noc"),
        Entry(SettingsSection.AUDIO, "Korektor dobierany do źródła", "auto-eq radio audiobook muzyka", advanced = true),
        Entry(SettingsSection.AUDIO, "Wyrównanie głośności w aucie", "kompresor dynamika samochód cicho głośno"),
        Entry(SettingsSection.AUDIO, "Ochrona przed przesterem", "limiter true-peak clipping trzaski zniekształcenia", advanced = true),
        Entry(SettingsSection.AUDIO, "Odtwarzanie i pamięć sesji", "powtarzanie crossfade fade wyciszanie gapless przerwa między utworami"),
        Entry(SettingsSection.AUDIO, "Pamiętaj, co grało ostatnio", "wznów sesja start"),
        Entry(SettingsSection.AUDIO, "Graj od razu po uruchomieniu", "autoodtwarzanie autoplay start"),
        Entry(SettingsSection.AUDIO, "Odtwarzanie losowe", "shuffle mieszaj"),
        Entry(SettingsSection.AUDIO, "Prawdziwe przenikanie", "crossfade mix płynne przejście"),
        Entry(SettingsSection.ALARM, "Budzik", "alarm drzemka pobudka zegar budzenie"),
        Entry(SettingsSection.RADIO, "Nagrywanie według harmonogramu", "nagraj audycja zapis"),
        Entry(SettingsSection.RADIO, "Cofanie i pauza radia", "timeshift przewiń na żywo bufor wstrzymaj"),
        Entry(SettingsSection.RADIO, "Pomijanie reklam", "ad-guard reklama sekundy cisza akcja"),
        Entry(SettingsSection.RADIO, "Wycinaj reklamy startowe i bloki reklam", "pre-roll icy ad-guard"),
        Entry(SettingsSection.RADIO, "Rozpoznawaj reklamy po dźwięku", "analiza akustyczna pcm", advanced = true),
        Entry(SettingsSection.RADIO, "Rozpoznawanie reklam", "słowa kluczowe czas powrotu filtry", advanced = true),
        Entry(SettingsSection.RADIO, "Link Patrona Radia 357", "patron strumień adres", advanced = true),
        Entry(SettingsSection.SALON, "Tryb Salon (praca przy suszarce)", "groomer szum suszarka hałas"),
        Entry(SettingsSection.SALON, "Kalibracja słuchawek", "mikrofon pomiar"),
        Entry(SettingsSection.SALON, "Wyraźna mowa (audiobooki i podcasty)", "lektor głos"),
        Entry(SettingsSection.SALON, "Ochrona słuchu", "limit głośności przerwa"),
        Entry(SettingsSection.HEARING, "Korekcja słuchu", "ucho balans lewe prawe"),
        Entry(SettingsSection.HEARING, "Test słuchu", "audiogram ucho badanie"),
        Entry(SettingsSection.LIBRARY, "Audyt biblioteki", "duplikaty braki tagi okładki porządek"),
        Entry(SettingsSection.LIBRARY, "Zawartość biblioteki", "skanuj odśwież utwory"),
        Entry(SettingsSection.LIBRARY, "Podpięte foldery biblioteki", "katalog dodaj muzyka folder"),
        Entry(SettingsSection.LIBRARY, "Pobieraj brakujące okładki z internetu", "cover artwork"),
        Entry(SettingsSection.LIBRARY, "Okładki i audiobooki", "cofnij rewind ukryte"),
        Entry(SettingsSection.LIBRARY, "Pamięć podręczna", "cache wyczyść okładki teksty miejsce", advanced = true),
        Entry(SettingsSection.LIBRARY, "Kopia zapasowa", "backup eksport import przywróć nowy telefon json"),
        Entry(SettingsSection.LIBRARY, "Synchronizacja postępów", "drugi telefon drive sync tablet"),
        Entry(SettingsSection.LIBRARY, "ListenBrainz", "last.fm odsłuchy scrobbling", advanced = true),
        Entry(null, "Statystyki słuchania", "wykres czas ranking podsumowanie roku karty wrapped pora dnia godziny tydzień cel"),
        Entry(SettingsSection.CAR_BATTERY, "Graj po połączeniu z autem", "bluetooth samochód autostart auto-start"),
        Entry(SettingsSection.CAR_BATTERY, "Nie wygaszaj ekranu w Trybie Auta", "ekran jazda"),
        Entry(SettingsSection.CAR_BATTERY, "Zakładka po zgaszeniu silnika", "auto-postój parking bluetooth audiobook"),
        Entry(SettingsSection.ALARM, "Rano zapytaj o miejsce sprzed snu", "zasnąłem zasnęłam sen noc drzemka powrót miejsce"),
        Entry(SettingsSection.ALARM, "Potrząśnij, aby przedłużyć minutnik snu", "sen wyłącznik czasowy shake sleep timer"),
        Entry(SettingsSection.CAR_BATTERY, "Dopasowanie do szumu jazdy", "gps road-noise prędkość opony akustyka"),
        Entry(SettingsSection.CAR_BATTERY, "Shizuku", "oem ekspert adb kodek ldac", advanced = true),
        Entry(SettingsSection.CAR_BATTERY, "Praca w tle", "bateria ubijanie oszczędzanie zatrzymuje się przerywa"),
        Entry(SettingsSection.UPDATES, "Aktualizacje", "wersja github nowa pobierz"),
        Entry(SettingsSection.UPDATES, "Gdy wyjdzie nowa wersja", "automatyczna aktualizacja instaluj w tle shizuku powiadom"),
        Entry(SettingsSection.UPDATES, "Zgłoś problem", "błąd dziennik log pomoc diagnostyka"),
        Entry(SettingsSection.PODCASTS, "Podcasty i YouTube", "odcinki kanały subskrypcje logowanie google klucz api"),
        Entry(SettingsSection.PODCASTS, "Układ listy „Nowe”", "wygląd ile odcinków dziennie dni okładki długa lista"),
        Entry(SettingsSection.PODCASTS, "Po odcinku graj dalej z „Do posłuchania”", "kolejka następny"),
        Entry(SettingsSection.PODCASTS, "Wyrównaj głośność głosów", "cicho rozmówca podcast"),
        Entry(SettingsSection.PODCASTS, "Sekcja „Dla Ciebie”", "polecane"),
        Entry(SettingsSection.SPONSORBLOCK, "Pomijaj wstawki w filmach YouTube", "sponsorblock sponsor reklama czołówka powitania zapowiedzi dygresje"),
        Entry(SettingsSection.PODCASTS, "Powiadamiaj o nowych odcinkach", "powiadomienia"),
        Entry(SettingsSection.PODCASTS, "Premiera z dzwonkiem na początek listy", "wkrótce przypomnij transmisja live powiadomienie"),
        Entry(SettingsSection.PODCASTS, "Pobieraj nowe odcinki przez Wi‑Fi", "pobieranie automatyczne offline limit miejsca pobrane")
    )

    /** Whether [title] sits in the closed "Zaawansowane" part of its page. */
    fun isAdvanced(title: String?): Boolean = title != null && entries.any { it.advanced && it.title == title }

    internal fun normalize(text: String): String =
        Normalizer.normalize(text.lowercase().replace('ł', 'l'), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")

    /** Every typed word must begin a word of the title or of [Entry.words]; matches in the title come first. */
    fun find(query: String, hidden: Set<SettingsSection> = emptySet()): List<Entry> {
        val typed = split(query)
        if (typed.isEmpty()) return emptyList()
        return entries.filter { e -> hidden.none { it == e.section } }.mapNotNull { entry ->
            val title = split(entry.title)
            val all = title + split(entry.words) + split(entry.section?.titlePl.orEmpty())
            if (!typed.all { t -> all.any { it.startsWith(t) } }) return@mapNotNull null
            entry to typed.count { t -> title.any { it.startsWith(t) } }
        }.sortedByDescending { it.second }.map { it.first }
    }

    private fun split(text: String) = normalize(text).split(Regex("[^a-z0-9]+")).filter { it.isNotBlank() }
}

/** The title of the option opened from the search. */
internal val LocalSettingsTarget = compositionLocalOf<String?> { null }

/** Scrolls to the option called [title] and marks it when it was picked in the search. */
@Composable
internal fun Modifier.settingsTarget(title: String): Modifier {
    if (LocalSettingsTarget.current != title) return this
    val requester = remember { BringIntoViewRequester() }
    LaunchedEffect(title) {
        // after the screen has slid in
        delay(300)
        requester.bringIntoView()
    }
    return bringIntoViewRequester(requester)
        .border(BorderStroke(2.dp, MaterialTheme.colorScheme.primary), AppShapes.medium)
        .padding(6.dp)
}

@Composable
internal fun SettingsSearchResults(found: List<SettingsSearch.Entry>, onOpen: (SettingsSearch.Entry) -> Unit) {
    if (found.isEmpty()) {
        Text(
            "Nic nie znalazłem. Spróbuj krótszego słowa, np. „okładki” albo „budzik”.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(8.dp)
        )
        return
    }
    Surface(shape = AppShapes.large, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(vertical = 6.dp)) {
            found.forEach { entry ->
                Column(
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpen(entry) }
                        .padding(horizontal = 16.dp, vertical = 11.dp)
                ) {
                    Text(entry.title, style = MaterialTheme.typography.titleMedium)
                    if (entry.section != null && entry.title != entry.section.titlePl) {
                        Text(entry.section.titlePl, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
