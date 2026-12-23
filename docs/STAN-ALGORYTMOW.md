# Stan algorytmów (do aktualizacji po każdej zmianie)

Legenda: ✅ gotowe (metoda z literatury lub standard branżowy, testy, sprawdzone na zdjęciach testowych) ·
🟡 działa, ale do poprawy · ❌ brak. Szczegóły metod: docs/ALGORYTMY.md. Raport liczbowy: gałąź `quality-report`
(workflow „Quality report”: 5 zdjęć testowych, sztuczna mgła i szum o znanych parametrach, arkusze przed/po).

| Moduł | Plik | Stan | Co zostało |
|---|---|---|---|
| Silnik filmów (LUT 3D) | core/engine | ✅ | golden testy (identity dE < 1, GPU vs CPU) |
| Ekspozycja i kolano świateł | pipeline/Adjustments.kt, HighlightRollOff.kt | ✅ | mnożnik w świetle liniowym, miękkie kolano; od 1.3.0 kolor dochodzi do bieli po stałym odcieniu (środkowy kanał trzyma proporcję między skrajnymi, dalej łagodne odbarwianie) |
| Balans bieli (temperatura, tint) | pipeline/WhiteBalance.kt | ✅ | adaptacja Bradforda, stała luminancja bieli |
| Cienie i światła | Adjustments.kt, ToneMask.kt | ✅ v4 | baza z filtru prowadzonego + detal, ochrona czerni; przecieki ≈ 0 |
| Kontrast | ColorGrade.kt (LuminanceContrast) | ✅ | opcja krzywej filmowej z pivotem 18% |
| Nasycenie / vibrance | ColorGrade.kt (ChromaScaler) | ✅ | OKLab, ochrona skóry, gamut bisekcją |
| HSL | HslMixer.kt, OkLab.kt | ✅ | OKLCH, zakresy wg kątów pierwotnych sRGB |
| Tonowanie | SplitToning.kt | ✅ | OKLab, bez zmiany L |
| Wyrazistość | DetailFilter.kt | ✅ | baza z filtru prowadzonego (bez halo) |
| Wyostrzanie | Sharpener.kt, SharpenPlanner.kt | ✅ | USM / dekonwolucja RL, maska krawędzi z podglądem, Auto |
| Dehaze | Dehaze.kt | ✅ | DCP + filtr prowadzony, kompensacja jasności (0,25); od 1.3.0 prawie szare światło atmosferyczne (bez żółtego zafarbu od błękitnego nieba) i ochrona jasnych płaszczyzn bez faktury (niebo, ściana, śnieg), wyłączana, gdy przedmioty obok są zamglone (błękitne niebo chronione zawsze) |
| Odszumianie kolorów | ChromaDenoise.kt | ✅ | Cb/Cr z jasnością jako przewodnikiem |
| Odszumianie jasności | LumaDenoise.kt | ✅ | od 1.3.0 NLM (okno 9×9, otoczenia 5×5) sterowany zmierzonym szumem; σ nadal jedna dla całego zdjęcia |
| Winieta | ColorGrade.kt (VignetteLut) | ✅ | cos⁴; ewentualnie środek/zaokrąglenie |
| Ziarno | FilmGrain.kt, FilmGrainProfiles.kt | ✅ | model kryształów srebra; amplituda z karty (σ(gEq) @ 100% suwaka); rozmiar względem klatki 35 mm; B&W bez chromy; instant — duże miękkie chmury; 1.1.12 + wydanie S; zob. [ZIARNO.md](ZIARNO.md) |
| Blaknięcie | Adjustments.kt | ✅ | podniesiona czerń, przytłumiona biel, odbarwienie |
| Dithering 8 bit | Dither.kt | ✅ | TPDF ±0,5 |
| Geometria: obrót, kadr, perspektywa | Geometry.kt, Perspective.kt, CropFit.kt, BicubicWarp.kt | ✅ | perspektywa pion/poziom z auto-kadrem, kadr gestem (przeciągnięcie, szczypnięcie), siatka trójpodziału |
| Zmiana rozmiaru | Resampler.kt | ✅ | Lanczos 3 w eksporcie i podglądzie |
| Ramka i podpis | core/frame, FrameRenderer.kt | ✅ | podpis zachowuje rozmiar z suwaka, zawijanie |
| Znak wodny QR | Watermark.kt | ✅ | ikona + nazwa + QR |
| Edycja serii zdjęć | EditBook.kt, SeriesFrame.kt | ✅ | zmiana na zdjęciu zostaje przy nim (film, moc, korekty, maski, kadr, ramka i podpis); przełącznik „Ramka do wszystkich zdjęć” daje wspólny wygląd ramki z osobnym podpisem; znak wodny wspólny |
| Presety użytkownika | Presets.kt | ✅ | bez kadru/ramki (świadomie) |
| Eksport | ExportPipeline.kt | ✅ | jakość JPEG, maks. rozmiar, wyostrzanie wyjściowe; GPS usuwany |
| Krzywe tonalne | ToneCurve.kt | ✅ | RGB + R/G/B, PCHIP, edytor z punktami |
| Maski lokalne | LocalMask.kt | ✅ | liniowa i radialna, własne korekty z maską tonalną cieni/świateł; brak malowania pędzlem i masek luminancji |
| Skóra bez wykrytej twarzy | SkinMask.kt, SemanticSharpen.kt | ✅ | od 1.3.0: barwa CbCr + zwarta, gładka plama; chroni przed wyostrzaniem profil, szyję i ręce; pomijana, gdy cały kadr ma barwę skóry |
| Auto-ulepszenie | AutoEnhance.kt, SceneAnalysis.kt | ✅ | scena: twarze (FaceDetector), skóra, niebo, rośliny, dominanta; profil obiektywu i sieci neuronowe poza zakresem |

