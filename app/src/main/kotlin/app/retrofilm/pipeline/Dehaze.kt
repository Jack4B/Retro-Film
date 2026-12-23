package app.retrofilm.pipeline

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Usuwanie zamglenia metodą „dark channel prior” (He, Sun, Tang 2009) z udoskonaleniem mapy transmisji
 * filtrem prowadzonym ([GuidedFilter]): w obszarach bez mgły co najmniej jeden kanał koloru jest w pobliżu
 * czarny, więc jego jasność wskazuje grubość mgły. Model: I = J·t + A·(1−t); odzyskujemy J = (I−A)/t + A.
 * Mapa t liczona w zmniejszonej skali; sam obraz jest przetwarzany w pełnej rozdzielczości.
 *
 * Założenie „w każdej łatce jest czarny piksel” nie zachodzi na jasnych, szarych scenach (pochmurna plaża, śnieg):
 * zawyża wtedy grubość mgły i przyciemnia półtony. Dlatego łatka jest duża (więcej szans na prawdziwy cień; krawędzie
 * ratuje filtr prowadzony), ω < 1 zostawia odrobinę mgły (naturalna głębia), a transmisja nie spada poniżej [T_MIN].
 * Dobrane na zdjęciach stockowych z syntetyczną mgłą o znanej transmisji (StockPhotoQualityTest): PSNR rośnie na
 * każdym zdjęciu, także na pochmurnym.
 */
@Suppress("TooManyFunctions")
internal object Dehaze {
    internal const val TARGET = 640
    private const val CHANNELS = 3
    private const val PATCH_DIV = 25
    private const val GUIDE_DIV = 40
    private const val OMEGA = 0.85f
    private const val T_MIN = 0.35f
    private const val EPS = 0.0012f
    private const val TOP_FRACTION = 0.001f
    private const val A_MIN = 150f
    private const val BYTE_MAX = 255f
    private const val MASK = 0xFF
    private const val RED_SHIFT = 16
    private const val GREEN_SHIFT = 8
    private const val ALPHA_MASK = 0xFF000000.toInt()
    private const val LUMA_R = 0.2126f
    private const val LUMA_G = 0.7152f
    private const val LUMA_B = 0.0722f
    private const val HALF = 0.5f

    /** Światło atmosferyczne jest prawie szare: najsłabszy kanał nie spada poniżej tej części najsilniejszego. */
    private const val AIR_NEUTRAL = 0.9f
    private const val BRIGHT_FROM = 0.75f
    private const val BRIGHT_TO = 0.95f
    private const val FLAT_DIV = 80
    private const val FLAT_FULL = 0.012f
    private const val FLAT_NONE = 0.04f
    private const val NEAR_DIV = 8
    private const val MIN_WEIGHT = 1e-6
    private const val HAZE_FROM = 0.35f
    private const val HAZE_TO = 0.55f
    private const val VIVID_FROM = 0.2f
    private const val VIVID_TO = 0.4f
    private const val SKY_FROM = 0.9f
    private const val SKY_TO = 1.0f
    private const val SKY_MIX_A = 3f
    private const val SKY_MIX_B = 2f
    private const val COMPENSATE = 0.25f
    private const val MAX_GAIN = 1.5f
    private const val ROWS = 64
    private const val SUM_CHUNK = 1 shl 20

    /** Wynik analizy: światło atmosferyczne, mapa transmisji (w [low]), kompensacja jasności, mgła 0..1 przy niebie. */
    class Plan(val low: Lowres, val airlight: FloatArray, val t: FloatArray, var gain: Float = 1f, val haze: Float = 0f)

    /** Plan z uśrednionych kanałów [chan] (R, G, B w skali 0..255) obrazu zmniejszonego do [low]. */
    fun plan(chan: Array<FloatArray>, low: Lowres, amount: Float): Plan {
        val airlight = airlight(chan, low)
        val t = transmission(chan, airlight, low, amount.coerceAtMost(1f))
        val haze = protectSky(chan, airlight, t, low, amount.coerceAtMost(1f))
        return Plan(low, airlight, t, haze = haze)
    }

