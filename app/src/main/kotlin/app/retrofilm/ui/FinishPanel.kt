package app.retrofilm.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.retrofilm.R
import app.retrofilm.pipeline.Adjustments
import java.util.Locale
import kotlin.math.roundToInt

private val MinTouch = 48.dp
private val SidePad = 16.dp
private val Gap = 4.dp
private const val PERCENT = 100
private const val RANGE = 1f

/** Grupy wykończenia; [changed] mówi, czy grupa ma niedomyślne ustawienia (kropka przy nazwie). */
internal enum class FinishGroup(val label: Int, val changed: (Adjustments) -> Boolean) {
    Film(R.string.adjust_group_film, { a ->
        listOf(a.fade, a.grain, a.vignette, a.halation).any { it != 0f } ||
            a.grainSize != Adjustments.DEFAULT_GRAIN_SIZE
    }),
    Sharpen(R.string.sharpen_title, { a ->
        a.sharpenParams != Adjustments.None.sharpenParams || !a.sharpSmart || a.sharpMaskPreview
    }),
    Toning(R.string.adjust_group_toning, { a ->
        listOf(a.shadowHue, a.shadowAmount, a.highlightHue, a.highlightAmount, a.toneBalance).any { it != 0f }
    }),
    Curves(R.string.adjust_group_curves, { !it.curves.isNeutral })
}

/**
 * Zakładka Wykończenie (po filmie, D15): klisza (blaknięcie, ziarno, winieta), wyostrzanie, tonowanie i krzywe.
 * Te ustawienia działają na obraz już z filmem, więc nie wpływają na korekty ani na wybór filmu.
 */
@Composable
fun FinishPanel(state: MainState) {
    var group by rememberSaveable { mutableStateOf(FinishGroup.Film) }
    Column(Modifier.padding(vertical = Gap), verticalArrangement = Arrangement.spacedBy(Gap)) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = SidePad),
            horizontalArrangement = Arrangement.spacedBy(Gap)
        ) {
            items(FinishGroup.entries, key = { it.name }) { g ->
                GroupChip(g.label, selected = g == group, changed = g.changed(state.adjustments)) { group = g }
            }
        }
        when (group) {
            FinishGroup.Film -> KlisaSliders(state)
            FinishGroup.Sharpen -> SharpenControls(state)
            FinishGroup.Toning -> ToningSliders(state)
            FinishGroup.Curves -> CurveControls(state)
        }
        OutlinedButton(
            onClick = { state.adjustments = state.adjustments.corrections() },
            enabled = !state.adjustments.finishing().isNeutral,
            modifier = Modifier.padding(horizontal = SidePad).heightIn(min = MinTouch)
        ) { Text(stringResource(R.string.finish_reset)) }
    }
}

@Composable
private fun KlisaSliders(state: MainState) {
    val a = state.adjustments
    AdjustSlider(stringResource(R.string.adjust_fade), a.fade, { plainPercent(it) }, range = 0f..RANGE) {
        state.adjustments = a.copy(fade = it)
    }
    AdjustSlider(stringResource(R.string.adjust_grain), a.grain, { plainPercent(it) }, range = 0f..RANGE) {
        state.adjustments = a.copy(grain = it)
    }
    AdjustSlider(
        stringResource(R.string.adjust_grain_size),
        a.grainSize,
        { plainPercent(it) },
        range = 0f..RANGE,
        default = Adjustments.DEFAULT_GRAIN_SIZE
    ) { state.adjustments = a.copy(grainSize = it) }
    AdjustSlider(stringResource(R.string.adjust_vignette), a.vignette, { plainPercent(it) }, range = 0f..RANGE) {
        state.adjustments = a.copy(vignette = it)
    }
    AdjustSlider(stringResource(R.string.adjust_halation), a.halation, { plainPercent(it) }, range = 0f..RANGE) {
        state.adjustments = a.copy(halation = it)
    }
}

private fun plainPercent(v: Float): String = "%d%%".format(Locale.forLanguageTag("pl"), (v * PERCENT).roundToInt())
