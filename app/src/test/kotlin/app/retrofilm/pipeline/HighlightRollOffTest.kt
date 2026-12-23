package app.retrofilm.pipeline

import kotlin.math.abs
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Rozjaśnione mocne kolory (zachód słońca) dochodzą do bieli po stałym odcieniu. */
class HighlightRollOffTest {
    private val orange = floatArrayOf(250f, 150f, 70f)

    private fun process(rgb: FloatArray, adj: Adjustments): FloatArray {
        val p = Planes.of(1)
        p.r[0] = rgb[0]
        p.g[0] = rgb[1]
        p.b[0] = rgb[2]
        AdjustmentProcessor(adj).processPlanes(p, 1, PixelSpan(1), null)
        return floatArrayOf(p.r[0], p.g[0], p.b[0])
    }

    /** Położenie środkowego kanału między skrajnymi w świetle liniowym (stałe = ta sama dominująca długość fali). */
    private fun hue(c: FloatArray): Float {
        val l = FloatArray(3) { AdjustmentProcessor.srgbToLinear(c[it] / 255f) }
        return (l[1] - l[2]) / (l[0] - l[2])
    }

    private fun chroma(c: FloatArray): Float {
        val ok = OkLab().also { it.fromRgb(FloatArray(3) { k -> c[k] / 255f }) }
        return hypot(ok.lab[1], ok.lab[2])
    }

    @Test fun brightenedOrangeKeepsItsHue() {
        val from = hue(orange)
        for (ev in listOf(0.3f, 0.7f, 1f, 1.5f)) {
            assertEquals("odcień przy +$ev EV", from, hue(process(orange, Adjustments(exposure = ev))), 0.02f)
        }
    }

    @Test fun strongerLightFadesTowardsWhiteMonotonically() {
        val steps = listOf(0.5f, 1f, 1.5f, 2f).map { process(orange, Adjustments(exposure = it)) }
        for ((a, b) in steps.zipWithNext()) {
            assertTrue("chroma maleje", chroma(b) < chroma(a))
            assertTrue("żaden kanał nie ciemnieje", (0..2).all { b[it] >= a[it] - 0.5f })
        }
    }

    @Test fun noStepAtTheKnee() {
        val adj = Adjustments(exposure = 1f)
        var last = process(floatArrayOf(150f, 100f, 60f), adj)
        for (i in 1..200) {
            val k = 1f + i / 300f
            val now = process(floatArrayOf(150f * k, 100f * k, 60f * k), adj)
            for (c in 0..2) assertTrue("skok w kanale $c przy ×$k", abs(now[c] - last[c]) < 2.5f)
            last = now
        }
    }

    @Test fun positiveHighlightsDoNotTurnOrangeIntoYellow() {
        val light = floatArrayOf(252f, 190f, 120f)
        fun hueDeg(c: FloatArray): Float {
            val ok = OkLab().also { it.fromRgb(FloatArray(3) { k -> c[k] / 255f }) }
            return OkLab.hueDegrees(ok.lab[1], ok.lab[2])
        }
        for (amount in listOf(0.25f, 0.5f, 1f)) {
            val out = process(light, Adjustments(highlights = amount))
            assertEquals("odcień po światłach +$amount", hueDeg(light), hueDeg(out), 4f)
            assertTrue("światła +$amount nie bielą zachodu: ${chroma(out)}", chroma(out) > 0.03f)
        }
    }
}
