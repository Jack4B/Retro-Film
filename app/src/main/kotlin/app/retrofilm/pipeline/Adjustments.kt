package app.retrofilm.pipeline

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow

/**
 * Korekty obrazu po nałożeniu filmu: kontrast, nasycenie i temperatura w zakresie −1..1,
 * ekspozycja w EV (−[EXPOSURE_MAX_EV]..+[EXPOSURE_MAX_EV]).
 * Wartości neutralne ([None]) omijają ten krok, więc wynik filmu (golden testy silnika) się nie zmienia.
 * Model opisany w [AdjustmentProcessor]; ten sam kod w podglądzie i w zapisie.
 */
data class Adjustments(
    val exposure: Float = 0f,
    val contrast: Float = 0f,
    val saturation: Float = 0f,
    val temperature: Float = 0f,
    /** Tint −1..1: zielony ↔ magenta (druga oś balansu bieli). */
    val tint: Float = 0f,
    /**
     * Reszta automatycznego balansu bieli poza krzywą dzienną: przesunięcie założonej barwy oświetlenia w xy
     * (zob. [WhiteBalance.matrix]); bez suwaka, zerowana przy ręcznej zmianie temperatury/tintu.
     */
    val whiteDx: Float = 0f,
    val whiteDy: Float = 0f,
    /** Odwrócenie krzywej tonalnej telefonu 0..1 ([PhoneCurve]) – w trybie „Przygotuj pod film”. */
    val toneInversion: Float = 0f,
    /** Światła −1..1: minus przywraca szczegóły w jasnych partiach, plus je rozjaśnia. */
    val highlights: Float = 0f,
    /** Cienie −1..1: plus rozjaśnia ciemne partie, minus je pogłębia. */
    val shadows: Float = 0f,
    /** Biele −1..1: nachylenie krzywej przy białym końcu (plus – mocniejsze światła, minus – więcej detalu). */
    val whites: Float = 0f,
    /** Czernie −1..1: plus unosi okolice czerni (bez szarej czerni), minus je pogłębia. */
    val blacks: Float = 0f,
    /** Tekstura −1..1: detal średniej skali (plus wydobywa, minus wygładza, np. skórę); w cieniach słabsza. */
    val texture: Float = 0f,
    /** Blaknięcie 0..1: podniesiona czerń i przytłumiona biel (wygląd starej odbitki). */
    val fade: Float = 0f,
    /** Ziarno filmowe 0..1. */
    val grain: Float = 0f,
    /** Rozmiar ziarna 0..1 (0,5 = `grainUm` profilu wybranego filmu). */
    val grainSize: Float = DEFAULT_GRAIN_SIZE,
    /** Id filmu do profilu ziarna (puste = identity). Nie wpływa na [isNeutral] ani na włączenie ziarna. */
    val grainStockId: String = "",
    /** Winieta 0..1: przyciemnione rogi. */
    val vignette: Float = 0f,
    /** Halacja 0..1 (I): ciepła poświata wokół świateł ([Halation]); część wykończenia. */
    val halation: Float = 0f,
    /** Ilość wyostrzania 0..1 (zob. [Sharpener]); 0 = wyłączone. */
    val sharpness: Float = 0f,
    /** Promień wyostrzania 0,5..3 (1 = σ 1 px przy 4000 px dłuższego boku). */
    val sharpRadius: Float = SharpenParams.DEFAULT_RADIUS,
    /** Detal wyostrzania 0..1: 0 = maska nieostra bez aureoli, 1 = dekonwolucja. */
    val sharpDetail: Float = SharpenParams.DEFAULT_DETAIL,
    /** Maskowanie wyostrzania 0..1: 0 = wszędzie, 1 = tylko mocne krawędzie. */
    val sharpMasking: Float = 0f,
    val sharpMode: SharpenMode = SharpenMode.Standard,
    /** Wyostrzanie świadome treści: mocniej włosy i oczy, słabiej gładka skóra twarzy ([SemanticSharpen]). */
    val sharpSmart: Boolean = true,
    /** Podgląd maski krawędzi zamiast zdjęcia (tylko do ustawiania, nie jest korektą). */
    val sharpMaskPreview: Boolean = false,
    /** Wyrazistość −1..1: lokalny kontrast w półtonach; minus zmiękcza. */
    val clarity: Float = 0f,
    /** Usuwanie zamglenia 0..1 (dark channel prior, zob. [Dehaze]). */
    val dehaze: Float = 0f,
    /** Odszumianie kolorów 0..1 (zob. [ChromaDenoise]). */
    val denoise: Float = 0f,
    /** Odszumianie jasności 0..1 (zob. [LumaDenoise]). */
    val lumaDenoise: Float = 0f,
    /** Ostrość koloru 0..1: krawędzie koloru dopasowane do jasności po podpróbkowaniu chromy JPEG ([ChromaEdge]). */
    val chromaEdges: Float = 0f,
    /** Mikser HSL dla 8 zakresów barw ([HslAdjust]). */
    val hsl: HslAdjust = HslAdjust(),
    /** Barwa tonowania cieni (stopnie 0..360) i jego siła 0..1. */
    val shadowHue: Float = 0f,
    val shadowAmount: Float = 0f,
    /** Barwa tonowania świateł (stopnie 0..360) i jego siła 0..1. */
    val highlightHue: Float = 0f,
    val highlightAmount: Float = 0f,
    /** Balans tonowania −1..1: plus rozszerza zakres świateł, minus cieni. */
    val toneBalance: Float = 0f,
    /** Krzywe tonalne (główna i RGB), zob. [ToneCurve]. */
    val curves: ToneCurves = ToneCurves(),
    /** Maski lokalne (do [LocalMask.MAX_MASKS]) z własnymi korektami, zob. [LocalMask]. */
    val masks: List<LocalMask> = emptyList()
) {
    val isNeutral: Boolean get() = if (grainStockId.isEmpty()) this == None else copy(grainStockId = "") == None

    /** Ustawia film dla profilu ziarna bez zmiany siły ani rozmiaru suwaków. */
    fun withGrainStock(filmId: String): Adjustments = if (grainStockId == filmId) this else copy(grainStockId = filmId)

    /** Czy wyostrzanie korzysta z wykrywania twarzy ([SemanticSharpen]). */
    val usesSmartSharpen: Boolean get() = sharpness > 0f && sharpSmart

    /** Czy potrzebna jest warstwowa maska tonalna ([ToneMask]): cienie, światła albo tekstura. */
    val usesToneMask: Boolean get() = shadows != 0f || highlights != 0f || texture != 0f

    /** Czy potrzebny jest przebieg po sąsiedztwie pikseli ([DetailFilter]). */
    val hasDetail: Boolean get() = sharpness > 0f || clarity != 0f || sharpMaskPreview

    val sharpenParams: SharpenParams
        get() = SharpenParams(sharpness, sharpRadius, sharpDetail, sharpMasking, sharpMode)

    /**
     * Część „korekty” (przed filmem, D15): ekspozycja, balans bieli, światła i cienie, kontrast, kolor (nasycenie,
     * HSL), odszumianie, dehaze, wyrazistość i maski lokalne. Pola wykończenia mają wartości domyślne, więc gdy
     * zmieniono tylko wykończenie, wynik jest równy [None] i etap jest pomijany.
     */
    fun corrections(): Adjustments = copy(
        fade = 0f,
        grain = 0f,
        grainSize = DEFAULT_GRAIN_SIZE,
        grainStockId = "",
        vignette = 0f,
        halation = 0f,
        sharpness = 0f,
        sharpRadius = SharpenParams.DEFAULT_RADIUS,
        sharpDetail = SharpenParams.DEFAULT_DETAIL,
        sharpMasking = 0f,
        sharpMode = SharpenMode.Standard,
        sharpSmart = true,
        sharpMaskPreview = false,
        shadowHue = 0f,
        shadowAmount = 0f,
        highlightHue = 0f,
        highlightAmount = 0f,
        toneBalance = 0f,
        curves = ToneCurves()
    )

    /**
     * Część „wykończenie” (po filmie, D15): blaknięcie, tonowanie, krzywe tonalne, ziarno, winieta i wyostrzanie
     * (ziarno i winieta idą po ostrości). Pozostałe pola mają wartości domyślne.
     */
    fun finishing(): Adjustments = Adjustments(
        fade = fade,
        grain = grain,
        grainSize = grainSize,
        grainStockId = grainStockId,
        vignette = vignette,
        halation = halation,
        sharpness = sharpness,
        sharpRadius = sharpRadius,
        sharpDetail = sharpDetail,
        sharpMasking = sharpMasking,
        sharpMode = sharpMode,
        sharpSmart = sharpSmart,
        sharpMaskPreview = sharpMaskPreview,
        shadowHue = shadowHue,
        shadowAmount = shadowAmount,
        highlightHue = highlightHue,
        highlightAmount = highlightAmount,
        toneBalance = toneBalance,
        curves = curves
    )

    /** Czy potrzebny jest przebieg po całym obrazie przed korektami tonalnymi (dehaze, odszumianie). */
    val hasRestoration: Boolean get() = dehaze > 0f || denoise > 0f || lumaDenoise > 0f

    companion object {
        val None = Adjustments()
        const val DEFAULT_GRAIN_SIZE = 0.5f
        const val EXPOSURE_MAX_EV = 2f
    }
}

