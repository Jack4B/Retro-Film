package app.retrofilm.pipeline

import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/**
 * Odszumianie jasności metodą średnich nielokalnych (NLM: Buades, Coll, Morel 2005; szybka odmiana punktowa: Darbon
 * i in. 2008, Froment, IPOL 2014). Piksel jest średnią pikseli z okna (2·[SEARCH]+1)², ważoną podobieństwem ich
 * otoczeń ([PATCH_SIDE]×[PATCH_SIDE]): powtarzalna drobna tekstura (tkanina, włosy, liście) uśrednia się z podobną
 * teksturą, więc zostaje, a szum się znosi. Filtr prowadzony, którego używaliśmy wcześniej, widział tylko kontrast
 * okna i wygładzał teksturę o kontraście bliskim szumowi.
 *
 * Odległość otoczeń jest pomniejszona o 2σ² (tyle wnosi sam szum), a waga to exp(−d/h²) z h = k·σ; σ mierzy
 * [SharpenPlanner.noiseSigma]. Zmiana jasności jest dodawana do wszystkich kanałów, więc barwy się nie przesuwają.
 * Wynik zależy tylko od otoczenia o promieniu [Plan.margin], więc kafle z takim zapasem dają te same piksele.
 */
internal object LumaDenoise {
    private const val SEARCH = 4
    private const val PATCH = 2
    private const val PATCH_SIDE = 2 * PATCH + 1
    private const val PATCH_AREA = PATCH_SIDE * PATCH_SIDE
    private const val K_MIN = 0.4f
    private const val K_SPAN = 0.6f

    /** Od tej siły pełny wynik NLM; poniżej miesza się z oryginałem, więc suwak zaczyna od zera bez skoku. */
    private const val FULL_MIX_AT = 0.4f
    private const val MIN_SIGMA = 1f
    private const val LUT_STEPS = 64
    private const val LUT_RANGE = 8
    private const val STRIP_ROWS = 192
    private const val MASK = 0xFF
    private const val RED_SHIFT = 16
    private const val GREEN_SHIFT = 8
    private const val ALPHA_MASK = 0xFF000000.toInt()
    private const val HALF = 0.5f
    private const val MAX = 255f
    private const val LUMA_R = 0.299f
    private const val LUMA_G = 0.587f
    private const val LUMA_B = 0.114f

    private val weights = FloatArray(LUT_STEPS * LUT_RANGE) { exp(-(it + HALF) / LUT_STEPS) }

    /** Parametry z miary szumu całego obrazu [sigma] i siły [amount]; [margin] to zapas pikseli wokół kafla. */
    class Plan(sigma: Float, amount: Float) {
        private val h = max(MIN_SIGMA, sigma) * (K_MIN + K_SPAN * amount.coerceAtMost(1f))

        /** Udział samego szumu w sumie kwadratów różnic otoczeń. */
        val bias = 2f * max(MIN_SIGMA, sigma) * max(MIN_SIGMA, sigma) * PATCH_AREA
        val scale = LUT_STEPS / (h * h * PATCH_AREA)
        val mix = min(1f, amount / FULL_MIX_AT)
        val margin: Int get() = SEARCH + PATCH
    }

    /** Plan odszumiania dla szumu [sigma] (zmierzonego na całości); null przy zerowej sile. */
    fun plan(amount: Float, sigma: Float): Plan? = if (amount <= 0f) null else Plan(sigma, amount)

    /** [amount] 0..1 (0 = bez zmian). [sigma] < 0 = zmierz szum na obrazie. Modyfikuje [px] w miejscu. */
    @Suppress("LongParameterList") // sigma i stripRows tylko dla testów
    fun apply(px: IntArray, width: Int, height: Int, amount: Float, sigma: Float = -1f, stripRows: Int = STRIP_ROWS) {
        if (amount <= 0f) return
        val luma = SharpenPlanner.lumaOf(px)
        val plan = Plan(if (sigma >= 0f) sigma else SharpenPlanner.noiseSigma(luma, width, height), amount)
        Parallel.rows(height, stripRows) { y0, y1 ->
            val a = max(0, y0 - plan.margin)
            val b = min(height, y1 + plan.margin)
            val smooth = smooth(luma.copyOfRange(a * width, b * width), width, b - a, plan)
            for (i in y0 * width until y1 * width) px[i] = shifted(px[i], smooth[i - a * width] - luma[i])
        }
    }

    /** To samo co [apply] na pasie [count] pikseli (całe wiersze o szerokości [width]), skala 0..255. */
    fun applyPlanes(plan: Plan, planes: Planes, count: Int, width: Int) {
        val luma = FloatArray(count) { LUMA_R * planes.r[it] + LUMA_G * planes.g[it] + LUMA_B * planes.b[it] }
        val smooth = smooth(luma, width, count / width, plan)
        for (i in 0 until count) {
            val d = smooth[i] - luma[i]
            planes.r[i] = (planes.r[i] + d).coerceIn(0f, MAX)
            planes.g[i] = (planes.g[i] + d).coerceIn(0f, MAX)
            planes.b[i] = (planes.b[i] + d).coerceIn(0f, MAX)
        }
    }

