package app.retrofilm.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import app.retrofilm.core.ui.RetroFilmTheme
import app.retrofilm.engine.AppGraph
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Zrzuty Roborazzi nowego UI: pasek zakładek z ikonami, pasek serii, arkusz zapisu, szyna nawigacji (tablet). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-night-xxhdpi")
class RedesignScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private fun photo(): Bitmap {
        val b = Bitmap.createBitmap(600, 800, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.drawColor(Color.rgb(90, 120, 150))
        c.drawRect(0f, 460f, 600f, 800f, Paint().apply { color = Color.rgb(120, 100, 80) })
        return b
    }

    private fun state(count: Int): MainState {
        val s = MainState(AppGraph(RuntimeEnvironment.getApplication()), Typeface.DEFAULT)
        val p = photo()
        s.setPhotoForTest(p)
        s.setPreviewForTest(p)
        if (count > 1) s.setSeriesForTest(List(count) { i -> Uri.parse("content://test/$i") })
        return s
    }

    private fun editor(s: MainState) {
        compose.setContent {
            RetroFilmTheme(dynamicColor = false, darkTheme = true) {
                EditorScreen(s, onBack = {}, onSave = {}, onOpenLibrary = {}, onSelectPhoto = {}, snackbar = {})
            }
        }
    }

    private fun shot(name: String) {
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("src/test/screenshots/$name.png")
    }

    /** „Przygotuj pod film” włączone: pod przyciskiem suwak siły zdjęcia krzywej telefonu. */
    @Test fun prepInversionSlider() {
        val s = state(1)
        kotlinx.coroutines.runBlocking { s.togglePrep() }
        compose.setContent {
            RetroFilmTheme(dynamicColor = false, darkTheme = true) {
                Surface { androidx.compose.foundation.layout.Column { AutoRow(s) } }
            }
        }
        compose.onNodeWithText("Zdejmij krzywą telefonu", substring = true).assertExists()
        shot("redesign-przygotuj-suwak")
    }

    @Test fun editorSingle() {
        editor(state(1))
        shot("redesign-edytor")
        compose.onNodeWithText("Efekty").performClick()
        shot("redesign-efekty")
    }

    @Test fun hdrChipToggles() {
        val s = state(1)
        s.photoHasGainMap = true
        editor(s)
        compose.onNodeWithContentDescription("HDR ze zdjęcia", substring = true).assertIsOff()
            .assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
        shot("redesign-hdr-wyl")
        compose.onNodeWithContentDescription("HDR ze zdjęcia", substring = true).performClick()
        compose.waitForIdle()
        assertTrue(s.hdrFromPhoto)
        compose.onNodeWithContentDescription("HDR ze zdjęcia", substring = true).assertIsOn()
        shot("redesign-hdr-wl")
    }

    @Test
    @Config(qualifiers = "w390dp-h844dp-notnight-xxhdpi")
    fun hdrChipStatesLight() {
        compose.setContent {
            RetroFilmTheme(dynamicColor = false, darkTheme = false) {
                androidx.compose.material3.Surface {
                    androidx.compose.foundation.layout.Row(
                        Modifier.padding(16.dp).testTag("chips"),
                        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)
                    ) {
                        HdrChip(on = false, onToggle = {})
                        HdrChip(on = true, onToggle = {})
                    }
                }
            }
        }
        compose.onNodeWithTag("chips").captureRoboImage("src/test/screenshots/redesign-hdr-jasne.png")
    }

    @Test fun hdrChipHiddenWithoutGainMap() {
        editor(state(1))
        compose.onNodeWithContentDescription("HDR ze zdjęcia", substring = true).assertDoesNotExist()
    }

    /** Zdjęcia serii (PNG) pod adresami z [state], żeby pasek pokazał miniatury. */
    private fun registerSeriesPhotos(count: Int) {
        val png = ByteArrayOutputStream().also { photo().compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        val resolver = shadowOf(RuntimeEnvironment.getApplication().contentResolver)
        repeat(count) { i ->
            resolver.registerInputStreamSupplier(Uri.parse("content://test/$i")) { ByteArrayInputStream(png) }
        }
    }

    @Test fun editorSeries() {
        registerSeriesPhotos(3)
        editor(state(3))
        compose.waitUntil(THUMB_TIMEOUT_MS) {
            compose.onAllNodesWithTag("series-thumb", useUnmergedTree = true).fetchSemanticsNodes().size == 3
        }
        shot("redesign-seria-to-zdjecie")
        compose.onNodeWithText("Cała seria").performClick()
        shot("redesign-seria-cala")
    }

    /** Przytrzymanie zdjęcia pokazuje oryginał, puszczenie wraca do podglądu z edycją. */
    @Test fun holdingThePhotoShowsTheOriginal() {
        editor(state(1))
        val before = "Oryginał bez filmu i ramki"
        compose.onNodeWithContentDescription("Podgląd zdjęcia", substring = true).performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(HOLD_MS)
        compose.onNodeWithContentDescription(before).assertExists().performTouchInput { up() }
        compose.waitForIdle()
        compose.onNodeWithContentDescription(before).assertDoesNotExist()
    }

    /** Przeciągany suwak: zostaje zdjęcie i wartość. */
    @Test fun draggedSliderLeavesOnlyThePhoto() {
        editor(state(1))
        compose.onNodeWithContentDescription("Kontrast").performTouchInput {
            down(center)
            repeat(2) { moveBy(Offset(width / 8f, 0f)) }
        }
        compose.mainClock.advanceTimeBy(HOLD_MS)
        compose.onNodeWithTag("slider-value").assertExists()
        shot("redesign-przeciagany-suwak")
        compose.onNodeWithContentDescription("Kontrast").performTouchInput { up() }
        compose.waitForIdle()
        compose.onNodeWithTag("slider-value").assertDoesNotExist()
        shot("redesign-zmieniona-grupa")
    }

    @Test fun saveSheet() {
        val s = state(3)
        compose.setContent {
            RetroFilmTheme(dynamicColor = false, darkTheme = true) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
                    Box {
                        SaveSheetContent(
                            s,
                            UiMessage.SavedMany(saved = 2, failed = 1),
                            SaveActions({}, {}, {}, {}, {}, {})
                        )
                    }
                }
            }
        }
        shot("redesign-arkusz-zapisu")
        compose.onNodeWithTag("export-exif").assertDoesNotExist()
        compose.onNodeWithTag("export-more").performClick()
        compose.onNodeWithTag("export-exif").assertExists()
        shot("redesign-arkusz-zapisu-wiecej")
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-night-mdpi")
    fun tabletRail() {
        editor(state(3))
        shot("redesign-tablet")
    }

    private companion object {
        const val HOLD_MS = 800L
        const val THUMB_TIMEOUT_MS = 10_000L
    }
}
