<p align="center">
  <img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" width="128" height="128" alt="3DAC Player icon" />
</p>

<h1 align="center">3DAC Player</h1>

<p align="center">
  <b>3-w-1 odtwarzacz audio dla Androida (Polskie Radio · Muzyka FLAC/MP3 · Audiobooki i podcasty) z autorskim 64-bitowym silnikiem DSP i Trybem Auta.</b>
</p>

<p align="center">
  Kotlin 2.5 · Jetpack Compose (Material 3 Expressive) · Haze 2 Glass · Coil 3 · Media3 1.11 ExoPlayer · 64-bit Float DSP · SQLite WAL
</p>

---

## Najważniejsze funkcje

### 1. Autorski silnik audio 64-bit Float DSP (Hi-Res FLAC)
- **Wewnętrzne przetwarzanie 64-bit `Double` → wyjście `32-bit Float PCM`** na natywnej częstotliwości próbkowania (`44.1 / 48 / 88.2 / 96 / 192 kHz`, zachowanie pełnej 24-bitowej dynamiki FLAC).
- **Bit-Perfect Pure Direct** — 1-klikowe fizyczne ominięcie całego DSP prosto na DAC / USB DAC / LDAC.
- **10-pasmowy korektor parametryczny RBJ Biquad** + **Sub-Bas Analog Shelf (55 Hz)** + **Auto-Headroom** (`0,00%` cyfrowego clippingu) + **True-Peak Soft Limiter (`-0.5 dBFS`, krzywa `tanh`)**.
- **Ocieplenie lampowe Klasy A** (subtelna 2. harmoniczna + DC-Blocker 10 Hz), **Scena 3D Mid/Side z Bass Mono-Lock (120 Hz)**, **BS2B Crossfeed (700 Hz)** na słuchawki oraz **Kontur cichego odsłuchu ISO-226 (Fletcher-Munson)**.
- **Auto-Profile DSP per urządzenie** (`AudioDeviceCallback`) — osobne zapamiętane ustawienia dla Bluetooth w aucie, słuchawek, USB DAC i głośnika telefonu.
- **Prawdziwy 16-pasmowy analizator widma 64-bit FFT** liczony na żywo z próbek PCM.
- **Studio Mastering HUD & Audytor Prawdziwego FLAC** — liczone w locie w 64-bit: **Dynamic Range (DR1–DR20)**, **głośność LUFS**, **True Peak (dBFS)**, **korelacja fazy stereo L↔R (`-1.0 .. +1.0`)** oraz **spektralny wykrywacz Fake-FLAC** (wykrywa transkody MP3 128k/320k ukryte w kontenerze FLAC — działa nawet w trybie Bit-Perfect Pure Direct!).
- **Akustyka Jazdy GPS (Road-Noise Psychoacoustic Car DSP)** — powyżej 35 km/h płynnie kompensuje w 64-bit szum opon (90 Hz), wokal/mowę (2.8 kHz) i szum wiatru (10 kHz) bez zmiany zapisanego presetu EQ, z 3 profilami kabiny (`EV / Sedan / Autostrada`) i wbudowanym symulatorem prędkości `0–150 km/h`.

- **Tryb Salon (praca przy suszarce)** — dla osób słuchających w hałasie, np. przy blasterze w salonie groomerskim. Kalibracja w słuchawkach przy włączonej suszarce mierzy, które pasma szum zagłusza, a korekcja podbija tylko je (maks. +8 dB, ze ściszeniem całości o szczyt podbicia), płynnie w ok. 1 s. Włącza się automatycznie, gdy mikrofon słyszy suszarkę (sam poziom, nic nie jest nagrywane), albo ręcznie: w ustawieniach, kafelkiem w szybkich ustawieniach lub na widżecie 2×2. Dla audiobooków i podcastów opcjonalna „wyraźna mowa”. Do tego limit głośności i przypomnienie o przerwie. Wyłączony albo czekający nie zmienia ani jednej próbki; przy Bit-Perfect nie działa.
- **Test słuchu i korekcja pod uszy** — krótki test tonami w słuchawkach, osobno dla lewego i prawego ucha (8 pasm). Korekcja wyrównuje tylko wyraźne różnice (strefa martwa 4 dB, maks. +10 dB, połowa ubytku), osobno dla każdych słuchawek. Pokazuje różnicę między uszami; to nie jest badanie medyczne.