    /** Dodaje do [sums] (przed, po, liczba) jasność próbki ([x], [y]) o kanałach [rgb] przed i po usunięciu mgły. */
    fun accumulateGain(plan: Plan, sums: DoubleArray, x: Int, y: Int, rgb: FloatArray) {
        val tt = max(T_MIN, plan.low.sample(plan.t, x, y))
        val a = plan.airlight
        sums[0] += (LUMA_R * rgb[0] + LUMA_G * rgb[1] + LUMA_B * rgb[2]).toDouble()
        sums[1] += (
            LUMA_R * restoreF(rgb[0], a[0], tt) + LUMA_G * restoreF(rgb[1], a[1], tt) +
                LUMA_B * restoreF(rgb[2], a[2], tt)
            ).toDouble()
        sums[2] += 1.0
    }

    /** Kompensacja jasności z sum [accumulateGain]: przywraca połowę utraconej średniej (do +25%). */
    fun gainOf(sums: DoubleArray): Float {
        val before = (sums[0] / maxOf(sums[2], 1.0)).toFloat()
        val after = (sums[1] / maxOf(sums[2], 1.0)).toFloat()
        return if (after < 1f) 1f else maxOf(1f, 1f + COMPENSATE * ((before / after).coerceIn(1f, MAX_GAIN) - 1f))
    }

    /** To samo co [apply] na pasie pikseli (skala 0..255, bez zaokrągleń); [xStep] > 1 dla podpróbkowanych wierszy. */
    fun restorePlanes(plan: Plan, planes: Planes, count: Int, span: PixelSpan, xStep: Int = 1) {
        var x = 0
        var row = span.firstRow
        for (i in 0 until count) {
            val tt = max(T_MIN, plan.low.sample(plan.t, span.firstCol + x * xStep, row))
            planes.r[i] = (restoreF(planes.r[i], plan.airlight[0], tt) * plan.gain).coerceAtMost(BYTE_MAX)
            planes.g[i] = (restoreF(planes.g[i], plan.airlight[1], tt) * plan.gain).coerceAtMost(BYTE_MAX)
            planes.b[i] = (restoreF(planes.b[i], plan.airlight[2], tt) * plan.gain).coerceAtMost(BYTE_MAX)
            if (++x == span.width) {
                x = 0
                row++
            }
        }
    }

    private fun restoreF(v: Float, a: Float, t: Float): Float = ((v - a) / t + a).coerceIn(0f, BYTE_MAX)

    /** [amount] 0..1 (0 = bez zmian). Modyfikuje [px] w miejscu. */
    fun apply(px: IntArray, width: Int, height: Int, amount: Float) {
        if (amount <= 0f) return
        val low = Lowres.forSize(width, height, TARGET)
        val chan = low.downRgb(px)
        val plan = plan(chan, low, amount)
        val airlight = plan.airlight
        val t = plan.t
        val before = meanLuma(px)
        Parallel.rows(height, ROWS) { y0, y1 ->
            for (y in y0 until y1) {
                for (x in 0 until width) {
                    val i = y * width + x
                    val tt = max(T_MIN, low.sample(t, x, y))
                    val c = px[i]
                    px[i] = (c and ALPHA_MASK) or
                        (restore(channel(c, 0), airlight[0], tt) shl RED_SHIFT) or
                        (restore(channel(c, 1), airlight[1], tt) shl GREEN_SHIFT) or
                        restore(channel(c, 2), airlight[2], tt)
                }
            }
        }
        compensate(px, before)
    }

