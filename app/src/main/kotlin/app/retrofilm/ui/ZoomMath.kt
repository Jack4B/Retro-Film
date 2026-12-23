package app.retrofilm.ui

import app.retrofilm.pipeline.FracRect
import app.retrofilm.pipeline.Tile
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Wymiary w pikselach. */
internal data class Dim(val w: Int, val h: Int) {
    val isEmpty: Boolean get() = w <= 0 || h <= 0
}

/** Prostokąt w pikselach zdjęcia (lewo/góra włącznie, prawo/dół wyłącznie). */
internal data class PhotoRect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
}

/**
 * Skala podglądu względem rozmiaru zapisywanego zdjęcia i geometria widocznego wycinka przy pinch-zoom
 * (ostry detal liczony tylko dla widocznej części, [PreviewDetail]).
 */
internal object ZoomMath {
    private const val PERCENT = 100f
    private const val MEGA = 1_000_000f

    fun percent(box: Dim, shown: Dim, exportLong: Int, zoom: Float): Int {
        if (box.isEmpty || shown.isEmpty || exportLong <= 0) return 0
        val fit = min(box.w.toFloat() / shown.w, box.h.toFloat() / shown.h)
        return (fit * max(shown.w, shown.h) / exportLong * zoom * PERCENT).roundToInt()
    }

    fun exportSize(shownW: Int, shownH: Int, exportLong: Int): Pair<Int, Int> {
        val long = max(shownW, shownH).coerceAtLeast(1)
        return (shownW.toFloat() * exportLong / long).roundToInt() to
            (shownH.toFloat() * exportLong / long).roundToInt()
    }

    fun megapixels(w: Int, h: Int): Float = w.toFloat() * h / MEGA

    /**
     * Widoczny fragment zdjęcia przy ContentScale.Fit + graphicsLayer(scale, offset wokół środka widoku).
     * [margin] rozszerza wycinek (zapas na pan bez natychmiastowego przerysowania).
     */
    @Suppress("LongParameterList", "ComplexCondition", "ReturnCount")
    fun visiblePhotoRect(
        photoW: Int,
        photoH: Int,
        viewW: Int,
        viewH: Int,
        scale: Float,
        offsetX: Float,
        offsetY: Float,
        margin: Float = 0.35f
    ): PhotoRect {
        if (photoW <= 0 || photoH <= 0 || viewW <= 0 || viewH <= 0) {
            return PhotoRect(0, 0, photoW.coerceAtLeast(0), photoH.coerceAtLeast(0))
        }
        val fit = min(viewW.toFloat() / photoW, viewH.toFloat() / photoH)
        val z = scale.coerceAtLeast(1f)
        // środek widoku w układzie przed zoomem → współrzędne zdjęcia
        val cx = viewW / 2f
        val cy = viewH / 2f
        fun viewToPhoto(vx: Float, vy: Float): Pair<Float, Float> {
            // odwrotność: translation potem scale wokół środka
            val lx = (vx - cx - offsetX) / z + cx
            val ly = (vy - cy - offsetY) / z + cy
            val px = (lx - (viewW - photoW * fit) / 2f) / fit
            val py = (ly - (viewH - photoH * fit) / 2f) / fit
            return px to py
        }
        val corners = listOf(
            viewToPhoto(0f, 0f),
            viewToPhoto(viewW.toFloat(), 0f),
            viewToPhoto(0f, viewH.toFloat()),
            viewToPhoto(viewW.toFloat(), viewH.toFloat())
        )
        var left = corners.minOf { it.first }
        var top = corners.minOf { it.second }
        var right = corners.maxOf { it.first }
        var bottom = corners.maxOf { it.second }
        val mw = (right - left) * margin
        val mh = (bottom - top) * margin
        left -= mw
        right += mw
        top -= mh
        bottom += mh
        return PhotoRect(
            left.roundToInt().coerceIn(0, photoW),
            top.roundToInt().coerceIn(0, photoH),
            right.roundToInt().coerceIn(0, photoW),
            bottom.roundToInt().coerceIn(0, photoH)
        )
    }

    /**
     * Część zdjęcia (ułamki 0..1) widoczna przy widoku [vp], gdy na ekranie jest płótno [canvas], a zdjęcie zajmuje na
     * nim okno [window]; `null`, gdy widać samą ramkę. [margin] jak w [visiblePhotoRect].
     */
    fun visiblePart(canvas: Dim, vp: ZoomViewport, window: FracRect, margin: Float): FracRect? {
        if (canvas.isEmpty || window.width <= 0f || window.height <= 0f) return null
        val r = visiblePhotoRect(
            canvas.w,
            canvas.h,
            vp.viewW,
            vp.viewH,
            vp.scale,
            vp.offsetX,
            vp.offsetY,
            margin
        )
        fun x(px: Int) = ((px.toFloat() / canvas.w - window.left) / window.width).coerceIn(0f, 1f)
        fun y(px: Int) = ((px.toFloat() / canvas.h - window.top) / window.height).coerceIn(0f, 1f)
        return FracRect(x(r.left), y(r.top), x(r.right), y(r.bottom)).takeIf { it.width > 0f && it.height > 0f }
    }

    /** Piksele obrazu [size] pokrywające ułamek [part] (zaokrąglone na zewnątrz). */
    fun pixels(part: FracRect, size: Dim): Tile = Tile(
        floor(part.left * size.w).toInt().coerceIn(0, size.w - 1),
        floor(part.top * size.h).toInt().coerceIn(0, size.h - 1),
        ceil(part.right * size.w).toInt().coerceIn(1, size.w),
        ceil(part.bottom * size.h).toInt().coerceIn(1, size.h)
    )
}
