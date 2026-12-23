package app.retrofilm.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import app.retrofilm.core.ui.RetroFilmTheme
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Wspólny suwak edytora: zerowanie dwukrotnym dotknięciem, podgląd na żywo i zgłaszanie przeciągania. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class AdjustSliderTest {
    @get:Rule val compose = createComposeRule()

    private val focus = SliderFocus()
    private var value by mutableFloatStateOf(0.8f)

    private fun show(default: Float) = compose.setContent {
        RetroFilmTheme(dynamicColor = false) {
            CompositionLocalProvider(LocalSliderFocus provides focus) {
                AdjustSlider("Kontrast", value, { "%.2f".format(Locale.ROOT, it) }, default = default) { value = it }
            }
        }
    }

    @Test fun doubleTapOnTheNameRestoresTheDefault() {
        show(default = 0.25f)
        compose.onNodeWithText("Kontrast").performTouchInput { doubleClick() }
        compose.waitForIdle()
        assertEquals(0.25f, value, 0f)
        compose.onNodeWithText("0.25", substring = true).assertIsDisplayed()
    }

    @Test fun holdingTheSliderUpdatesThePhotoAndHidesTheSheetUntilRelease() {
        show(default = 0f)
        val slider = compose.onNodeWithContentDescription("Kontrast")
        slider.performTouchInput {
            down(center)
            repeat(2) { moveBy(Offset(-width / 8f, 0f)) }
        }
        compose.mainClock.advanceTimeBy(HOLD_MS)
        compose.runOnIdle {
            assertNotNull("przeciągany suwak jest zgłoszony", focus.text)
            assertNotEquals("wartość trafia do podglądu przed puszczeniem", 0.8f, value)
        }
        slider.performTouchInput { up() }
        compose.runOnIdle { assertNull(focus.text) }
    }

    private companion object {
        const val HOLD_MS = 600L
    }
}