    /**
     * Niebo i inne obszary prawie równe świetle atmosferycznemu mają ciemny kanał wysoki i wyglądałyby jak gęsta mgła
     * (przesadna korekta, szara plama, szum). Tam transmisja jest cofana ku 1. To samo dotyczy jasnych płaszczyzn bez
     * faktury (gładkie niebo dalej od słońca, ściana, śnieg): nie ma w nich detalu do odzyskania, a ciemny kanał nie
     * odróżnia ich od mgły. Rozstrzyga otoczenie: gdy przedmioty z fakturą obok płaszczyzny są zamglone, ona też jest,
     * i ochrona znika
     * (poza wyraźnie barwnymi). Zwraca to zamglenie otoczenia (0..1).
     */
    private fun protectSky(chan: Array<FloatArray>, a: FloatArray, t: FloatArray, low: Lowres, amount: Float): Float {
        val ratio = FloatArray(t.size) { min(chan[0][it] / a[0], min(chan[1][it] / a[1], chan[2][it] / a[2])) }
        val plane = brightPlanes(chan, a.max(), low)
        val haze = hazeBeside(plane, t, low) / (OMEGA * amount)
        val clear = 1f - smoothstep(HAZE_FROM, HAZE_TO, haze)
        for (i in t.indices) {
            val strongest = max(chan[0][i], max(chan[1][i], chan[2][i]))
            val weakest = min(chan[0][i], min(chan[1][i], chan[2][i]))
            // mgła jest szara, więc wyraźnie błękitne niebo nie jest zamglone nawet nad zamgloną ziemią
            val vivid = smoothstep(VIVID_FROM, VIVID_TO, 1f - weakest / max(1f, strongest))
            val w = max(smoothstep(SKY_FROM, SKY_TO, ratio[i]), plane[i] * max(clear, vivid))
            t[i] += (1f - t[i]) * w
        }
        return haze
    }

    /** Średnie 1 − t w miejscach z fakturą, z wagą bliskości jasnych płaszczyzn [plane]. */
    private fun hazeBeside(plane: FloatArray, t: FloatArray, low: Lowres): Float {
        val near = GuidedFilter.boxMean(plane, low.w, low.h, max(2, max(low.w, low.h) / NEAR_DIV))
        var sum = 0.0
        var weight = MIN_WEIGHT
        for (i in t.indices) {
            val w = near[i] * (1f - plane[i])
            sum += w * (1f - t[i])
            weight += w
        }
        return (sum / weight).toFloat()
    }

    /**
     * Waga jasnych płaszczyzn 0..1: bez faktury i jasne względem najsilniejszego kanału światła atmosferycznego
     * [air] (najsilniejszy, bo w błękitnym niebie pozostałe są ciemne), z krawędziami obrazu.
     */
    private fun brightPlanes(chan: Array<FloatArray>, air: Float, low: Lowres): FloatArray {
        val y = luma01(chan)
        val r = max(2, max(low.w, low.h) / FLAT_DIV)
        val mean = GuidedFilter.boxMean(y, low.w, low.h, r)
        val square = GuidedFilter.boxMean(FloatArray(y.size) { y[it] * y[it] }, low.w, low.h, r)
        val raw = FloatArray(y.size) {
            val deviation = sqrt(max(0f, square[it] - mean[it] * mean[it]))
            val bright = max(chan[0][it], max(chan[1][it], chan[2][it])) / air
            smoothstep(BRIGHT_FROM, BRIGHT_TO, bright) * (1f - smoothstep(FLAT_FULL, FLAT_NONE, deviation))
        }
        val smooth = GuidedFilter.filter(y, raw, low.w, low.h, guideRadius(low), EPS)
        return FloatArray(y.size) { smooth[it].coerceIn(0f, 1f) }
    }

    private fun luma01(chan: Array<FloatArray>) = FloatArray(chan[0].size) {
        (LUMA_R * chan[0][it] + LUMA_G * chan[1][it] + LUMA_B * chan[2][it]) / BYTE_MAX
    }

