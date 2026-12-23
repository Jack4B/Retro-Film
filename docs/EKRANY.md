# Ekrany

> **Zmiany v2 (D12, redesign – makiety w [makiety/index.html](makiety/index.html), uzasadnienie w [OCENA-I-REDESIGN.md](OCENA-I-REDESIGN.md)):** nawigacja Start → Edytor (zakładki Film / Korekty / Ramka / Więcej) → zapis; osobne ekrany Seria, Biblioteka LUT i Eksport zastępuje pasek miniatur w Edytorze, „Biblioteka filmów” i arkusz „Zapisz”. „Ostatnie projekty” zastąpione ostatnio użytymi filmami i ostatnimi zapisami. Eksport tylko JPEG. W serii jeden film i jedna ramka, podpis osobno dla każdego zdjęcia. Własna galeria usunięta – tylko Photo Picker. Opis poniżej to stan sprzed v2 (do dalszej aktualizacji wraz z kodem).

> **Zmiany v3 (1.1.0, faza C, D15):** edytor ma pięć zakładek w kolejności pracy: **Kadr · Korekty · Film · Wykończenie · Ramka** (otwiera się na Korektach).
> - **Korekty** (przed filmem): Światło (ekspozycja, kontrast, światła, cienie, biele, czernie, tekstura, „Auto” i „Przygotuj pod film” jako przyciski w jednym rzędzie), Kolor, Odcienie (HSL), Detal (wyrazistość, dehaze, odszumianie koloru i jasności, ostrość koloru), Maski. „Wyzeruj korekty” nie rusza filmu ani wykończenia.
> - **Film**: wybór looku i intensywność (bez zmian).
> - **Wykończenie** (po filmie): Klisza (blaknięcie, ziarno, winieta), Wyostrzanie (w tym „Włosy i oczy mocniej, skóra słabiej”), Tonowanie, Krzywe. „Wyzeruj wykończenie” osobno. Ziarno (S): suwak domyślnie 0 (film go nie włącza); 100% = karta techniczna; rozmiar 50% = `grainUm` profilu — [ZIARNO.md](ZIARNO.md).
> - **Ramka**: bez zmian.
> Opis ekranów poniżej jest starszy (do aktualizacji z kodem).

Każdy ekran ma stany: pusty, ładowanie, błąd. UI po polsku, cele ≥ 48 dp, kontrast AA, TalkBack.

## 1. Start
- Przyciski „Jedno zdjęcie” i „Wiele zdjęć” (Photo Picker).
- Ostatnie projekty.
- Stan pusty z wyraźnym CTA.

## 2. Seria
- Siatka zdjęć, licznik.
- Dodaj / usuń / zmień kolejność; zaznaczanie długim przytrzymaniem + przeciąganiem.
- Ostrzeżenie o limicie i dużych plikach.

## 3. Edytor
- Film (LUT), intensywność, korekty – ustawiane raz dla serii.
- Przed/po jednym gestem.
- Przełącznik: zastosuj do wszystkich / tylko to zdjęcie.
- Pasek miniatur; kopiuj/wklej ustawienia.
- Szybki zapis jednym dotknięciem.

## 4. Biblioteka LUT + Dodaj LUT
- Każdy LUT ma źródło i licencję.
- Błędny `.cube` → jasny komunikat błędu.

## 5. Ramka i podpis
- Kwadratowa ramka, kolor: biały/kremowy/czarny; proporcje 1:1 lub oryginalne.
- Zdjęcia pionowe i poziome mieszczą się w kwadracie (bez kadrowania).
- Podpis odręczny (font OFL, np. Caveat, lub rysunek palcem – D2), kolor i rozmiar.
- Pasek EXIF (ISO, F, mm, S) – domyślnie wył.
- Podgląd na żywo; ta sama ramka dla całej serii.
- Bez znaków firm trzecich.

## 6. Eksport
- Zapisz / udostępnij; JPEG/PNG, jakość.
- Postęp „3 z 12”, praca w tle, anulowanie.
- GPS usunięty.
- „Ponów nieudane” – pozostałe wyniki zachowane.

## 7. Ustawienia
- Motyw (dynamic color opcjonalnie), domyślna ramka/podpis, jakość.
- Sekcja „Licencje i autorzy” – obowiązkowa.
