package app.retrofilm.ui

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import androidx.compose.ui.geometry.Size
import app.retrofilm.engine.AppGraph
import app.retrofilm.pipeline.Adjustments
import app.retrofilm.pipeline.FracRect
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Powiększenie: podgląd całości zostaje, a na niego trafia ostry wycinek widocznej części – z ramką i bez. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PreviewDetailTest {
    private fun state(w: Int = 2000, h: Int = 1500) =
        MainState(AppGraph(RuntimeEnvironment.getApplication()), Typeface.DEFAULT).also {
            it.setPhotoForTest(
                Bitmap.createBitmap(IntArray(w * h) { Color.rgb(90, 100, 110) }, w, h, Bitmap.Config.ARGB_8888)
            )
            it.adjustments = Adjustments(vignette = 0.5f, sharpness = 0.5f)
        }

    private fun MainState.zoomTo(scale: Float, x: Float = 0f, y: Float = 0f) = runBlocking {
        updateDetail(true)
        updateZoomViewport(scale, x, y, 400, 300)
        refreshPreview()
    }

    @Test fun zoomAddsSharpPatchAndKeepsTheWholePreview() = runBlocking {
        val s = state()
        s.refreshPreview()
        val base = s.preview!!
        assertNull(s.detail.patch)
        s.zoomTo(3f)
        assertSame("całość bez ponownego liczenia", base, s.preview)
        val patch = s.detail.patch!!
        val density = patch.after.width / patch.area.width
        assertEquals("wycinek w rozdzielczości zdjęcia, nie podglądu", 2000f, density, 10f)
        assertEquals(patch.after.width, patch.before.width)
        assertTrue(patch.covers(FracRect(1 / 3f, 1 / 3f, 2 / 3f, 2 / 3f)))
    }

    @Test fun frameKeepsTheCompositeAndStillGetsDetail() = runBlocking {
        val s = state()
        s.frame = s.frame.copy(enabled = true, margin = 0.08f)
        s.refreshPreview()
        val framed = s.preview!!
        s.zoomTo(3f)
        assertSame(framed, s.preview)
        val patch = s.detail.patch!!
        assertTrue(patch.window.left > 0f && patch.window.right < 1f)
        // piksel zdjęcia tuż przy krawędzi okna: na płótnie z ramką jest tam zdjęcie, a pół marginesu dalej ramka
        val x = (patch.window.left * framed.width).toInt()
        assertTrue(framed.getPixel(x + 2, framed.height / 2) != Color.WHITE)
        assertEquals(Color.WHITE, framed.getPixel(x / 2, framed.height / 2))
    }

    @Test fun smallPanStaysInsideThePatchAndCostsNothing() {
        val s = state()
        s.zoomTo(3f)
        val epoch = s.detailEpoch
        s.updateZoomViewport(3f, 15f, 10f, 400, 300)
        assertEquals("ruch w zapasie wycinka", epoch, s.detailEpoch)
        s.updateZoomViewport(3f, 300f, 0f, 400, 300)
        assertTrue("dalej = nowy wycinek", s.detailEpoch > epoch)
        val old = s.detail.patch
        runBlocking { s.refreshPreview() }
        assertTrue(s.detail.patch !== old && s.detail.patch != null)
    }

    @Test fun editDropsTheStalePatchAndZoomOutReleasesIt() {
        val s = state()
        s.zoomTo(3f)
        val old = s.detail.patch!!
        s.adjustments = s.adjustments.copy(exposure = 0.4f)
        runBlocking { s.refreshPreview() }
        assertTrue(s.detail.patch !== old)
        assertSame(s.preview, s.detail.patch!!.base)
        s.updateDetail(false)
        assertNull(s.detail.patch)
    }

    @Test fun photoNoBiggerThanThePreviewNeedsNoPatch() {
        val s = state(1200, 900)
        s.zoomTo(3f)
        assertNotNull(s.preview)
        assertNull(s.detail.patch)
    }

    @Test fun patchLandsExactlyWhereThePhotoIs() {
        val b = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        val patch = DetailPatch(b, b, b, FracRect(0.25f, 0.5f, 0.75f, 1f), FracRect(0.1f, 0.1f, 0.9f, 0.9f))
        // płótno 1000×500 w polu 1000×1000: zajmuje y 250..750
        val after = patch.place(false, Dim(1000, 500), Size(1000f, 1000f))
        assertEquals(300f, after.left, 0.01f)
        assertEquals(700f, after.right, 0.01f)
        assertEquals(500f, after.top, 0.01f)
        assertEquals(700f, after.bottom, 0.01f)
        // „Przed” jest bez ramki: cały prostokąt płótna to zdjęcie
        val before = patch.place(true, Dim(1000, 500), Size(1000f, 1000f))
        assertEquals(250f, before.left, 0.01f)
        assertEquals(750f, before.bottom, 0.01f)
    }

    @Test fun unreadablePhotoInSeriesReturnsToThePreviousOne() = runBlocking {
        val app = RuntimeEnvironment.getApplication()
        val s = state()
        val uris = List(2) { Uri.parse("content://test/$it") }
        s.setSeriesForTest(uris)
        s.adjustments = Adjustments(exposure = 0.7f)
        shadowOf(app.contentResolver).registerInputStreamSupplier(uris[1]) { throw SecurityException("brak dostępu") }
        val photo = s.photo
        assertEquals(UiMessage.LoadFailed, s.select(app, 1))
        assertEquals("wraca numer", 0, s.index)
        assertSame(photo, s.photo)
        assertEquals("i ustawienia tego zdjęcia", 0.7f, s.adjustments.exposure, 0f)
        assertFalse(s.isIndividual(1))
        assertFalse(s.busy)
    }
}