    private fun guideRadius(low: Lowres): Int = max(2, max(low.w, low.h) / GUIDE_DIV)

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val s = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return s * s * (SKY_MIX_A - SKY_MIX_B * s)
    }

    private fun meanLuma(px: IntArray): Float {
        val chunks = (px.size + SUM_CHUNK - 1) / SUM_CHUNK
        val partial = DoubleArray(chunks)
        Parallel.forEach(chunks) { c ->
            var sum = 0.0
            for (i in c * SUM_CHUNK until minOf(px.size, (c + 1) * SUM_CHUNK)) {
                val p = px[i]
                sum += LUMA_R * channel(p, 0) + LUMA_G * channel(p, 1) + LUMA_B * channel(p, 2)
            }
            partial[c] = sum
        }
        return (partial.sum() / px.size).toFloat()
    }

    /** Usuwanie mgły ciemni obraz; przywraca połowę utraconej średniej jasności (do +25%). */
    private fun compensate(px: IntArray, before: Float) {
        val after = meanLuma(px)
        if (after < 1f) return
        val gain = 1f + COMPENSATE * ((before / after).coerceIn(1f, MAX_GAIN) - 1f)
        if (gain <= 1f) return
        Parallel.range(px.size) { from, to ->
            for (i in from until to) {
                val c = px[i]
                px[i] = (c and ALPHA_MASK) or
                    (scale(channel(c, 0), gain) shl RED_SHIFT) or
                    (scale(channel(c, 1), gain) shl GREEN_SHIFT) or
                    scale(channel(c, 2), gain)
            }
        }
    }

    private fun scale(v: Float, g: Float): Int = (v * g + HALF).toInt().coerceIn(0, MASK)

    private fun channel(c: Int, k: Int): Float = ((c shr (RED_SHIFT - GREEN_SHIFT * k)) and MASK).toFloat()

    private fun restore(v: Float, a: Float, t: Float): Int = ((v - a) / t + a + HALF).toInt().coerceIn(0, MASK)

    /**
     * Światło atmosferyczne A: średni kolor pikseli z górnych 0,1% ciemnego kanału, nie ciemniejszy niż [A_MIN] i
     * prawie szary ([AIR_NEUTRAL]). Gdy trafi w czyste błękitne niebo albo zachód słońca, odejmowanie nasyconego A
     * barwiłoby resztę zdjęcia na kolor dopełniający (żółte cienie, niebieska ziemia).
     */
    private fun airlight(chan: Array<FloatArray>, low: Lowres): FloatArray {
        val n = low.w * low.h
        val dark = darkChannel(chan, low, FloatArray(CHANNELS) { BYTE_MAX })
        val take = max(1, (n * TOP_FRACTION).toInt())
        val order = brightest(dark, take)
        val mean = FloatArray(CHANNELS) { k -> order.map { chan[k][it] }.average().toFloat() }
        val floor = max(A_MIN, AIR_NEUTRAL * mean.max())
        return FloatArray(CHANNELS) { k -> max(floor, mean[k]) }
    }

    /** Indeksy [take] największych wartości [v] (remisy: mniejszy indeks pierwszy), bez sortowania wszystkich. */
    private fun brightest(v: FloatArray, take: Int): List<Int> {
        val threshold = v.sortedArray()[v.size - take]
        val picked = ArrayList<Int>(take)
        for (i in v.indices) if (v[i] > threshold) picked.add(i)
        var i = 0
        while (picked.size < take && i < v.size) {
            if (v[i] == threshold) picked.add(i)
            i++
        }
        return picked.sortedByDescending { v[it] }
    }

    /** Ciemny kanał: minimum po kanałach (znormalizowanych przez [a]) i po łatce (2r+1)². */
    private fun darkChannel(chan: Array<FloatArray>, low: Lowres, a: FloatArray): FloatArray {
        val n = low.w * low.h
        val perPixel = FloatArray(n) { min(chan[0][it] / a[0], min(chan[1][it] / a[1], chan[2][it] / a[2])) }
        return minFilter(perPixel, low.w, low.h, max(1, max(low.w, low.h) / PATCH_DIV))
    }

    private fun transmission(chan: Array<FloatArray>, a: FloatArray, low: Lowres, amount: Float): FloatArray {
        val dark = darkChannel(chan, low, a)
        val raw = FloatArray(dark.size) { 1f - OMEGA * amount * dark[it] }
        return GuidedFilter.filter(luma01(chan), raw, low.w, low.h, guideRadius(low), EPS)
    }

    private fun minFilter(src: FloatArray, w: Int, h: Int, r: Int): FloatArray {
        val tmp = FloatArray(src.size)
        for (y in 0 until h) {
            for (x in 0 until w) {
                var m = Float.MAX_VALUE
                for (k in max(0, x - r)..min(w - 1, x + r)) m = min(m, src[y * w + k])
                tmp[y * w + x] = m
            }
        }
        val out = FloatArray(src.size)
        for (y in 0 until h) {
            for (x in 0 until w) {
                var m = Float.MAX_VALUE
                for (k in max(0, y - r)..min(h - 1, y + r)) m = min(m, tmp[k * w + x])
                out[y * w + x] = m
            }
        }
        return out
    }
}
