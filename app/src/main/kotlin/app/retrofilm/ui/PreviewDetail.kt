package app.retrofilm.ui

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.withTransform
import app.retrofilm.pipeline.DetailRenderer
import app.retrofilm.pipeline.FracRect
import app.retrofilm.pipeline.Geometry
import app.retrofilm.pipeline.Tile

/** Widok pinch-zoom przekazywany z EditorScreen: skala i przesunięcie zdjęcia w polu [viewW]×[viewH]. */
data class ZoomViewport(val scale: Float, val offsetX: Float, val offsetY: Float, val viewW: Int, val viewH: Int)

/**
 * Ostry wycinek zdjęcia do nałożenia na zwykły podgląd: [area] to jego miejsce na zdjęciu, [window] to miejsce
 * zdjęcia na płótnie z ramką (ułamki). [before] = ten sam wycinek oryginału. Pasuje tylko do podglądu [base], z którym
 * był liczony.
 */
class DetailPatch(val base: Bitmap, val after: Bitmap, val before: Bitmap, val area: FracRect, val window: FracRect) {
    /** Położenie wycinka w polu [view], w którym płótno [canvas] jest dopasowane i wyśrodkowane (ContentScale.Fit). */
    internal fun place(showBefore: Boolean, canvas: Dim, view: Size): Rect {
        val on = if (showBefore) FracRect.Full else window // „Przed” to samo zdjęcie, bez ramki
        val fit = minOf(view.width / canvas.w, view.height / canvas.h)
        val w = canvas.w * fit
        val h = canvas.h * fit
        fun x(part: Float) = (view.width - w) / 2f + (on.left + part * on.width) * w
        fun y(part: Float) = (view.height - h) / 2f + (on.top + part * on.height) * h
        return Rect(x(area.left), y(area.top), x(area.right), y(area.bottom))
    }

    fun covers(part: FracRect): Boolean = part.left >= area.left - EPS && part.top >= area.top - EPS &&
        part.right <= area.right + EPS && part.bottom <= area.bottom + EPS

    private companion object {
        const val EPS = 0.002f
    }
}

/** Stan ostrego wycinka przy powiększeniu: widok, bieżący [patch] i źródło w pełnej rozdzielczości podglądu. */
internal class PreviewDetail {
    var patch by mutableStateOf<DetailPatch?>(null)
        private set

    /** Rośnie, gdy trzeba policzyć nowy wycinek (MainScreen odświeża wtedy podgląd). */
    var epoch by mutableIntStateOf(0)
        private set

    val renderer = DetailRenderer()
    private var viewport: ZoomViewport? = null
    private var source: Triple<Bitmap, Geometry, Bitmap>? = null

    /** Nowe powiększenie lub przesunięcie; ruch w granicach wycinka nic nie liczy. */
    @Suppress("ReturnCount") // kolejne powody, by nie liczyć
    fun view(next: ZoomViewport) {
        if (next == viewport) return
        viewport = next
        val shown = patch ?: return requestRefresh()
        val canvas = Dim(shown.base.width, shown.base.height)
        val visible = ZoomMath.visiblePart(canvas, next, shown.window, margin = 0f) ?: return
        if (!shown.covers(visible)) requestRefresh()
    }

    fun requestRefresh() {
        epoch++
    }

    /** Piksele zdjęcia [photo] do policzenia; `null`, gdy nic nie widać albo bieżący wycinek wystarcza. */
    @Suppress("ReturnCount") // jak wyżej
    fun wanted(base: Bitmap, window: FracRect, photo: Dim): Tile? {
        val vp = viewport ?: return null
        val canvas = Dim(base.width, base.height)
        val visible = ZoomMath.visiblePart(canvas, vp, window, margin = 0f) ?: return null
        if (patch?.takeIf { it.base === base }?.covers(visible) == true) return null
        return ZoomMath.visiblePart(canvas, vp, window, PAN_MARGIN)?.let { ZoomMath.pixels(it, photo) }
    }

    /** Zdjęcie po kadrowaniu w rozdzielczości wczytania, liczone raz na zdjęcie i kadr. */
    fun source(photo: Bitmap, geometry: Geometry, make: () -> Bitmap): Bitmap =
        source?.takeIf { it.first === photo && it.second == geometry }?.third
            ?: make().also { source = Triple(photo, geometry, it) }

    fun show(next: DetailPatch) {
        patch = next
    }

    fun drop() {
        patch = null
    }

    /** Koniec powiększenia albo brak pamięci: zwalnia wycinek, źródło i analizę. */
    fun clear() {
        patch = null
        viewport = null
        source = null
        renderer.clear()
    }

    private companion object {
        /** Zapas wycinka z każdej strony: przesuwanie w jego granicach nie wymaga liczenia. */
        const val PAN_MARGIN = 0.15f
    }
}

/** Rysuje [patch] dokładnie w jego miejscu na podglądzie o wymiarach [canvas] (skaluje się razem z nim). */
internal fun Modifier.detailPatch(patch: DetailPatch?, showBefore: Boolean, canvas: Dim): Modifier =
    if (patch == null || canvas.isEmpty) {
        this
    } else {
        drawWithContent {
            drawContent()
            val image = (if (showBefore) patch.before else patch.after).asImageBitmap()
            val at = patch.place(showBefore, canvas, size)
            withTransform({
                translate(at.left, at.top)
                scale(at.width / image.width, at.height / image.height, Offset.Zero)
            }) { drawImage(image) }
        }
    }