/**
 * Czysta matematyka korekt na pikselach ARGB (bez Androida), wzorowana na darktable / RawTherapee:
 * 1. ekspozycja i temperatura w świetle liniowym (mnożniki kanałów, jak „exposure” i balans bieli);
 *    temperatura i tint to adaptacja chromatyczna Bradforda ([WhiteBalance]) przy stałej luminancji bieli;
 * 2. miękkie przycięcie świateł (kolano od [KNEE]) zamiast ostrego obcięcia, bez zmiany odcienia
 *    ([HighlightRollOff]), potem kodowanie sRGB;
 * 3. nasycenie jak „vibrance”: plus wzmacnia głównie kolory mało nasycone (skóra i wysycone kolory
 *    nie przepalają się), minus odbarwia równomiernie, luminancja Rec.709 zachowana;
 * 4. kontrast krzywą sigmoidalną wokół szarości 0,5 (czernie i biele nieruchome, bez przycięć);
 *    wartości ujemne spłaszczają obraz ku szarości.
 */
@Suppress("TooManyFunctions") // jeden model korekt: wersje na bajtach i na float oraz etapy pomocnicze
class AdjustmentProcessor(private val adj: Adjustments) {
    private val m00: Float
    private val m01: Float
    private val m02: Float
    private val m10: Float
    private val m11: Float
    private val m12: Float
    private val m20: Float
    private val m21: Float
    private val m22: Float
    private val toLinear = FloatArray(BYTE_LEVELS) { srgbToLinear(PhoneCurve.invert(it / BYTE_MAX, adj.toneInversion)) }
    private val encode: FloatArray

