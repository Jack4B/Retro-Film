package app.retrofilm.pipeline

import android.graphics.Bitmap
import app.retrofilm.core.engine.Lut
import kotlin.math.abs
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Ostry wycinek przy powiększeniu = ten sam fragment zapisanego zdjęcia (winieta, maski i ostrość z całego kadru). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DetailRendererTest {
    private val w = 900
    private val h = 700
    private val area = Tile(520, 380, 890, 690)

    private val photo: Bitmap = Bitmap.createBitmap(
        IntArray(w * h) { i ->
            val x = i % w
            val y = i / w
            val edge = if ((x / 30 + y / 30) % 2 == 0) 50 else 0
            (0xFF shl 24) or ((x * 190 / w + edge) shl 16) or ((y * 190 / h + edge / 2) shl 8) or (70 + (x xor y) % 9)
        },
        w,
        h,
        Bitmap.Config.ARGB_8888
    )

    private val lut: Lut = run {
        val n = 17
        Lut(
            n,
            ByteArray(n * n * n * 3) { i ->
                val idx = i / 3
                val v = intArrayOf(idx % n, idx / n % n, idx / n / n)[i % 3] / (n - 1f)
                (v.pow(if (i % 3 == 2) 1.3f else 0.8f) * 255).toInt().toByte()
            }
        )
    }

    private val look = Adjustments(
        exposure = 0.2f,
        shadows = 0.3f,
        dehaze = 0.3f,
        vignette = 0.8f,
        halation = 0.6f,
        sharpness = 0.6f,
        grain = 0.4f
    )

    private fun assertSameAsExport(adj: Adjustments) {
        val full = FloatExport.look(photo, lut, 0.8f, adj, OutputSpace.Srgb)
        val part = DetailRenderer().render(photo, lut, DetailRenderer.Look("f", 0.8f, adj), area)!!
        val aw = area.x1 - area.x0
        val ah = area.y1 - area.y0
        assertEquals(aw to ah, part.width to part.height)
        val p = IntArray(aw * ah).also { full.getPixels(it, 0, aw, area.x0, area.y0, aw, ah) }
        val q = IntArray(aw * ah).also { part.getPixels(it, 0, aw, 0, 0, aw, ah) }
        val max = p.indices.maxOf { i ->
            intArrayOf(0, 8, 16).maxOf { s -> abs((p[i] shr s and 0xFF) - (q[i] shr s and 0xFF)) }
        }
        assertTrue("max=$max", max <= 1)
    }

    @Test fun windowMatchesTheSameAreaOfTheExport() = assertSameAsExport(look)

    @Test fun masksAndClarityMatchToo() = assertSameAsExport(
        look.copy(
            clarity = 0.4f,
            masks = listOf(LocalMask(shape = MaskShape.Radial, centerX = 0.7f, centerY = 0.7f, exposure = 0.6f))
        )
    )

    @Test fun panningReusesTheAnalysis() {
        val r = DetailRenderer()
        val l = DetailRenderer.Look("f", 1f, look)
        r.render(photo, lut, l, area)
        r.render(photo, lut, l, Tile(0, 0, 300, 200))
        assertEquals(1, r.analysisRuns)
        r.render(photo, lut, l.copy(intensity = 0.5f), area)
        assertEquals(2, r.analysisRuns)
    }

    @Test fun staleRequestGivesNothing() {
        assertNull(DetailRenderer().render(photo, lut, DetailRenderer.Look("f", 1f, look), area) { false })
    }
}
