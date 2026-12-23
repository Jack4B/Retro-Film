package app.retrofilm.pipeline

import android.graphics.Bitmap
import app.retrofilm.core.engine.Lut

/**
 * Ostry wycinek podglądu przy powiększeniu, liczony tą samą ścieżką co zapis ([FloatExport]): analiza, winieta, maski,
 * halacja, promień wyostrzania i ziarno odnoszą się do całego zdjęcia, a przetwarzane są tylko kafle [Tile] widocznego
 * obszaru. Analiza zostaje w pamięci, dopóki nie zmieni się zdjęcie albo wygląd, więc przesunięcie liczy same kafle.
 * Wygląd wymagający kilku przebiegów (maski lokalne, wyrazistość) jest liczony raz w całości i potem tylko wycinany.
 */
internal class DetailRenderer {
    /** Wygląd zdjęcia; [film] identyfikuje LUT. */
    data class Look(
        val film: String,
        val intensity: Float,
        val adjustments: Adjustments,
        val faces: List<FaceBox> = emptyList()
    )

    private var source: Bitmap? = null
    private var look: Look? = null
    private var plans: StripPlans? = null
    private var whole: Bitmap? = null

    /** Ile razy liczona była analiza całego zdjęcia (do testów). */
    var analysisRuns = 0
        private set

    fun clear() {
        source = null
        look = null
        plans = null
        whole = null
    }

    /** Obszar [area] zdjęcia [work] (sRGB) po korektach, filmie [lut] i wykończeniu; `null`, gdy [active] zgasło. */
    fun render(work: Bitmap, lut: Lut?, look: Look, area: Tile, active: () -> Boolean = { true }): Bitmap? {
        if (source !== work || this.look != look) {
            clear()
            source = work
            this.look = look
        }
        val out = if (FloatExport.singlePass(look.adjustments)) {
            tiles(work, lut, look, area, active)
        } else {
            val full = whole ?: FloatExport.look(
                work,
                lut,
                look.intensity,
                look.adjustments,
                OutputSpace.Srgb,
                look.faces
            ).also { whole = it }
            Bitmap.createBitmap(full, area.x0, area.y0, area.x1 - area.x0, area.y1 - area.y0)
        }
        return out.takeIf { active() }
    }

    private fun tiles(work: Bitmap, lut: Lut?, look: Look, area: Tile, active: () -> Boolean): Bitmap {
        val first = look.adjustments.corrections()
        val finish = look.adjustments.finishing().takeUnless { it.isNeutral }
        val io = StripIo(
            stage = lut?.let { LutStage(it, look.intensity, wide = false) },
            finish = finish,
            active = active
        )
        val faces = if (finish == null) emptyList() else look.faces
        val analysis = plans ?: StripPipeline.plans(work, first, lut != null, faces, io).also {
            plans = it
            analysisRuns++
        }
        return StripPipeline.window(work, first, analysis, area, io)
    }
}