### 2. Polskie Radio z pomijaniem reklam
- Domyślne polskie stacje (m.in. Radio 357 z `?preroll=0` + failover RedCDN/Revma, Radio Nowy Świat, Antyradio, TOK FM i inne) + dodawanie stacji z otwartego **Radio Browser API** i własnych URL.
- **3 warstwy wycinania reklam:** usuwanie pre-roll na poziomie strumienia ICY, detekcja metadanych (`START_AD_BREAK` / słowa kluczowe) oraz analiza akustyczna PCM w czasie rzeczywistym.
- **Przeskakiwanie reklam w radiu słuchanym z opóźnieniem** — po pauzie albo cofnięciu blok reklam jest pomijany w nagranym zapasie, bez przełączania na coś innego. Działa na stacjach, które oznaczają reklamy w strumieniu (np. RMF FM), przy włączonym cofaniu radia. Cofnięcie w przeskoczony fragment odtwarza go mimo wszystko.
- **Zapis utworu z bufora cofania** — przycisk „Zapisz utwór” wycina z bufora granie utworu od zmiany tytułu ICY do teraz i zapisuje plik w Muzyka/3DAC Player.
- **Nagrywanie według harmonogramu** — np. „w każdą sobotę o 10:00, 2 godziny, Radio 357”, także przy zamkniętej aplikacji.
- **Radio wraca samo** — po utracie zasięgu aplikacja łączy się ponownie, gdy tylko wróci internet (czeka do 10 minut), a nagranie audycji toczy się dalej w tym samym pliku.
- **Budzik** — budzi stacją, playlistą albo tym, co grało ostatnio, z łagodnym narastaniem i własną głośnością (wyciszony telefon też obudzi). „Drzemka” (5–20 min) i „Zatrzymaj” są w powiadomieniu i na Starcie; bez sieci gra muzyka z telefonu albo dzwonek.
- **Historia radia** — lista granych utworów z podziałem na dni, zapisywanie ulubionych i eksport listy. Gdy masz grany w radiu utwór w telefonie, jednym stuknięciem przełączysz się na własny plik.

