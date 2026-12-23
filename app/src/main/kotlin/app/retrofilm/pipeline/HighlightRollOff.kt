package app.retrofilm.pipeline

import kotlin.math.max
import kotlin.math.min

/**
 * Łagodne dojście mocnych świateł do bieli bez zmiany odcienia. Kolano na każdym kanale osobno ściska najsilniejszy
 * kanał bardziej niż środkowy, więc rozjaśniony zachód słońca zmieniał się z pomarańczowego w żółty. Tutaj krzywa
 * [curve] wyznacza nowy najsilniejszy i najsłabszy kanał, a środkowy zachowuje swoje położenie między nimi: kolor
 * przesuwa się po prostej do bieli w świetle liniowym (ta sama dominująca długość fali). Im mocniej światło
 * wykracza poza biel, tym więcej traci chromy (odbarwianie jak w „Khronos PBR Neutral”, 2024), jak na filmie.
 */
internal class HighlightRollOff(curve: (Float) -> Float) {
    private val soft = FloatArray(SIZE + 1) { curve(it / SCALE) }
    private val gamma = FloatArray(SCALE.toInt() + 1) { AdjustmentProcessor.linearToSrgb(it / SCALE) }

    /** Zamienia liniowe [rgb] na kodowanie gamma; false (bez zmian), gdy kolor nie sięga kolana. */
    fun apply(rgb: FloatArray): Boolean {
        val high = max(rgb[0], max(rgb[1], rgb[2]))
        if (high <= AdjustmentProcessor.KNEE) return false
        val low = min(rgb[0], min(rgb[1], rgb[2]))
        val top = softOf(high)
        val bottom = softOf(low)
        val k = if (high - low < MIN_SPREAD) 0f else (top - bottom) / (high - low)
        val fade = 1f - 1f / (DESATURATION * max(0f, high - top) + 1f)
        for (i in 0..2) {
            val v = if (k == 0f) top else bottom + (rgb[i] - low) * k
            rgb[i] = gamma[((v + (top - v) * fade).coerceIn(0f, 1f) * SCALE + HALF).toInt()]
        }
        return true
    }

    private fun softOf(v: Float): Float = soft[(v * SCALE + HALF).toInt().coerceIn(0, SIZE)]

    private companion object {
        const val SCALE = 4096f
        const val MAX_LINEAR = 4.5f
        const val SIZE = (MAX_LINEAR * SCALE).toInt()
        const val HALF = 0.5f
        const val MIN_SPREAD = 1e-4f
        const val DESATURATION = 0.15f
    }
}