    /** Przejście świateł do bieli bez zmiany odcienia; null, gdy korekty niczego nie rozjaśniają. */
    private val rollOff: HighlightRollOff?

    private val maskLut: FloatArray
    private val shadowGain = FloatArray(BYTE_LEVELS) { toneGain(adj.shadows, SHADOW_EV, shadowWeight(it / BYTE_MAX)) }
    private val highlightGain =
        FloatArray(BYTE_LEVELS) { toneGain(adj.highlights, HIGHLIGHT_EV, highlightWeight(it / BYTE_MAX)) }

    init {
        val exposure = 2.0.pow(adj.exposure.toDouble()).toFloat()
        val wb = WhiteBalance.matrix(adj.temperature, adj.tint, adj.whiteDx, adj.whiteDy)
        val m = FloatArray(MATRIX_SIZE) { wb[it] * exposure }
        m00 = m[IDX_00]
        m01 = m[IDX_01]
        m02 = m[IDX_02]
        m10 = m[IDX_10]
        m11 = m[IDX_11]
        m12 = m[IDX_12]
        m20 = m[IDX_20]
        m21 = m[IDX_21]
        m22 = m[IDX_22]
        // Kolano normalizuje się do największej sumy wiersza (jasność bieli); bez rozjaśniania krzywa jest tożsamością.
        val ceiling = maxOf(1f, m00 + m01 + m02, m10 + m11 + m12, m20 + m21 + m22)
        encode = FloatArray(ENCODE_SIZE + 1) { linearToSrgb(softClip(it.toFloat() / ENCODE_SCALE, ceiling)) }
        rollOff = if (ceiling > 1f) HighlightRollOff { softClip(it, ceiling) } else null
        maskLut = FloatArray(BYTE_LEVELS) { encodeLinear(toLinear[it] * exposure) }
    }

    private val rgb = FloatArray(3)
    private val hasTone = adj.shadows != 0f || adj.highlights != 0f
    private val textureBoost: TextureBoost? = if (adj.texture != 0f) TextureBoost(adj.texture) else null
    private val ends: LuminanceCurve? = if (adj.whites != 0f || adj.blacks != 0f) {
        LuminanceCurve { EndsCurve.at(it, adj.whites, adj.blacks) }
    } else {
        null
    }
    private val recovery: HighlightRecovery? = if (adj.highlights < 0f) HighlightRecovery(adj.highlights) else null
    private val layers = FloatArray(LAYER_COUNT)
    private val hsl: HslMixer? = if (adj.hsl.isNeutral) null else HslMixer(adj.hsl)
    private val toning: SplitToning? = if (adj.shadowAmount > 0f || adj.highlightAmount > 0f) {
        SplitToning(adj.shadowHue, adj.shadowAmount, adj.highlightHue, adj.highlightAmount, adj.toneBalance)
    } else {
        null
    }
    private val chroma: ChromaScaler? = if (adj.saturation != 0f) ChromaScaler(adj.saturation) else null
    private val contrast: LuminanceContrast? = if (adj.contrast != 0f) LuminanceContrast(adj.contrast) else null
    private val vignette: VignetteLut? = if (adj.vignette > 0f) VignetteLut(adj.vignette) else null
    private val curves: CurveLut? = if (adj.curves.isNeutral) null else CurveLut(adj.curves)
    private val hasEffects = adj.vignette > 0f || adj.grain > 0f || adj.halation > 0f

    /** Udział barwy bieżącego piksela w ziarnie (zob. [grainColor]); ustawiany tuż przed [effects]. */
    private var grainColorful = 1f