### 3. Muzyka offline (FLAC/MP3) & Audiobooki (w stylu Voice / Audioteka)
- **Natychmiastowy start z pamięci SQLite WAL** + 20–50x szybsze skanowanie przyrostowe (`DocumentsContract` w 1 zapytaniu IPC na katalog) + trwały cache brakujących okładek.
- **Muzyka:** kafelki okładek (2–3 kolumny), widoki Albumy / Artyści / Foldery / Ulubione / Single / Utwory, zsynchronizowane teksty karaoke (LRCLIB), opisy płyt, **Pętla A–B**.
- **Audiobooki:** pamięć pozycji co do sekundy, auto-cofnięcie przy wznowieniu, rozdziały, zakładki (w tym **Auto-Postój Bluetooth**), prędkość `0.6x–2.5x`, pomijanie ciszy (*Skip Silence*), wzmocnienie głosu, wyszukiwanie i kadrowanie okładek.
- **Cykle audiobooków** — tomy jednego cyklu są razem i po kolei (sortowanie „Cykle”, lista tomów na stronie książki), a po skończonym tomie aplikacja podsuwa następny: w odtwarzaczu, na Starcie i w Android Auto. Cykl i numer tomu są rozpoznawane z tytułów i nazw folderów, z ręczną korektą.
- **Podział długiego pliku na części** — audiobook w jednym pliku bez rozdziałów aplikacja dzieli w miejscach dłuższych przerw lektora. Plik się nie zmienia, miejsce i zakładki zostają, a podział można cofnąć.
- **Pełna pamięć ostatniej sesji** — przywraca po starcie ostatnią stację, dokładny utwór FLAC i sekundę lub rozdział audiobooka.
- **Biblioteka przeczeka wyjętą kartę** — gdy karty pamięci albo folderu chwilowo nie ma, utwory, książki, postępy i zakładki zostają. Uszkodzony plik w kolejce jest pomijany, a muzyka gra dalej.
- **Kolejka, którą da się zmieniać** — w odtwarzaczu pod „Kolejka”: przesunięcie w lewo usuwa utwór („Cofnij” przywraca go na miejsce), w prawo ustawia go jako następny, a przytrzymanie pozwala go przenieść. Widać, ile zostało do końca, a przy „Losowo” – prawdziwą kolejność grania. Całość zapiszesz jako playlistę. Przy podcastach kolejność ustawiasz w „Do posłuchania”.
- **Gesty na listach utworów** — w ulubionych, singlach, utworach, folderach i na stronie płyty: w prawo „Zagraj następne”, w lewo „Dodaj do kolejki”. Gest nigdy nie usuwa pliku.
- **Audyt biblioteki i edytor tagów** — duplikaty, albumy bez okładek, braki w tagach, uszkodzone pliki i niska jakość; tagi MP3/FLAC/M4A/OGG poprawiasz od razu w pliku.
- **Podcasty we własnej karcie** — siatka okładek subskrypcji z licznikiem nowych odcinków, wspólna lista „Nowe odcinki” ze wszystkich podcastów, strona podcastu z dużą okładką, opisem i okładkami odcinków; katalog polskich kategorii (ranking Apple Podcasts), rozdziały (Podcasting 2.0 i Podlove), kolejka „Do posłuchania” z pobieraniem w tle i automatycznym usuwaniem odsłuchanych odcinków. Link z YouTube (wklejony albo udostępniony) odnajduje podcast twórcy w RSS.
- **Skrzynka „Nowe odcinki”** — nowe odcinki czekają, aż je wysłuchasz, oznaczysz, pominiesz albo dodasz do kolejki (bez ucinania po 14 dniach; opcjonalne chowanie po 7/14/30 dniach). Pełna strona z grupowaniem po dacie lub podcaście, filtrem po okładkach, „W trakcie”, gestami (w prawo – wysłuchany, w lewo – do kolejki) i akcjami dla wszystkich z „Cofnij”; licznik na ikonie karty, węzeł „Nowe odcinki” w Android Auto i opcjonalne jedno podsumowanie dziennie.
- **„Nowe” dzień po dniu** — lista pokazuje po 5 odcinków z każdego dnia. Stuknięcie dnia otwiera wszystkie jego odcinki, a na górze wybierasz jeden lub kilka podcastów spośród tych, które coś tego dnia wydały, i grasz tylko je. Starsze dni to kartki z kalendarza pod „Wcześniej”: numer, dzień tygodnia i liczba odcinków, z niedzielą na czerwono. Układ zmieniasz w *Ustawienia → Podcasty i YouTube*: ile odcinków z dnia (albo same dni), z ilu dni, dzień po dniu lub według podcastu, z okładkami nad listą lub bez.
- **Zarządzanie podcastami** — kolejność na karcie (własna, alfabetyczna, najnowszy odcinek, najwięcej nowych), wypisywanie wielu naraz z opcją usunięcia pobranych odcinków i postępów oraz „Cofnij”, oznaczanie jako wysłuchane, podgląd zajętego miejsca, podpowiedzi nieaktywnych i niedziałających kanałów, import i eksport OPML (AntennaPod, Pocket Casts i inne). Każdy podcast ma własne powiadomienia i filtr tytułów (np. tylko jeden program dużego kanału).
- **Subskrypcje YouTube z Google Takeout** — wczytujesz `subscriptions.csv`, wybierasz kanały, a gdy twórca ma też zwykły podcast audio, aplikacja proponuje RSS zamiast YouTube. Kanały YouTube domyślnie bez Shorts; playlistę (np. jeden serial kanału) też można subskrybować jak podcast.
- **„Kontynuuj” na Starcie** — radio, albumy i playlisty, audiobooki i odcinki podcastów w jednym rzędzie, bez tego, co jest już w odtwarzaczu; stuknięcie wznawia dokładnie tam, gdzie skończyłeś. Po skończonym tomie pierwszy jest następny tom cyklu.
- **Własny układ Startu** — „Dostosuj Start” (na dole ekranu albo w *Ustawienia → Wygląd i interfejs*) ukrywa niepotrzebne sekcje i ustawia kolejność pozostałych. Układ jest w kopii zapasowej.
- **„Do posłuchania” gra bez przerw** — po odcinku od razu rusza następny z listy, także po odcinku z YouTube. Dodane, usunięte i przestawione odcinki liczą się od razu, nawet gdy coś już gra. „Losowo” i „Powtarzanie” dotyczą tylko muzyki.
- **Niedostępny odcinek nie zatrzymuje listy** — gdy filmu lub pliku już nie ma, aplikacja mówi o tym i gra następny (najwyżej trzy z rzędu). Odcinka wybranego przez Ciebie nie zastępuje innym, a bez internetu czeka.
- **Karta Podcasty** — trzy części pod jednym przełącznikiem: „Do słuchania” (kolejka, własne listy, zaczęte odcinki i „Dla Ciebie”), „Nowe” i „Podcasty” (okładki, grupy, katalog); otwiera się tam, gdzie ostatnio. Szukanie to jeden wiersz, który rozwija się dopiero w użyciu. „Do posłuchania” ma przycisk „Graj”, pokazuje pięć pierwszych odcinków i rozwija się do całej listy. Odcinek przestawiasz, przytrzymując go nieruchomo, aż się podniesie (za strzałki po prawej wystarczy krócej); zwykły ruch palca tylko przewija listę; to samo i usuwanie są w menu ⋮.
- **Menu ⋮ przy każdym odcinku** — w nowych, w „Do posłuchania”, na stronie podcastu i w wynikach szukania: opis odcinka, dodanie do listy, oznaczenie jako wysłuchany, pobranie i rozdziały.
- **Własne listy odcinków** — „Na podróż”, „Do snu” albo cokolwiek innego. Jeden odcinek może być na kilku listach, kolejność zmieniasz przeciąganiem, a „Graj” pomija to, co już wysłuchane. Listy są też w Android Auto, w kopii zapasowej i w synchronizacji. Wybraną listę możesz mieć na Starcie z przyciskiem „Graj” (⋮ na liście → *Pokaż na Starcie*).
- **Usuwanie gestem** — w „Do posłuchania”, „W trakcie” i na własnych listach przesuwasz odcinek w lewo, aby go usunąć, albo w prawo, aby oznaczyć jako wysłuchany. „Cofnij” przywraca go na to samo miejsce. Odcinek usunięty z „W trakcie” zacznie się następnym razem od początku i nie wraca do „Nowych”.
- **Porządek w „W trakcie”** — na górze jest odcinek słuchany ostatnio, a gdy kilka zaczętych leży od dawna, aplikacja proponuje usunąć je naraz (z „Cofnij”).
- **Listy, które układają się same** — przy tworzeniu listy (*Do słuchania → Twoje listy → Nowa*) wybierasz „Układa się sama” i ustawiasz zasady: skąd (wszystkie podcasty, grupa albo wybrane), jak długie, z ostatnich 7 lub 30 dni i w jakiej kolejności. Nowe odcinki pojawiają się same, wysłuchane znikają, a niechciany ukryjesz z menu ⋮. Działają tak samo jak zwykłe listy: „Graj”, Start, Android Auto, kopia zapasowa i synchronizacja.
- **Zaznaczanie kilku odcinków** — przytrzymaj odcinek, a potem stukaj następne. Wszystkie naraz trafiają do „Do posłuchania”, na wybraną listę albo są oznaczane jako wysłuchane.
- **Pełny opis odcinka** — cały tekst autora z klikalnymi linkami i rozdziałami, zanim włączysz odcinek.
- **„Zasnąłem”** — gdy audiobook lub podcast gra w nocy, a nikt nie dotyka telefonu, aplikacja zapamiętuje miejsce ostatniego ruchu i rano pyta, czy tam wrócić (można wyłączyć w *Ustawienia → Budzik i minutnik snu*).
- **Cofnij skok** — po dużym skoku w audiobooku lub odcinku w odtwarzaczu jest przez chwilę „Wróć do 3:41:07”, a ostatnie miejsca zostają w *Więcej → Poprzednie miejsca*.
- **Przypomnij o premierze** — dzwonek przy zapowiedzianych odcinkach daje powiadomienie w chwili startu, a stuknięcie włącza odcinek. Może też sam trafić na początek „Do posłuchania”.
- **Powiadomienia prowadzą na miejsce** — stuknięcie powiadomienia o nowym odcinku otwiera stronę tego podcastu, a „Odtwórz” od razu gra.
- **Statystyki słuchania** — 7 dni, 30 dni albo rok, porównanie z poprzednim okresem i pora dnia, w której słuchasz najwięcej. Są w Ustawieniach i na dole Startu.
- **Tekst piosenki w porę** — gdy słowa wyprzedzają muzykę albo się spóźniają, przesuwasz je o pół sekundy; aplikacja pamięta to dla każdego utworu.
- **Jedno szukanie** — lupa u góry szuka w radiu, muzyce, książkach i podcastach, zaczynając od karty, z której ją otwierasz. „Pokaż wszystkie w Muzyce” (albo w Książkach) zostawia na karcie tylko to, co pasuje. Filtry, sortowanie i Miks mieszczą się w jednym rzędzie nad okładkami.
- **Ustawienia: najpierw podstawowe** — rzadkie i techniczne opcje są pod „Zaawansowane” na końcu strony, a budzik i minutnik snu mają własną stronę. Szukanie w ustawieniach zna też nazwy techniczne i samo rozwija właściwe miejsce.
- **Te same przyciski w tych samych miejscach** — pasek odtwarzacza ma zawsze pięć pozycji: tekst, opis albo prędkość · EQ · kolejka, zakładki albo historia radia · Auto · Więcej. Pod „Więcej” są rzadsze funkcje (Pętla A–B, album, opcje książki). Przytrzymanie −15 s / +30 s przeskakuje o minutę.
- **Popularne kanały YouTube i szybkie dodawanie** — w karcie Podcasty polecane polskie kanały (Kanał Zero, Kanał Sportowy, Nauka. To Lubię i inne; lista aktualizowana z repozytorium bez nowej wersji aplikacji). Udostępnienie kanału lub filmu z aplikacji YouTube do 3DAC pokazuje od razu „Dodać kanał?” albo „Odtwórz ten film”.
- **Logowanie przez Google (w przygotowaniu)** — lista subskrypcji YouTube jednym logowaniem (tylko odczyt), z cotygodniowym przypomnieniem o nowych kanałach. Konfiguracja autora: [docs/youtube-login-setup.md](docs/youtube-login-setup.md), [polityka prywatności](docs/privacy-policy.md).
- **Kanały YouTube jako audio (beta)** — subskrybujesz kanał (np. Kanał Zero) jak podcast: nowe odcinki z oficjalnego kanału RSS YouTube, odtwarzanie bez obrazu w aucie, w Android Auto i z przycisków na kierownicy. Dźwięk gra oficjalny odtwarzacz YouTube w niewidocznym oknie, a 3DAC przejmuje tylko gotowy dźwięk na telefonie (jak korektor) i przepuszcza go przez swój silnik DSP: korektor, Tryb Salon, limiter. Strumienie YouTube nie są rozszyfrowywane ani pobierane; reklamy YouTube zostają.
- **Oszczędniejsze słuchanie YouTube** — podczas słuchania obraz filmu nie jest rysowany (wraca na czas reklam i gdyby film bez niego stanął), na pauzie strona YouTube przestaje liczyć dźwięk, a przy zgaszonym ekranie aplikacja rzadziej budzi procesor. Dźwięk jest ten sam.
- **Prędkość i SponsorBlock dla odcinków z YouTube** — odcinki z kanałów YouTube grają w 0,8–2× bez zmiany wysokości głosu (osobno dla każdego kanału), a wstawki sponsorowane, autopromocja i prośby o subskrypcję są pomijane według wspólnej bazy [SponsorBlock](https://sponsor.ajay.app) (do wyboru w *Ustawienia → SponsorBlock w YouTube* także czołówki, powitania, zapowiedzi i dygresje; do serwisu trafia tylko 5-znakowy skrót identyfikatora filmu). Znaczniki odświeżają się w trakcie słuchania, więc działają też w świeżo wrzuconych filmach. Dane SponsorBlock są na licencji CC BY-NC-SA 4.0.
- **Odtwarzacz dla podcastów** — −15 s / +30 s zamiast zmiany utworu (także w Trybie Auta, a −30 s / +30 s i prędkość w powiadomieniu i Android Auto), osobne przyciski poprzedniego i następnego odcinka, prędkość pod ręką i szerokie okładki 16:9 dla YouTube.
- **Grupy i ulubione podcasty** — własne grupy („Historia”, „AI”) filtrują kartę Podcasty i „Nowe”, mają foldery w Android Auto i przycisk „Graj nowe”. Nowe odcinki ulubionych same trafiają do „Do posłuchania”, a każdy podcast może mieć własny czas znikania z „Nowe”, pomijanie intro i końcówki.
- **„Słuchaj dalej”** — jedna karta na Starcie i jeden wpis w Android Auto („Wznów”): najpierw niedokończone odcinki, potem nowe z ulubionych podcastów, „Do posłuchania” i pozostałe nowe. Po dłuższej przerwie odcinek cofa się o 15, 30 albo 60 s, żeby łatwiej było wrócić do wątku; krótka pauza niczego nie cofa. Kafelek szybkich ustawień i przycisk na widżecie włączają podcasty jednym stuknięciem, a po otwarciu aplikacji ostatni odcinek czeka w odtwarzaczu.
- **Szukanie w swoich odcinkach** — temat, gość albo rozdział w tytułach, rozdziałach i opisach wszystkich subskrybowanych podcastów (także z inną końcówką słowa i bez polskich znaków); trafienie w rozdziale gra od razu od niego. Osobne pole szuka w jednym podcaście.
- **Pomijanie ciszy w podcastach** — skraca długie pauzy w mowie, osobno dla każdego podcastu, z licznikiem zaoszczędzonego czasu (nie dotyczy YouTube).
- **Transkrypcje odcinków** — jeśli podcast udostępnia tekst odcinka w swoim kanale RSS, odtwarzacz pokazuje go i podświetla to, co właśnie słychać; stuknięcie zdania przewija do niego. „Moje odcinki” szuka także w tych tekstach i pozwala zagrać od znalezionego zdania.
- **Porządek w pobranych odcinkach** — limit miejsca 1, 2 lub 5 GB, wcześniejsze pobieranie początku „Słuchaj dalej” przez Wi‑Fi, w ustawieniach zajęte miejsce i przycisk usunięcia wszystkiego. Odcinki pobrane ręcznie zostają, dopóki ich nie wysłuchasz.
- **Statystyki podcastów** — słuchanie tydzień po tygodniu, odcinki skończone i porzucone, czas zyskany na pomijaniu ciszy oraz podpowiedzi, które podcasty można odpuścić.
- **Wyłącznik czasowy „Koniec rozdziału”** — w odcinkach z rozdziałami odtwarzanie zatrzymuje się po bieżącym rozdziale.
- **Zakładki w odcinkach** — z notatką, jednym przyciskiem w Trybie Auta, powiadomieniu i Android Auto; moment filmu YouTube udostępnisz jako link otwierający się w tej sekundzie.
- **„Dla Ciebie”** — nowe odcinki podcastów, których słuchasz najwięcej, liczone wyłącznie w telefonie (można wyłączyć).
- **Wyrównanie głośności głosów** — cichy rozmówca i głośny prowadzący na podobnym poziomie, także między podcastami (opcjonalnie, w 64-bitowym silniku DSP).
- **Rozdziały z opisu** — lista „12:30 Temat” wpisana przez twórcę w opisie odcinka (RSS lub YouTube) staje się listą rozdziałów do przeskakiwania.
- **Wyszukiwanie na YouTube** — w karcie Podcasty przełącznik „YouTube” szuka filmów i kanałów: kanał otwierasz i subskrybujesz jak podcast, film odtwarzasz od razu (sam dźwięk) albo dodajesz do „Do posłuchania”. Z kluczem YouTube Data API (opcjonalnie, *Ustawienia → Podcasty i YouTube*) przez oficjalne API, bez klucza z publicznej strony wyników.
- **„Do posłuchania” gra dalej** — po odcinku włączonym z dowolnego miejsca odtwarzanie przechodzi na Twoją listę (można wyłączyć w ustawieniach podcastów).
- **Widżet „Nowe odcinki”** — trzy najnowsze odcinki ze skrzynki „Nowe” z okładkami na ekranie głównym; stuknięcie odcinka go odtwarza, nagłówek otwiera całą listę, a „Słuchaj dalej” gra bez otwierania aplikacji.
- **Import playlist z YouTube i YouTube Music** — z pliku CSV z Google Takeout, wklejonej listy „Wykonawca – Tytuł”, linków do filmów albo linku do playlisty. Aplikacja czyta tylko tytuły i dopasowuje je do Twoich plików FLAC/MP3 (radzi sobie z „(Official Video)”, kanałami „– Topic”, zamienioną kolejnością i brakiem polskich znaków); brakujące utwory skopiujesz jako listę. Dźwięk nie jest pobierany z YouTube.
- **Synchronizacja postępów przez plik** — jeden plik JSON w wybranym folderze (np. Dysk Google lub Syncthing) łączy pozycje audiobooków i podcastów, ulubione stacje, subskrypcje, ustawienia podcastów (grupy, ulubione, prędkość), „Do posłuchania”, zakładki i pominięte odcinki między telefonami, bez konta i serwera. Wygrywa późniejsza zmiana, a rzeczy usunięte na jednym telefonie nie wracają z drugiego.
- **Kasowanie z biblioteki lub trwale z dysku telefonu (Android SAF)** — bezpieczne 2-trybowe okno dla pojedynczych utworów, całych albumów i audiobooków (*Usuń tylko z biblioteki* z możliwością przywrócenia w Ustawieniach albo *Usuń pliki źródłowe z telefonu*).

### 4. Tryb Auta, gesty i opcjonalny Shizuku Pro Bridge
- **Wysyłanie na Chromecast i głośniki/telewizory DLNA** — radio, muzyka i audiobooki z pozycją, którą przejmuje urządzenie; głośność i pauza z telefonu, powrót odtwarzania na telefon w miejscu, gdzie skończyło urządzenie.
- **Android Auto+** — przyciski „Na żywo”, „Zapisz utwór” i Tryb Salon w powiadomieniu i w aucie, węzeł „Do posłuchania” z kolejką podcastów, trafniejsze wyszukiwanie głosowe (playlisty, podcasty, odcinki). Zegarki z Wear OS sterują odtwarzaniem przez standardowe sterowanie multimediami telefonu.
- **Tablety i składane telefony** — na szerokim ekranie odtwarzacz otwiera się jako panel obok biblioteki.
- **Tryb Auta** z edytowalnymi kafelkami szybkiego dostępu, nocnym trybem AMOLED Dimmer, obsługą **Android Auto** oraz **Smart Commute „Dojazd”** (dopasowanie rozdziałów, płyt, a także odcinka lub zestawu odcinków podcastów do 15–90 min jazdy).
- **Intuicyjne gesty:** przesunięcie w dół zwija pełnoekranowy odtwarzacz, mini-player obsługuje gesty w górę / lewo / prawo, a okładka dwuklik (`-10/-15 s`, Play/Pauza, `+10/+30 s`).
- **Opcjonalny Shizuku Pro Bridge:** 1-klikowa ochrona przed ubijaniem tła na Realme / Xiaomi / OPPO (`deviceidle` + `appops`) oraz podgląd aktywnego kodeka Bluetooth (`LDAC / aptX HD / AAC`) i AudioFlingera.
- **Aktualizacje bez klikania** — nowa wersja może pobrać się przez Wi‑Fi i zainstalować sama: przez Shizuku albo, od Androida 12, jako aplikacja aktualizująca samą siebie. Dzieje się to tylko wtedy, gdy nic nie gra, nic się nie nagrywa, aplikacja jest zamknięta i nie zbliża się budzik. Plik jest sprawdzany sumą SHA-256 z GitHuba. Domyślnie aplikacja tylko powiadamia: pasek na ekranie Start i powiadomienie, a po aktualizacji lista zmian (*Ustawienia → Aktualizacje i pomoc*).
- **Neonowa ikona 3-segmentowego Play + animowane intro** (3 neonowe segmenty składające się w znak Play z falą akustyczną) oraz **wbudowany auto-updater GitHub Releases** w menu *Ustawienia → Aktualizacja aplikacji*, a obok **„Zgłoś problem”** — dziennik zdarzeń (błędy odtwarzania, YouTube, kanałów RSS, ostatnia awaria) do skopiowania lub udostępnienia jednym stuknięciem.
- **Szkło i kolor okładki** — dolne menu z mini-odtwarzaczem oraz przyciski odtwarzacza to pływające, szklane paski. Odtwarzacz, mini-odtwarzacz i Tryb Auta przyjmują kolory okładki, a napisy zawsze mają wystarczający kontrast. *Ustawienia → Wygląd i interfejs → Efekty szkła*: pełne (Android 13+), lekkie (rozmycie, Android 12+) albo wyłączone.
- **Ruch i dotyk** — okładka rośnie z mini-odtwarzacza, karty na Starcie i siatki do pełnego ekranu, albumu lub książki, a przy zamykaniu tam wraca. W odtwarzaczu przesuwasz ją palcem i widać już następny lub poprzedni utwór albo stację (także przy odtwarzaniu losowym). Pasek postępu faluje w czasie grania, a przycisk odtwarzania zmienia kształt. Gest „wstecz” pokazuje poprzedni ekran, zanim puścisz palec (Android 14+). Delikatne wibracje wyłączysz w *Ustawienia → Wygląd i interfejs → Wibracje przy dotyku*.
- **Tło w rytm muzyki** — kolory okładki w odtwarzaczu poruszają się razem z dźwiękiem. Wyłączysz to w *Ustawienia → Wygląd i interfejs*.
- **Tekst na cały ekran** — duże wersy podświetlane w rytm utworu jak karaoke, a gdy plik LRC ma czasy słów, także słowo po słowie. Stuknięcie w wers przenosi do tego miejsca.
- **Na biurko** — zegar, okładka i duże przyciski na cały ekran, z najbliższym budzikiem i przyciemnieniem na noc. Może otwierać się samo, gdy telefon gra na ładowarce (*Ustawienia → Wygląd i interfejs*).
- **Miks** — kolejka z Twojej muzyki ułożona na podstawie tego, czego słuchasz, albo z wybranego utworu (menu utworu → *Miks z tego utworu*).
- **Podsumowanie roku** — karty z Twoimi wykonawcami, utworami, stacjami, książkami i podcastami, do udostępnienia jako obraz. Stacje i książki są liczone od wersji 3.8.9.
- **Wyszukiwarka w ustawieniach** — wpisujesz zwykłe słowo („głośność”, „budzik”, „bateria”), także bez polskich znaków, a aplikacja otwiera właściwą opcję i ją zaznacza.

---

## Pobieranie (APK)

Najnowszą gotową paczkę **`3DAC Player.apk`** (Android 8.0+, API 26+) pobierzesz z zakładki **[Releases](../../releases)**.

---

## Budowanie ze źródeł

Wymagania: **JDK 17+** (CI używa JDK 21), **Android SDK (API 37.2 do kompilacji)**. Gradle 9.9, AGP 9.5.

```bash
# Testy jednostkowe
./gradlew testDebugUnitTest

# Testy na urządzeniu lub emulatorze (start aplikacji, start radia, timeshift, ekran Trybu Salon; wymaga internetu)
./gradlew connectedDebugAndroidTest

# Zbudowanie paczki debug APK -> app/build/outputs/apk/debug/3DAC Player.apk
./gradlew assembleDebug

# Paczka release (R8, ok. 6 MB zamiast ok. 33 MB), podpisana tym samym kluczem co debug
./gradlew assembleRelease
```
