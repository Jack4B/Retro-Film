# Ustawienia, diagnostyka i zoom (stan 1.2.0)

Krótki opis **tego, co jest w aplikacji** na gałęzi `test` w wersji 1.2.0. Nie obejmuje funkcji niewydanych. Nazwy z `strings.xml`.

Powiązane: [CHANGELOG-TEST-WYDANIA.md](CHANGELOG-TEST-WYDANIA.md), [ZIARNO.md](ZIARNO.md), [AUTO-KOREKTA-WORKFLOW.md](AUTO-KOREKTA-WORKFLOW.md), [PLAN-WYDANIE-L.md](PLAN-WYDANIE-L.md)–[S.md](PLAN-WYDANIE-S.md), [RAMKA-SPEC.md](RAMKA-SPEC.md).

## Układ Ustawień (1.2.0)

Ekran główny to lista grup bez przewijania; „Wstecz” wraca z grupy do listy, potem do aplikacji.

| Grupa | Zawartość |
|---|---|
| **Wygląd** | motyw jasny/ciemny/systemowy, dynamiczne kolory |
| **Zdjęcia i zapis** | tryb ramki, domyślny HDR ze zdjęcia |
| **Filmy** | od razu ekran pobierania i miejsca |
| **Kopia zapasowa** | eksport i przywracanie |
| **Aktualizacje** | wersja, sprawdzenie, pobranie i instalacja, „Sprawdzaj automatycznie”, „Wersje testowe” |
| **Diagnostyka** | log czasów, zapis na GPU |
| **O aplikacji** | wersja, prywatność, licencje i autorzy |

## Aktualizacje (1.2.0)

- Źródło: GitHub Releases tego repozytorium (D8). Brane są tylko wydania z wierszem `versionCode=…` w opisie i sumą SHA-256 pliku, czyli zbudowane przez `release.yml`. Wersje testowe wydajemy więc tym samym workflow, z tagiem z myślnikiem (np. `v1.3.0-test.1`).
- Sprawdzenie ręczne albo (domyślnie wyłączone) raz dziennie przy starcie. Pobranie i instalacja zawsze po dotknięciu i potwierdzeniu w oknie Androida.
- Kopie podpisane innym kluczem (testowe A–S, klucz debug) system odrzuci: aplikacja pokazuje wtedy instrukcję kopia → odinstaluj → zainstaluj → przywróć.

## Ustawienia → Zdjęcia i zapis → Tryb ramki (K)

| Opcja | Zachowanie przy zapisie |
|---|---|
| **Ramka na zewnątrz** (domyślnie) | Zdjęcie 1:1, plik rośnie o margines – najszybsze. |
| **Oryginalny rozmiar pliku** | Zdjęcie zmniejszane do okna ramki (Lanczos przed LUT), dłuższy bok pliku = dłuższy bok oryginału. |

Dotyczy **zapisu** z włączoną ramką w edytorze. Geometria / proporcje ramki: [RAMKA-SPEC.md](RAMKA-SPEC.md).

## Ustawienia → Diagnostyka

Wszystko lokalnie; nic nie jest wysyłane z telefonu.

| Element | Domyślnie | Co robi |
|---|---|---|
| **Logi czasów** | Wył. | Bufor ~200 pomiarów (`open_*`, `preview`, `save_*`, `auto_suggest`, …). Wpis `last_crash` może pojawić się także przy wyłączonych logach. |
| **Eksportuj / Udostępnij log czasów** | — | CSV `retrofilm-czasy-…` (aktywne gdy są wpisy). |
| **Wyczyść log** | — | Kasuje bufor w pamięci. |
| **Zapis na GPU (eksperymentalny)** | **Wył.** (L) | Tylko etap LUT przy zapisie (AGSL/GLES). Przy pierwszym zapisie z GPU: probe vs CPU, potem bench `gpu_ms × wątki` vs CPU – na Mali zwykle zostaje CPU. AGSL po błędzie formatu 22 → `skipAgsl` + DataStore (O). Efekty sąsiedztwa (wyostrzanie, ziarno, …) zawsze na CPU w pasach. |

Kopia zapasowa (osobna sekcja): ustawienia / presety / ulubione → JSON; Scal albo Zastąp.

## Zoom podglądu (1.2.0)

Progi: detal od **1,5×**, dwukrotne dotknięcie **2,5×**, max **6×** (`ZoomState`).

- Podgląd całości (1280 px) zostaje na ekranie cały czas; Compose skaluje go razem z ramką.
- Od 1,5× na podgląd nakładany jest **ostry wycinek** widocznej części (`PreviewDetail`, `DetailRenderer`), liczony ze zdjęcia w rozdzielczości wczytania (do 2560 px) tą samą ścieżką co zapis. Analiza, winieta, maski, halacja, promień wyostrzania i ziarno odnoszą się do całego kadru, więc wycinek wygląda jak ten sam fragment zdjęcia liczonego w tej rozdzielczości.
- Działa z ramką i bez, także dla „Przed”. Wycinek ma 15% zapasu z każdej strony: ruch w jego granicach nic nie liczy, dalej liczone są same kafle (analiza zostaje w pamięci).
- Maski lokalne i wyrazistość: całość liczona raz, potem tylko wycinana. Przy podglądzie maski wyostrzania wycinka nie ma.
- Brak pamięci: powrót do podglądu całości, bez zamykania aplikacji.

## Wykończenie → Ziarno (S)

Suwaki **Ziarno** i **Rozmiar ziarna** (zakładka Wykończenie → Klisza):

- Ziarno domyślnie **wyłączone** (0). Wybór filmu **nie** włącza suwaka — tylko dobiera profil emulsji, gdy użytkownik sam włączy ziarno.
- Przy **100%** amplituda = karta techniczna wybranego filmu (`amount · σ(gEq)`, obwiednia Selwyna).
- Przy rozmiarze **50%** plamka = `grainUm` z profilu na klatce 35 mm.
- Warianty LUT `+`/`++` dziedziczą ziarno rodzica. B&W: tylko jasność. Instant: duże miękkie chmury barwnika.

Pełna tabela emulsji, mostki RMS/PGI/Fuji ×1,8 i testy: [ZIARNO.md](ZIARNO.md).

## Edytor: gesty i suwaki (1.3.0)

- **Suwak**: zakres ± wypełnia się od środka. Dwukrotne dotknięcie nazwy przywraca wartość domyślną (TalkBack: akcja „Przywróć wartość domyślną”).
- **Przeciąganie suwaka** (układ pionowy): szuflada znika, zostaje zdjęcie i wartość; podgląd odświeża się, gdy palec się zatrzyma, a całe przeciągnięcie to jeden krok „Cofnij”. Powiększone zdjęcie zostaje na miejscu.
- **Przytrzymanie zdjęcia** pokazuje oryginał (poza zakładką Kadr); przycisk „Przed” działa jak dotąd.
- **Kropka** przy grupie = coś w niej zmieniono.
- **Seria**: przełącznik zakresu i miniatury oryginałów w jednym rzędzie; numer i „✎” są na miniaturze.
- **Zapis**: format, chroma, przestrzeń barw i EXIF są pod „Więcej ustawień pliku”; zwinięty wiersz pokazuje, co wybrano.