    /**
     * Przetwarza [count] pikseli ARGB w miejscu (alfa bez zmian). [width], [firstRow] i [totalRows]
     * opisują położenie porcji w obrazie (winieta i ziarno zależą od współrzędnych).
     */
    fun process(px: IntArray, count: Int = px.size, span: PixelSpan = PixelSpan(count), mask: ToneMask? = null) {
        val width = span.width
        val firstRow = span.firstRow
        val totalRows = span.totalRows
        val cell = grainCell(width, totalRows)
        var x = 0
        var row = firstRow
        for (i in 0 until count) {
            val c = px[i]
            val lr = toLinear[(c shr RED_SHIFT) and BYTE_MASK]
            val lg = toLinear[(c shr GREEN_SHIFT) and BYTE_MASK]
            val lb = toLinear[c and BYTE_MASK]
            develop(lr, lg, lb)
            chroma?.apply(rgb)
            hsl?.apply(rgb)
            texture(mask, x, row)
            if (hasTone) toneRecovery(mask, x, row)
            ends?.apply(rgb)
            contrast?.apply(rgb)
            curves?.apply(rgb)
            if (adj.fade > 0f) fade()
            grainColorful = grainColor()
            toning?.apply(rgb, luma())
            if (hasEffects) effects(x, row, width, totalRows, cell)
            val d = Dither.at(x, row)
            px[i] = (c and ALPHA_MASK) or (to8(rgb[0] + d) shl RED_SHIFT) or (to8(rgb[1] + d) shl GREEN_SHIFT) or
                to8(rgb[2] + d)
            if (++x == width) {
                x = 0
                row++
            }
        }
    }

    /**
     * Wersja [process] dla kanałów float (skala 0..255, bez zaokrągleń; [count] pikseli, rzędy szerokości
     * [PixelSpan.width] od wiersza [PixelSpan.firstRow]): korekty bez efektów (ziarno i winieta idą osobno, po
     * wyostrzaniu: [effectsPlanes]) i bez kwantyzacji. [xStep] > 1 dla podpróbkowanego wiersza (x = indeks · krok).
     */
    internal fun processPlanes(planes: Planes, count: Int, span: PixelSpan, mask: ToneMask?, xStep: Int = 1) {
        var x = 0
        var row = span.firstRow
        for (i in 0 until count) {
            val lr = linearOf(planes.r[i])
            val lg = linearOf(planes.g[i])
            val lb = linearOf(planes.b[i])
            develop(lr, lg, lb)
            chroma?.apply(rgb)
            hsl?.apply(rgb)
            val gx = span.firstCol + x * xStep
            texture(mask, gx, row)
            if (hasTone) toneRecovery(mask, gx, row)
            ends?.apply(rgb)
            contrast?.apply(rgb)
            curves?.apply(rgb)
            if (adj.fade > 0f) fade()
            planes.grainChroma[i] = grainColor()
            toning?.apply(rgb, luma())
            store(planes, i)
            if (++x == span.width) {
                x = 0
                row++
            }
        }
    }

    /** Winieta i ziarno na kanałach float: [count] pikseli od indeksu [from] (początek wiersza), położenie [span]. */
    internal fun effectsPlanes(planes: Planes, from: Int, count: Int, span: PixelSpan, halation: Halation.Map? = null) {
        if (!hasEffects) return
        val cell = grainCell(span.totalCols, span.totalRows)
        var x = 0
        var row = span.firstRow
        for (i in from until from + count) {
            rgb[0] = planes.r[i] / BYTE_MAX
            rgb[1] = planes.g[i] / BYTE_MAX
            rgb[2] = planes.b[i] / BYTE_MAX
            grainColorful = planes.grainChroma[i]
            val gx = span.firstCol + x
            if (halation != null) Halation.apply(rgb, halation.at(gx, row), adj.halation)
            effects(gx, row, span.totalCols, span.totalRows, cell)
            store(planes, i)
            if (++x == span.width) {
                x = 0
                row++
            }
        }
    }

    /** Ekspozycja i balans bieli w świetle liniowym, kolano świateł i kodowanie gamma do [rgb]. */
    private fun develop(lr: Float, lg: Float, lb: Float) {
        rgb[0] = m00 * lr + m01 * lg + m02 * lb
        rgb[1] = m10 * lr + m11 * lg + m12 * lb
        rgb[2] = m20 * lr + m21 * lg + m22 * lb
        if (rollOff?.apply(rgb) == true) return
        for (k in 0..2) rgb[k] = encodeLinear(rgb[k])
    }

    private fun store(planes: Planes, i: Int) {
        planes.r[i] = rgb[0].coerceIn(0f, 1f) * BYTE_MAX
        planes.g[i] = rgb[1].coerceIn(0f, 1f) * BYTE_MAX
        planes.b[i] = rgb[2].coerceIn(0f, 1f) * BYTE_MAX
    }

    /** sRGB → światło liniowe dla wartości 0..255 (interpolacja między poziomami, dla całkowitych dokładnie). */
    private fun linearOf(v: Float): Float {
        val i = v.toInt().coerceIn(0, BYTE_LEVELS - 2)
        return toLinear[i] + (toLinear[i + 1] - toLinear[i]) * (v - i).coerceIn(0f, 1f)
    }

    private val grainProfile = FilmGrainProfiles.of(adj.grainStockId)

    private fun grainCell(width: Int, totalRows: Int): Float =
        FilmGrain.cellPx(width, totalRows, adj.grainSize, grainProfile.grainUm)