Szczegółowa ocena jakości modułów i plan ulepszeń (ze stanem wdrożenia na 1.1.12): [PRZEGLAD-ALGORYTMOW.md](PRZEGLAD-ALGORYTMOW.md).

## Dalsze pomysły (nic z tabeli nie jest już ❌)

- **Dodge & Burn**: wyrównanie skóry (pasmo środkowe, maska z twarzy i rozrostu) i pędzel; plan: [PLAN-DODGE-BURN.md](PLAN-DODGE-BURN.md).
- Automatyczne prostowanie horyzontu i pionów (transformata Hough po wykrywaniu krawędzi) i auto-perspektywa.
- Maski: pędzel, maska luminancji i koloru, maska krawędzi; tonalna maska cieni/świateł także dla masek lokalnych.
- Odszumianie: σ zależna od jasności (Poisson–Gaussa) i ISO z EXIF; szum gruboziarnisty (plamy większe niż 5 px).
- Auto-ulepszenie z rozpoznawaniem scen (twarz, niebo) i profil obiektywu (winietowanie, dystorsja).
- Ziarno z kart technicznych (profile emulsji, RMS/PGI/`gEq`) — **wdrożone w S**; opis: [ZIARNO.md](ZIARNO.md). Dalej odłożony model Boolean (Newson 2017) i osobna geometria 120.

## Raport końcowy (alpha.16, CI, 5 zdjęć testowych)

- Cienie +100%: ciemna ćwiartka +20…+28 poziomów (na bardzo jasnym zdjęciu +7), przeciek na jasne partie 0…+7, zmiana barwy < 0,4°.
- Światła −100%: jasna ćwiartka −9…−75 poziomów, przeciek na ciemne partie 0…−6.
- Wyrazistość +80%: energia detalu +3…+35%, średnia jasność ±1.
- Dehaze (sztuczna mgła, PSNR vs oryginał): +2…+7 dB na 3 z 5 zdjęć; na ciemnych (kwiat, owoce) kompensacja jasności obniżała PSNR – zmniejszona do 0,25.
- Odszumianie kolorów: błąd chrominancji −50…−80%, dryf jasności ≈ 1,5 poziomu.
- Nasycenie +60%: barwność +13…+32% bez przycinania kanałów.
- Wydajność (12 Mpx, runner CI): wszystko naraz ≈ 4,3 s (telefon kilka razy wolniej); OKLab i wyostrzanie zoptymalizowane tablicami i prostszym soft-clipem.
