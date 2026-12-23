package app.retrofilm.ui

import app.retrofilm.pipeline.Adjustments
import app.retrofilm.pipeline.HslAdjust
import app.retrofilm.pipeline.LocalMask
import app.retrofilm.pipeline.ToneCurve
import app.retrofilm.pipeline.ToneCurves
import org.junit.Assert.assertEquals
import org.junit.Test

/** Kropka przy nazwie grupy: każda zmiana suwaka zapala dokładnie jedną grupę. */
class GroupChangedTest {
    private fun changed(a: Adjustments): List<String> = AdjustGroup.entries.filter { it.changed(a) }.map { it.name } +
        FinishGroup.entries.filter { it.changed(a) }.map { it.name }

    @Test fun nothingIsMarkedOnAnUntouchedPhoto() {
        assertEquals(emptyList<String>(), changed(Adjustments.None))
        assertEquals("sam wybór filmu", emptyList<String>(), changed(Adjustments(grainStockId = "a/b")))
    }

    @Test fun eachSettingMarksItsOwnGroup() {
        val v = 0.3f
        val cases = mapOf(
            "Light" to listOf(
                Adjustments(exposure = v),
                Adjustments(contrast = v),
                Adjustments(highlights = v),
                Adjustments(shadows = v),
                Adjustments(whites = v),
                Adjustments(blacks = v),
                Adjustments(texture = v),
                Adjustments(toneInversion = v)
            ),
            "Color" to listOf(
                Adjustments(saturation = v),
                Adjustments(temperature = v),
                Adjustments(tint = v),
                Adjustments(whiteDx = v)
            ),
            "Hsl" to listOf(Adjustments(hsl = HslAdjust().with(0, HslAdjust.HUE, v))),
            "Detail" to listOf(
                Adjustments(clarity = v),
                Adjustments(dehaze = v),
                Adjustments(denoise = v),
                Adjustments(lumaDenoise = v),
                Adjustments(chromaEdges = v)
            ),
            "Masks" to listOf(Adjustments(masks = listOf(LocalMask()))),
            "Film" to listOf(
                Adjustments(fade = v),
                Adjustments(grain = v),
                Adjustments(grainSize = v),
                Adjustments(vignette = v),
                Adjustments(halation = v)
            ),
            "Sharpen" to listOf(
                Adjustments(sharpness = v),
                Adjustments(sharpRadius = 2f),
                Adjustments(sharpMasking = v),
                Adjustments(sharpSmart = false)
            ),
            "Toning" to listOf(Adjustments(shadowAmount = v), Adjustments(toneBalance = v)),
            "Curves" to listOf(Adjustments(curves = ToneCurves(master = ToneCurve().with(0.5f, 0.6f))))
        )
        for ((group, list) in cases) for (a in list) assertEquals("$a", listOf(group), changed(a))
    }
}