    private fun luma() = LUM_R * rgb[0] + LUM_G * rgb[1] + LUM_B * rgb[2]

    /**
     * Cienie i światła jako ekspozycja warstwy bazowej: rozkład na bazę (jasność wygładzona filtrem prowadzonym,
     * [ToneMask]) i detal; mnożnik 2^(siła · zakres EV · waga(baza)) przeniesiony z liniowego na kodowanie gamma
     * przesuwa tony, a ten sam mnożnik na wszystkich kanałach zachowuje barwę i lokalny kontrast detalu.
     * Piksel jaśniejszy od bazy (iskra światła) nie jest traktowany jak cień, a ciemniejszy od bazy (detal w jasnym
     * obszarze) nie jest traktowany jak światło.
     */
    private fun toneRecovery(mask: ToneMask?, x: Int, row: Int) {
        val own = luma()
        var chromaBoost = 0f
        val base: Float
        if (mask != null) {
            mask.sampleLayers(x, row, layers)
            layers[0] = maskLut[maskIndex(layers[0])]
            layers[1] = maskLut[maskIndex(layers[1])]
            base = layers[0]
        } else {
            base = own
            layers[1] = own
            layers[2] = 0f
        }
        val shadowY = (base + maxOf(base, own)) * HALF
        val shadowLift = shadowGain[maskIndex(shadowY)]
        var m = shadowLift
        if (recovery != null) {
            // światła ujemne: kompresja bazy i wzmocnienie detalu w dwóch skalach (HighlightRecovery)
            m *= recovery.ratio(own, base, layers[1], layers[2])
            chromaBoost = recovery.chromaBoost(base)
        } else {
            m *= highlightGain[maskIndex((base + minOf(base, own)) * HALF)]
        }
        // Przy przyciemnianiu bazy (światła) detal ponad nią rośnie tak, by jego bezwzględny kontrast się zachował
        // (jak w local Laplacian / Durand–Dorsey): chmury na przyciemnionym niebie zostają wyraźne zamiast spłaszczyć
        // się do szarości. Przy rozjaśnianiu cieni detalu nie wzmacniamy (rósłby sam szum).
        val baseGain = shadowGain[maskIndex(base)] * if (recovery != null) 1f else highlightGain[maskIndex(base)]
        if (baseGain < 1f && base > TONE_MIN_BASE) {
            val boost = minOf(1f / baseGain - 1f, TONE_BOOST_CAP) * TONE_DETAIL
            val ratio = (own / base).coerceIn(TONE_RATIO_MIN, TONE_RATIO_MAX)
            m *= (1f + boost * (ratio - 1f)).coerceIn(TONE_BOOST_MIN, TONE_BOOST_MAX)
        }
        // Chromę skalujemy słabiej niż jasność: przy przyciemnianiu prawie nie szarzeje, przy rozjaśnianiu rośnie
        // umiarkowanie.
        val keep = if (m < 1f) TONE_KEEP_DARKEN else TONE_KEEP_LIFT
        val s = 1f + (1f - keep) * (m - 1f) + chromaBoost
        val y = if (shadowLift > 1f && m > 1f && mask != null) liftedLuma(own, m, layers[1]) else own * m
        for (k in 0..2) rgb[k] = (y + (rgb[k] - own) * s).coerceAtLeast(0f)
        // kolor ponad bielą oddaje część rozjaśnienia, żeby zachód słońca nie zbielał; szarości bez zmian
        val peak = maxOf(rgb[0], rgb[1], rgb[2])
        fitPeak(rgb, if (peak > 1f) y * (1f - TONE_KEEP_COLOR + TONE_KEEP_COLOR / peak) else y)
    }

    /** Tekstura: detal średniej skali z [ToneMask], przed cieniami i światłami (maska opisuje jasność sprzed nich). */
    private fun texture(mask: ToneMask?, x: Int, row: Int) {
        if (textureBoost == null || mask == null) return
        mask.sampleLayers(x, row, layers)
        val own = luma()
        val m = textureBoost.ratio(own, maskLut[maskIndex(layers[1])], layers[2])
        for (k in 0..2) rgb[k] *= m
        fitPeak(rgb, own * m)
    }

    /**
     * Rozjaśnione cienie bez wzmacniania szumu: baza średnia [mid] rośnie o pełny mnożnik [m], a detal drobny
     * (różnica piksela od bazy) tylko o 1 + [SHADOW_DETAIL]·(m − 1), więc szum w cieniach rośnie wolniej niż jasność.
     */
    private fun liftedLuma(own: Float, m: Float, mid: Float): Float =
        mid * m + (own - mid) * (1f + SHADOW_DETAIL * (m - 1f))

    private fun maskIndex(y: Float): Int = (y * BYTE_MAX + HALF).toInt().coerceIn(0, BYTE_LEVELS - 1)