    /** NLM jasności [w]×[h]; brzeg jest odbijany, więc okno zawsze ma komplet pikseli. */
    fun smooth(luma: FloatArray, w: Int, h: Int, plan: Plan): FloatArray {
        val m = plan.margin
        val sums = Sums(w + 2 * m, h + 2 * m)
        for (y in 0 until sums.h) {
            val row = mirror(y - m, h) * w
            for (x in 0 until sums.w) sums.src[y * sums.w + x] = luma[row + mirror(x - m, w)]
        }
        // wystarczy połowa przesunięć: odległość otoczeń p i q jest ta sama w obie strony
        for (dy in 0..SEARCH) {
            for (dx in -SEARCH..SEARCH) if (dy > 0 || dx > 0) sums.add(dx, dy, plan)
        }
        return FloatArray(w * h) {
            val i = (it / w + m) * sums.w + it % w + m
            luma[it] + plan.mix * (sums.mean(i) - luma[it])
        }
    }

    /** Ważone sumy pikseli podobnych do każdego piksela obrazu [src] ([w]×[h], z odbitym brzegiem). */
    private class Sums(val w: Int, val h: Int) {
        val src = FloatArray(w * h)
        private val value = FloatArray(w * h)
        private val weight = FloatArray(w * h)
        private val top = FloatArray(w * h)
        private val diff = FloatArray(w)

        /** Sumy kwadratów różnic w wierszach otoczenia dla ostatnich [PATCH_SIDE] wierszy. */
        private val lines = Array(PATCH_SIDE) { FloatArray(w) }

        /** Średnia z wagą własną piksela równą największej wadze sąsiada (Buades i in.). */
        fun mean(i: Int): Float = if (top[i] <= 0f) src[i] else (value[i] + top[i] * src[i]) / (weight[i] + top[i])

        /** Dokłada parę (piksel, piksel przesunięty o [dx], [dy]) dla całego obrazu, w obie strony. */
        fun add(dx: Int, dy: Int, plan: Plan) {
            val from = max(0, -dx) + PATCH
            val to = min(w, w - dx) - PATCH
            for (y in 0 until h - dy) {
                val a = y * w
                val b = (y + dy) * w + dx
                for (x in from - PATCH until to + PATCH) {
                    val d = src[a + x] - src[b + x]
                    diff[x] = d * d
                }
                val line = lines[y % PATCH_SIDE]
                // sumy liczone wprost, nie krocząco: bez narastania błędu kafle dają identyczny wynik
                for (x in from until to) line[x] = diff[x - 2] + diff[x - 1] + diff[x] + diff[x + 1] + diff[x + 2]
                if (y >= PATCH_SIDE - 1) addLine((y - PATCH) * w, dy * w + dx, from, to, y, plan)
            }
        }

        @Suppress("LongParameterList") // gorąca pętla: położenie wiersza i zakres kolumn
        private fun addLine(row: Int, shift: Int, from: Int, to: Int, last: Int, plan: Plan) {
            val l0 = lines[(last + 1) % PATCH_SIDE]
            val l1 = lines[(last + 2) % PATCH_SIDE]
            val l2 = lines[(last + PATCH + 1) % PATCH_SIDE]
            val l3 = lines[(last + PATCH_SIDE - 1) % PATCH_SIDE]
            val l4 = lines[last % PATCH_SIDE]
            for (x in from until to) {
                val u = (l0[x] + l1[x] + l2[x] + l3[x] + l4[x] - plan.bias) * plan.scale
                if (u >= weights.size) continue
                val k = weights[max(0, u.toInt())]
                val i = row + x
                val j = i + shift
                value[i] += k * src[j]
                value[j] += k * src[i]
                weight[i] += k
                weight[j] += k
                if (k > top[i]) top[i] = k
                if (k > top[j]) top[j] = k
            }
        }
    }

    private fun mirror(i: Int, n: Int): Int {
        val k = if (i < 0) -i else i
        return (if (k >= n) 2 * n - 2 - k else k).coerceIn(0, n - 1)
    }

    private fun shifted(c: Int, d: Float): Int {
        fun ch(v: Int) = (v + d + HALF).toInt().coerceIn(0, MASK)
        return (c and ALPHA_MASK) or (ch((c shr RED_SHIFT) and MASK) shl RED_SHIFT) or
            (ch((c shr GREEN_SHIFT) and MASK) shl GREEN_SHIFT) or ch(c and MASK)
    }
}
