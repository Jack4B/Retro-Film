package app.retrofilm.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.retrofilm.R
import app.retrofilm.pipeline.AutoScene
import app.retrofilm.pipeline.PhoneCurve
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private val SidePad = 16.dp
private val Gap = 8.dp
private val MinTouch = 48.dp
private val ButtonPad = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
private const val PERCENT = 100f

/**
 * „Auto” (światło i kolor z analizy zdjęcia) i „Przygotuj pod film” obok siebie; po użyciu ten sam przycisk cofa
 * zmianę. Pod nimi siła zdjęcia krzywej telefonu, tylko gdy „Przygotuj pod film” jest włączone.
 */
@Composable
internal fun AutoRow(state: MainState) {
    val scope = rememberCoroutineScope()
    val scene = stringResource(
        when (state.autoScene) {
            AutoScene.Portrait -> R.string.scene_portrait
            AutoScene.Landscape -> R.string.scene_landscape
            AutoScene.Dominant -> R.string.scene_dominant
            AutoScene.General -> R.string.scene_general
        }
    )
    Row(
        Modifier.padding(horizontal = SidePad).fillMaxWidth().height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(Gap)
    ) {
        val button = Modifier.weight(1f).fillMaxHeight()
        if (state.canUndoAuto) {
            val cd = stringResource(R.string.adjust_auto_undo_cd, scene)
            ToggleButton(stringResource(R.string.adjust_auto_undo, scene), cd, button) {
                scope.launch { state.toggleAuto() }
            }
        } else {
            ToggleButton(stringResource(R.string.adjust_auto), stringResource(R.string.adjust_auto_cd), button) {
                scope.launch { state.toggleAuto() }
            }
        }
        val prep = if (state.canUndoPrep) R.string.adjust_prep_undo else R.string.adjust_prep
        val prepCd = if (state.canUndoPrep) R.string.adjust_prep_undo_cd else R.string.adjust_prep_cd
        ToggleButton(stringResource(prep), stringResource(prepCd), button) { scope.launch { state.togglePrep() } }
    }
    if (state.canAdjustPrepInversion) {
        AdjustSlider(
            stringResource(R.string.adjust_prep_inversion),
            state.prepInversion,
            { "%d%%".format(Locale.forLanguageTag("pl"), (it * PERCENT).roundToInt()) },
            range = 0f..1f,
            default = PhoneCurve.DEFAULT_STRENGTH
        ) { scope.launch { state.updatePrepInversion(it) } }
    }
}

@Composable
private fun ToggleButton(text: String, description: String, modifier: Modifier, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        contentPadding = ButtonPad,
        modifier = modifier.heightIn(min = MinTouch).semantics { contentDescription = description }
    ) { Text(text, textAlign = TextAlign.Center, maxLines = 2) }
}