    private fun fade() {
        val lift = FADE_LIFT * adj.fade
        val top = FADE_TOP * adj.fade
        for (k in 0..2) rgb[k] = lift + rgb[k] * (1f - lift - top)
        // wyblakły pigment traci też chromę
        val y = luma()
        val keep = 1f - FADE_DESAT * adj.fade
        for (k in 0..2) rgb[k] = y + (rgb[k] - y) * keep
    }

    /**
     * Udział barwy piksela dla ziarna (0 szary .. 1 barwny), liczony przed tonowaniem, żeby zdjęcie czarno-białe
     * (film czarno-biały, odbarwione zdjęcie) nawet stonowane dostawało ziarno szare, nie kolorowe.
     */
    private fun grainColor(): Float {
        if (adj.grain <= 0f) return 1f
        val hi = maxOf(rgb[0], rgb[1], rgb[2])
        val lo = minOf(rgb[0], rgb[1], rgb[2])
        return FilmGrain.colorfulness(hi - lo)
    }

    private val grainNoise = FloatArray(GRAIN_LAYERS)

    private fun effects(x: Int, y: Int, width: Int, rows: Int, cell: Float) {
        if (adj.vignette > 0f) {
            // odległość od osi w pikselach względem połowy przekątnej: koło, nie elipsa (I, audyt efektów)
            val dx = x + HALF - width / 2f
            val dy = y + HALF - rows / 2f
            val f =
                vignette?.gain((dx * dx + dy * dy) / ((width.toFloat() * width + rows.toFloat() * rows) * HALF * HALF))
                    ?: 1f
            for (k in 0..2) rgb[k] *= f
        }
        if (adj.grain > 0f) {
            val stops = FilmGrain.stops(luma().coerceIn(0f, 1f), adj.grain, grainProfile.sigmaEv)
            FilmGrain.pixel(x, y, cell, grainNoise, grainProfile)
            for (k in 0..2) {
                rgb[k] *= FilmGrain.gain(
                    stops,
                    FilmGrain.mix(grainNoise[0], grainNoise[k + 1], grainColorful, grainProfile.chromaShare)
                )
            }
        }
    }

    private fun encodeLinear(v: Float): Float {
        val idx = (v * ENCODE_SCALE + HALF).toInt().coerceIn(0, ENCODE_SIZE)
        return encode[idx]
    }

    private fun to8(v: Float): Int = (v * BYTE_MAX + HALF).toInt().coerceIn(0, BYTE_LEVELS - 1)

    companion object {
        private const val GRAIN_LAYERS = 4
        const val KNEE = 0.8f
        private const val SHADOW_EV = 2.0f
        internal const val HIGHLIGHT_EV = 1.2f
        private const val GAMMA_INV = 0.4545f
        private const val SHADOW_FROM = 0.15f
        private const val SHADOW_TO = 0.55f
        private const val HIGHLIGHT_FROM = 0.40f
        private const val HIGHLIGHT_TO = 0.90f
        private const val BLACK_GUARD = 0.06f
        private const val LAYER_COUNT = 3
        private const val SHADOW_DETAIL = 0.1f
        private const val TONE_DETAIL = 2.2f
        private const val TONE_BOOST_CAP = 4f
        private const val TONE_KEEP_DARKEN = 0.9f
        private const val TONE_KEEP_LIFT = 0.6f
        private const val TONE_KEEP_COLOR = 0.75f
        private const val TONE_MIN_BASE = 0.02f
        private const val TONE_RATIO_MIN = 0.25f
        private const val TONE_RATIO_MAX = 4f
        private const val TONE_BOOST_MIN = 0.5f
        private const val TONE_BOOST_MAX = 1.8f
        private const val MATRIX_SIZE = 9
        private const val IDX_00 = 0
        private const val IDX_01 = 1
        private const val IDX_02 = 2
        private const val IDX_10 = 3
        private const val IDX_11 = 4
        private const val IDX_12 = 5
        private const val IDX_20 = 6
        private const val IDX_21 = 7
        private const val IDX_22 = 8
        private const val FADE_LIFT = 0.12f
        private const val FADE_TOP = 0.06f
        private const val FADE_DESAT = 0.2f
        private const val HASH_X = 374761393
        private const val HASH_Y = 668265263
        private const val HASH_SALT = 1442695041
        private const val HASH_MIX = 1274126177
        private const val HASH_SHIFT_A = 13
        private const val HASH_SHIFT_B = 16
        private const val HASH_MASK = 0xFFFF
        private const val HASH_HALF = 32767.5f
        private const val BYTE_LEVELS = 256
        private const val BYTE_MAX = 255f
        private const val BYTE_MASK = 0xFF
        private const val ALPHA_MASK = 0xFF000000.toInt()
        private const val RED_SHIFT = 16
        private const val GREEN_SHIFT = 8
        private const val ENCODE_SCALE = 4096f
        private const val ENCODE_MAX_LINEAR = 4.5f
        private const val ENCODE_SIZE = (ENCODE_MAX_LINEAR * ENCODE_SCALE).toInt()
        private const val HALF = 0.5f
        private const val LUM_R = 0.2126f
        private const val LUM_G = 0.7152f
        private const val LUM_B = 0.0722f
        private const val SIGMOID_GAIN = 8f
        private const val FLATTEN = 0.8f
        private const val SRGB_LINEAR_CUT = 0.04045f
        private const val SRGB_LINEAR_CUT_ENC = 0.0031308f
        private const val SRGB_SLOPE = 12.92f
        private const val SRGB_A = 0.055f
        private const val SRGB_GAMMA = 2.4

        /** Deterministyczny szum −1..1 dla komórki ([x], [y]) i kanału [salt] (ten sam obraz = to samo ziarno). */
        fun noise(x: Int, y: Int, salt: Int): Float {
            var h = x * HASH_X + y * HASH_Y + salt * HASH_SALT
            h = (h xor (h ushr HASH_SHIFT_A)) * HASH_MIX
            h = h xor (h ushr HASH_SHIFT_B)
            return (h and HASH_MASK) / HASH_HALF - 1f
        }

        /**
         * Waga cieni: 0 w samej czerni (punkt czerni i szum nie są podbijane), pełna w ciemnych tonach,
         * gładko maleje do 0 przy jasności [SHADOW_TO] (okolice szarości 18%).
         */
        fun shadowWeight(y: Float): Float =
            smoothstep(0f, BLACK_GUARD, y) * (1f - smoothstep(SHADOW_FROM, SHADOW_TO, y))

        /** Waga świateł: 0 poniżej [HIGHLIGHT_FROM], gładko rośnie do 1 przy [HIGHLIGHT_TO]. */
        fun highlightWeight(y: Float): Float = smoothstep(HIGHLIGHT_FROM, HIGHLIGHT_TO, y)

        @Suppress("MagicNumber")
        private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
            val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
            return t * t * (3f - 2f * t)
        }

