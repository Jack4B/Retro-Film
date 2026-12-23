package app.retrofilm.ui

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.retrofilm.R
import kotlinx.coroutines.delay

private val MinTouch = 48.dp
private val SidePad = 16.dp

/** Tyle trwa przytrzymanie suwaka, zanim szuflada zniknie (krótkie dotknięcie jej nie chowa). */
private const val FOCUS_DELAY_MS = 150L

/** Podgląd odświeża się w trakcie przeciągania, gdy palec zatrzyma się na tyle. */
private const val LIVE_PAUSE_MS = 120L

/** Suwak właśnie przeciągany („Ekspozycja +0,3 EV”) albo `null`; na ten czas szuflada ustępuje miejsca zdjęciu. */
class SliderFocus {
    var text by mutableStateOf<String?>(null)
        internal set
}

internal val LocalSliderFocus = staticCompositionLocalOf { SliderFocus() }

/**
 * Suwak korekty: [display] pokazuje wartość po polsku, [onCommit] woła się po puszczeniu i przy zatrzymaniu palca.
 * Zakres symetryczny (±) wypełnia się od środka. Dwukrotne dotknięcie nazwy (dla TalkBack akcja „Przywróć wartość
 * domyślną”) ustawia [default].
 */
@Suppress("LongParameterList") // wspólny suwak całego edytora; opcje mają wartości domyślne
@Composable
internal fun AdjustSlider(
    label: String,
    value: Float,
    display: (Float) -> String,
    range: ClosedFloatingPointRange<Float> = -1f..1f,
    default: Float = 0f,
    enabled: Boolean = true,
    onCommit: (Float) -> Unit
) {
    var drag by remember { mutableFloatStateOf(value) }
    var dragging by remember { mutableStateOf(false) }
    var synced by remember { mutableFloatStateOf(value) }
    // w trakcie przeciągania prowadzi palec, nie wartość zapisana przez podgląd na żywo
    if (!dragging && synced != value) {
        synced = value
        drag = value
    }
    val shown = display(drag)
    val commit by rememberUpdatedState(onCommit)
    DragEffects(dragging, drag, "$label  $shown") { commit(it) }
    val reset = {
        drag = default
        commit(default)
    }
    Column(Modifier.padding(horizontal = SidePad)) {
        Row(
            Modifier.fillMaxWidth().pointerInput(enabled, default) {
                if (enabled) detectTapGestures(onDoubleTap = { reset() })
            },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, modifier = Modifier.weight(1f))
            Text(shown, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        }
        val resetLabel = stringResource(R.string.slider_reset)
        SliderBar(
            drag,
            range,
            enabled,
            onChange = {
                dragging = true
                drag = it
            },
            onFinished = {
                dragging = false
                commit(drag)
            },
            modifier = Modifier.heightIn(min = MinTouch).semantics {
                contentDescription = label
                stateDescription = shown
                if (enabled) {
                    customActions = listOf(
                        CustomAccessibilityAction(resetLabel) {
                            reset()
                            true
                        }
                    )
                }
            }
        )
    }
}

/** W trakcie przeciągania: zgłasza suwak do [LocalSliderFocus] i odświeża podgląd, gdy palec się zatrzyma. */
@Composable
private fun DragEffects(dragging: Boolean, value: Float, text: String, commit: (Float) -> Unit) {
    val label by rememberUpdatedState(text)
    val focus = LocalSliderFocus.current
    LaunchedEffect(dragging) {
        if (!dragging) return@LaunchedEffect
        delay(FOCUS_DELAY_MS)
        try {
            snapshotFlow { label }.collect { focus.text = it }
        } finally {
            focus.text = null
        }
    }
    LaunchedEffect(dragging, value) {
        if (!dragging) return@LaunchedEffect
        delay(LIVE_PAUSE_MS)
        commit(value)
    }
}

/** Suwak Material: zakres symetryczny wypełnia się od środka, pozostałe od początku. */
@Suppress("LongParameterList") // przekazuje parametry suwaka Material
@Composable
private fun SliderBar(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    enabled: Boolean,
    onChange: (Float) -> Unit,
    onFinished: () -> Unit,
    modifier: Modifier
) {
    val slider = remember(range) { SliderState(value, 0, range) }
    slider.value = value
    Slider(
        state = slider,
        onValueChange = onChange,
        onValueChangeFinished = onFinished,
        enabled = enabled,
        modifier = modifier,
        track = {
            if (range.start == -range.endInclusive) {
                SliderDefaults.CenteredTrack(it, enabled = enabled)
            } else {
                SliderDefaults.Track(it, enabled = enabled)
            }
        }
    )
}
