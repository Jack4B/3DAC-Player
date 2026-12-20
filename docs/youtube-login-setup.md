# Logowanie przez Google (subskrypcje YouTube) – konfiguracja dla autora

Aplikacja ma gotowy kod logowania. Żeby zadziałało, autor (raz) rejestruje aplikację w Google Cloud.
Użytkownicy niczego nie konfigurują – widzą zwykłe okno „Zaloguj przez Google”.

Dane aplikacji potrzebne w formularzach:

| Pole | Wartość |
|---|---|
| Nazwa pakietu | `pl.radiodrive.app` |
| SHA-1 certyfikatu podpisu | `48:6B:27:06:6A:C5:1A:DE:B1:3E:E8:06:C8:07:C3:CC:CB:6E:B4:AD` |
| Zakres (scope) | `https://www.googleapis.com/auth/youtube.readonly` |

(SHA-1 odczytany z wydanego APK poleceniem `apksigner verify --print-certs`. Wszystkie wydania są podpisane tym samym kluczem.)

## 1. Projekt i API (ok. 5 minut)

1. Wejdź na https://console.cloud.google.com/ i utwórz projekt, np. „3DAC Player”.
2. „APIs & Services” → „Library” → wyszukaj **YouTube Data API v3** → „Enable”.

## 2. Ekran zgody (OAuth consent screen)

1. „APIs & Services” → „OAuth consent screen” (w nowym panelu: „Google Auth Platform” → „Branding”).
2. Typ użytkowników: **External**.
3. Nazwa aplikacji: „3DAC Player”, e-mail pomocy: Twój, logo opcjonalnie.
4. „Data access” / „Scopes” → dodaj `.../auth/youtube.readonly`.
5. „Audience” → status **Testing** → „Test users” → dopisz swój adres Gmail (i do 100 innych osób).

## 3. Klient OAuth dla Androida

1. „Credentials” (lub „Clients”) → „Create credentials” → **OAuth client ID** → typ **Android**.
2. Nazwa pakietu i SHA-1 z tabeli powyżej → „Create”.
3. Niczego nie trzeba wpisywać do aplikacji – Google rozpoznaje ją po nazwie pakietu i podpisie.

Od tej chwili w aplikacji: Podcasty → „Zarządzaj” → „Subskrypcje YouTube” → „Zaloguj przez Google (wersja testowa)”
działa dla kont dopisanych jako testerzy. W trybie Testing Google każe logować się ponownie co 7 dni.

## 4. Strona aplikacji i potwierdzenie własności domeny

Google wymaga strony aplikacji i polityki prywatności w domenie, której własność potwierdzisz.
Darmowo: GitHub Pages, domena `jack4b.github.io` (jest na liście publicznych sufiksów, więc liczy się jako Twoja domena).

**a) Strona aplikacji (repozytorium 3DAC-Player)**

1. GitHub → repozytorium **3DAC-Player** → **Settings** → **Pages**.
2. Source: **Deploy from a branch**, Branch: **main**, folder **/docs** → **Save**.
3. Po 1–2 minutach działają:
   - strona: `https://jack4b.github.io/3DAC-Player/`
   - polityka prywatności: `https://jack4b.github.io/3DAC-Player/privacy-policy.html`

**b) Potwierdzenie domeny w Google Search Console**

1. https://search.google.com/search-console → **Dodaj usługę** → **Prefiks URL** → wpisz `https://jack4b.github.io/`
   (sam adres główny, bez `3DAC-Player`).
2. Metoda **Plik HTML** → pobierz plik `googleXXXXXXXX.html`.
3. Adres główny `jack4b.github.io` obsługuje repozytorium o nazwie **`Jack4B.github.io`**:
   utwórz takie **publiczne** repozytorium, wgraj do niego pobrany plik (w głównym katalogu),
   a w jego Settings → Pages włącz Deploy from a branch → main → / (root).
4. Gdy `https://jack4b.github.io/googleXXXXXXXX.html` się otwiera, kliknij **Zweryfikuj** w Search Console.
   Użyj tego samego konta Google, które jest właścicielem projektu w Google Cloud.

**c) Ekran zgody w Google Cloud** („Google Auth Platform” → „Branding”)

- Strona główna aplikacji: `https://jack4b.github.io/3DAC-Player/`
- Polityka prywatności: `https://jack4b.github.io/3DAC-Player/privacy-policy.html`
- Autoryzowane domeny: `jack4b.github.io`

Jeśli Google nie przyjmie domeny `github.io`, pozostaje własna domena (kilkadziesiąt zł rocznie) potwierdzona rekordem DNS TXT.

## 5. Udostępnienie wszystkim (weryfikacja Google)

1. „Audience” → **Publish app** → Google poprosi o weryfikację zakresu YouTube (bez opłat; zwykle kilka dni–kilka tygodni).
   Przygotuj krótkie nagranie: logowanie w aplikacji → lista subskrypcji → wybór kanałów → odcinki w karcie Podcasty,
   oraz opis: „Aplikacja tylko odczytuje listę subskrypcji, żeby użytkownik wybrał kanały do słuchania jako podcasty.
   Dane nie opuszczają telefonu i nie są przechowywane na żadnym serwerze.”
2. Po zatwierdzeniu włącz przycisk dla wszystkich bez wydawania nowej wersji: w pliku
   `app/src/main/assets/youtube_channels.json` na gałęzi `main` ustaw `"youtubeLogin": true` i podnieś `"version"` o 1.
   Aplikacje pobierają ten plik raz na dobę.

## Limity

Darmowy limit YouTube Data API to 10 000 jednostek dziennie na projekt. Pobranie 50 subskrypcji kosztuje 1 jednostkę,
a aplikacja sprawdza listę najwyżej raz w tygodniu na użytkownika – wystarczy na tysiące osób.