        /** Mnożnik w kodowaniu gamma odpowiadający [amount]·[evRange]·[weight] EV w świetle liniowym. */
        fun toneGain(amount: Float, evRange: Float, weight: Float): Float =
            2.0.pow((amount * evRange * weight * GAMMA_INV).toDouble()).toFloat()

        fun srgbToLinear(v: Float): Float = if (v <=
            SRGB_LINEAR_CUT
        ) {
            v / SRGB_SLOPE
        } else {
            ((v + SRGB_A) / (1 + SRGB_A)).toDouble().pow(SRGB_GAMMA).toFloat()
        }

        fun linearToSrgb(v: Float): Float = if (v <= SRGB_LINEAR_CUT_ENC) {
            v * SRGB_SLOPE
        } else {
            ((1 + SRGB_A) * v.toDouble().pow(1 / SRGB_GAMMA) - SRGB_A).toFloat()
        }

        /**
         * Miękkie kolano świateł: tożsamość do [KNEE], potem płynne dojście do 1,0 w punkcie [ceiling]
         * (największy mnożnik korekt). Gdy [ceiling] <= 1, nic nie jest rozjaśniane i krzywa jest tożsamością.
         */
        fun softClip(v: Float, ceiling: Float): Float {
            if (ceiling <= 1f || v <= KNEE) return v.coerceAtMost(1f)
            val width = 1f - KNEE
            val shape = (1f - exp(-(v - KNEE) / width)) / (1f - exp(-(ceiling - KNEE) / width))
            return KNEE + width * shape.coerceAtMost(1f)
        }

        /** Krzywa kontrastu na wartości 0..1: sigmoida (c > 0) albo spłaszczenie (c < 0); 0, 0,5 i 1 stałe. */
        fun contrastCurve(x: Float, c: Float): Float = when {
            c == 0f -> x
            c < 0f -> (x * (1f + FLATTEN * c) - HALF * FLATTEN * c).coerceIn(0f, 1f)
            else -> sigmoid(x, SIGMOID_GAIN * c)
        }

        private fun sigmoid(x: Float, k: Float): Float {
            fun s(t: Float) = 1f / (1f + exp(-k * (t - HALF)))
            val lo = s(0f)
            return ((s(x) - lo) / (s(1f) - lo)).coerceIn(0f, 1f)
        }
    }
}

/** Położenie porcji pikseli w obrazie: szerokość wiersza, pierwszy wiersz i liczba wierszy całego obrazu. */
data class PixelSpan(
    val width: Int,
    val firstRow: Int = 0,
    val totalRows: Int = 1,
    /** Kafel (I): pierwsza kolumna porcji i szerokość całego obrazu (winieta, ziarno, mapy w niskiej rozdz.). */
    val firstCol: Int = 0,
    val totalCols: Int = width
)

/** Nakłada [Adjustments] na bitmapę (nowa bitmapa ARGB_8888, źródło bez zmian). */
object AdjustmentsApplier {
    private const val ROWS_PER_CHUNK = 64

