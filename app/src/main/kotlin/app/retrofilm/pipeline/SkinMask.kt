package app.retrofilm.pipeline

import kotlin.math.max

/**
 * Skóra rozpoznana po barwie, bez wykrywacza twarzy: profil, tył głowy, ręce i dekolt, których
 * [app.retrofilm.ui.FaceFinder] nie widzi. Odcienie skóry (jasnej i ciemnej) leżą w wąskim skupisku chrominancji
 * CbCr prawie niezależnie od jasności (Chai i Ngan 1999). Takie same barwy mają piasek, drewno i zachód słońca,
 * dlatego liczy się tylko zwarta plama, a kadr niemal cały w tych barwach nie jest uznawany za skórę.
 */
internal object SkinMask {
    private const val CR = 0.713f
    private const val CB = 0.564f
    private const val LUMA_R = 0.299f
    private const val LUMA_G = 0.587f
    private const val LUMA_B = 0.114f
    private const val CR_FROM = 6f
    private const val CR_FULL = 14f
    private const val CR_LIMIT = 42f
    private const val CR_TO = 55f
    private const val RATIO_FROM = 0.55f
    private const val RATIO_FULL = 0.8f
    private const val RATIO_LIMIT = 2.2f
    private const val RATIO_TO = 3f
    private const val REGION_DIV = 40
    private const val REGION_FROM = 0.35f
    private const val REGION_FULL = 0.7f
    private const val MAX_SHARE = 0.6f
    private const val THREE = 3f

    /** Nadmiar czerwieni względem jasności (Cr − 128) dla kanałów 0..255. */
    fun redness(r: Float, g: Float, b: Float): Float = CR * (r - luma(r, g, b))

    /** Niedobór niebieskiego względem jasności (128 − Cb) dla kanałów 0..255. */
    fun yellowness(r: Float, g: Float, b: Float): Float = CB * (luma(r, g, b) - b)

    /** Mapa skóry 0..1 ze średnich [red] ([redness]) i [yellow] ([yellowness]); null = nie ma skóry do ochrony. */
    fun build(red: FloatArray, yellow: FloatArray, w: Int, h: Int): FloatArray? {
        val skin = FloatArray(red.size) { member(red[it], yellow[it]) }
        val region = GuidedFilter.boxMean(skin, w, h, max(1, max(w, h) / REGION_DIV))
        var sum = 0f
        for (i in skin.indices) {
            skin[i] *= smoothstep(REGION_FROM, REGION_FULL, region[i])
            sum += skin[i]
        }
        return skin.takeIf { sum > 0f && sum <= MAX_SHARE * skin.size }
    }

    private fun member(red: Float, yellow: Float): Float {
        if (red <= CR_FROM || yellow <= 0f) return 0f
        val ratio = red / yellow
        return smoothstep(CR_FROM, CR_FULL, red) * (1f - smoothstep(CR_LIMIT, CR_TO, red)) *
            smoothstep(RATIO_FROM, RATIO_FULL, ratio) * (1f - smoothstep(RATIO_LIMIT, RATIO_TO, ratio))
    }

    private fun luma(r: Float, g: Float, b: Float) = LUMA_R * r + LUMA_G * g + LUMA_B * b

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (THREE - 2f * t)
    }
}