    /**
     * [deband] = true dodaje na końcu odbandowanie wejścia filmu ([Deband]) i wymusza przebieg także przy neutralnych
     * korektach (zdjęcie wychodzi z ditheringiem, a wartości w płaskich gradientach są podpoziomowe).
     */
    fun apply(src: Bitmap, adj: Adjustments, deband: Boolean = false, faces: List<FaceBox> = emptyList()): Bitmap {
        if ((adj.isNeutral && !deband) || adj.sharpMaskPreview) return applyLegacy(src, adj)
        val out = StripPipeline.run(src, adj, deband, faces)
        val blender = MaskBlender(adj.masks, out.width, out.height).takeUnless { it.isEmpty }
        if (blender != null) blendMasks(out, blender, adj.masks.any { it.hasEffect && it.usesTone })
        return out
    }

    /**
     * Dawny potok: kilka przebiegów na pełnych tablicach 8-bitowych (odszumianie, dehaze, korekty, maski, ostrość).
     * Zostaje do podglądu maski ostrości i jako wzorzec w testach równoważności z [StripPipeline].
     */
    internal fun applyLegacy(src: Bitmap, adj: Adjustments): Bitmap {
        if (adj.isNeutral) return src
        return applyTo(if (adj.hasRestoration) restore(src, adj) else src, adj)
    }

    /** Dehaze i odszumianie na kopii źródła, przed korektami tonalnymi (żeby nie usuwały ziarna z efektów). */
    private fun restore(src: Bitmap, adj: Adjustments): Bitmap {
        val w = src.width
        val h = src.height
        val all = IntArray(w * h)
        src.getPixels(all, 0, w, 0, 0, w, h)
        ChromaDenoise.apply(all, w, h, adj.denoise)
        LumaDenoise.apply(all, w, h, adj.lumaDenoise)
        Dehaze.apply(all, w, h, adj.dehaze)
        val work = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        work.setPixels(all, 0, w, 0, 0, w, h)
        return work
    }

    private fun applyTo(src: Bitmap, adj: Adjustments): Bitmap {
        val w = src.width
        val h = src.height
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val blender = MaskBlender(adj.masks, w, h).takeUnless { it.isEmpty }
        val mask = if (adj.usesToneMask) buildMask(src) else null
        // kawałki po ROWS_PER_CHUNK wierszy są niezależne; każdy wątek ma własny procesor i bufor (stan roboczy)
        Parallel.forEach(
            (h + ROWS_PER_CHUNK - 1) / ROWS_PER_CHUNK,
            { AdjustmentProcessor(adj) to IntArray(w * ROWS_PER_CHUNK) }
        ) { (processor, buf), chunk ->
            val y = chunk * ROWS_PER_CHUNK
            val rows = minOf(ROWS_PER_CHUNK, h - y)
            synchronized(src) { src.getPixels(buf, 0, w, 0, y, w, rows) }
            processor.process(buf, w * rows, PixelSpan(w, y, h), mask)
            synchronized(out) { out.setPixels(buf, 0, w, 0, y, w, rows) }
        }
        if (blender != null) blendMasks(out, blender, adj.masks.any { it.hasEffect && it.usesTone })
        if (adj.hasDetail) {
            val all = IntArray(w * h)
            out.getPixels(all, 0, w, 0, 0, w, h)
            DetailFilter.apply(all, w, h, adj.sharpenParams, adj.clarity, adj.sharpMaskPreview)
            out.setPixels(all, 0, w, 0, 0, w, h)
        }
        return out
    }

    /**
     * Maski lokalne na już skorygowanym globalnie obrazie [out]: drugie przejście porcjami. Cienie i światła w
     * maskach korzystają z maski tonalnej policzonej z tego samego (skorygowanego) obrazu, więc działają na warstwie
     * bazowej jak korekty globalne i nie tworzą aureoli, a nie punktowo.
     */
    private fun blendMasks(out: Bitmap, blender: MaskBlender, usesTone: Boolean) {
        val w = out.width
        val tone = if (usesTone) buildMask(out) else null
        val buf = IntArray(w * ROWS_PER_CHUNK)
        var y = 0
        while (y < out.height) {
            val rows = minOf(ROWS_PER_CHUNK, out.height - y)
            out.getPixels(buf, 0, w, 0, y, w, rows)
            blender.blend(buf, w * rows, y, tone)
            out.setPixels(buf, 0, w, 0, y, w, rows)
            y += rows
        }
    }

    /** Lokalna jasność obrazu źródłowego dla cieni i świateł (jedno dodatkowe przejście porcjami). */
    private fun buildMask(src: Bitmap): ToneMask {
        val w = src.width
        val builder = ToneMask.Builder(w, src.height)
        val buf = IntArray(w * ROWS_PER_CHUNK)
        var y = 0
        while (y < src.height) {
            val rows = minOf(ROWS_PER_CHUNK, src.height - y)
            src.getPixels(buf, 0, w, 0, y, w, rows)
            builder.add(buf, w * rows, w, y)
            y += rows
        }
        return builder.build()
    }

    /** Wygodny skrót dla testów i podglądów małych kafelków. */
    fun applyToPixel(argb: Int, adj: Adjustments): Int {
        val px = intArrayOf(argb)
        AdjustmentProcessor(adj).process(px)
        return px[0]
    }
}
