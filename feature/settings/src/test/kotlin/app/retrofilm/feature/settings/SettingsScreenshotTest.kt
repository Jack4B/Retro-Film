package app.retrofilm.feature.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import app.retrofilm.core.ui.RetroFilmTheme
import app.retrofilm.core.ui.ThemeMode
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val VERSION = "0.1.0"

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-night-xxhdpi")
class SettingsScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private fun settings(state: SettingsUiState, group: SettingsGroup? = null, onToggle: (Boolean) -> Unit = {}) {
        compose.setContent {
            RetroFilmTheme(dynamicColor = state.dynamicColor) {
                SettingsScreen(state, {}, onToggle, {}, {}, group = group)
            }
        }
    }

    private val full = SettingsUiState(
        dynamicColorSupported = true,
        themeMode = ThemeMode.Dark,
        defaultHdrFromPhoto = false,
        frameOutward = true,
        tools = SettingsToolsState(),
        versionName = VERSION
    )

    /** Lista główna: wszystkie grupy widoczne naraz, bez przewijania. */
    @Test fun ustawienia() {
        var opened: SettingsGroup? = null
        var films = false
        compose.setContent {
            RetroFilmTheme(dynamicColor = false) {
                SettingsScreen(full, {}, {}, { films = true }, {}, onOpenGroup = { opened = it })
            }
        }
        compose.onRoot().captureRoboImage("src/test/screenshots/ustawienia.png")
        SettingsGroup.entries.forEach {
            compose.onNodeWithTag(it.tag).assertIsDisplayed().assertHeightIsAtLeast(48.dp).performClick()
            assertEquals(it, opened)
        }
        compose.onNodeWithText("Filmy").performClick()
        assertTrue(films)
    }

    /** Każda opcja sprzed podziału jest w swojej grupie. */
    @Test fun zadnaOpcjaNieZniknela() {
        var group by mutableStateOf(SettingsGroup.Appearance)
        compose.setContent { RetroFilmTheme { SettingsScreen(full, {}, {}, {}, {}, group = group) } }
        compose.onNodeWithText("Dynamiczne kolory (Material You)").assertExists()
        val tags = mapOf(
            SettingsGroup.Photos to listOf("settings-hdr-default", "frame-mode-outward", "frame-mode-original"),
            SettingsGroup.Backup to listOf("backup-export"),
            SettingsGroup.Updates to listOf("update-action", "update-auto", "update-testing"),
            SettingsGroup.Diagnostics to
                listOf("perf-log-switch", "perf-log-export", "perf-log-clear", "gpu-save-switch")
        )
        tags.forEach { (next, expected) ->
            group = next
            expected.forEach { scrollTo(it) }
        }
        group = SettingsGroup.About
        compose.onNodeWithText("Internet służy tylko do pobierania filmów", substring = true).assertExists()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(ThirdPartyLicense.entries.last().author, true))
    }

    @Test fun wyglad() {
        var toggled: Boolean? = null
        settings(SettingsUiState(versionName = VERSION), SettingsGroup.Appearance) { toggled = it }
        compose.onNodeWithText("Dynamiczne kolory (Material You)").assertIsOff().performClick()
        assertEquals(true, toggled)
    }

    private fun updates(status: UpdateStatus, dark: Boolean = true, actions: UpdateActions = UpdateActions()) {
        compose.setContent {
            RetroFilmTheme(dynamicColor = false, darkTheme = dark) {
                SettingsScreen(
                    full.copy(update = UpdateUiState(status)),
                    {},
                    {},
                    {},
                    {},
                    group = SettingsGroup.Updates,
                    updateActions = actions
                )
            }
        }
    }

    @Test fun aktualizacjaDostepna() {
        var installed = false
        updates(
            UpdateStatus.Available("1.2.0", 31, "Ustawienia w grupach i ostry podgląd.", reinstall = false),
            actions = UpdateActions(onInstall = { installed = true })
        )
        compose.onRoot().captureRoboImage("src/test/screenshots/ustawienia-aktualizacja.png")
        compose.onNodeWithTag("update-action").assertHeightIsAtLeast(48.dp).performClick()
        assertTrue(installed)
    }

    @Test
    @Config(qualifiers = "w390dp-h844dp-notnight-xxhdpi")
    fun aktualizacjaInnyPodpisJasny() {
        var page = false
        updates(
            UpdateStatus.Available("1.2.0", 31, "", reinstall = true),
            dark = false,
            actions = UpdateActions(onOpenReleases = { page = true })
        )
        compose.onRoot().captureRoboImage("src/test/screenshots/ustawienia-aktualizacja-podpis.png")
        compose.onNodeWithText("Otwórz stronę wydania").performClick()
        assertTrue(page)
    }

    @Test fun aktualizacjaPobieranieIBlad() {
        var status: UpdateStatus by mutableStateOf(UpdateStatus.Downloading("1.2.0", 40))
        var cancelled = false
        var retried = false
        compose.setContent {
            RetroFilmTheme {
                SettingsScreen(
                    full.copy(update = UpdateUiState(status)),
                    {},
                    {},
                    {},
                    {},
                    group = SettingsGroup.Updates,
                    updateActions = UpdateActions(onCancel = { cancelled = true }, onRetry = { retried = true })
                )
            }
        }
        compose.onNodeWithText("Pobieranie wersji 1.2.0: 40%").assertExists()
        compose.onNodeWithTag("update-action").performClick()
        assertTrue(cancelled)
        status = UpdateStatus.Failed(UpdateFailure.Network)
        compose.onNodeWithText("Nie udało się połączyć", substring = true).assertExists()
        compose.onNodeWithTag("update-action").performClick()
        assertTrue(retried)
    }

    @Test fun ustawieniaHdr() {
        var hdr: Boolean? = null
        compose.setContent {
            RetroFilmTheme {
                SettingsScreen(
                    SettingsUiState(defaultHdrFromPhoto = false, versionName = VERSION),
                    {},
                    {},
                    {},
                    {},
                    group = SettingsGroup.Photos,
                    onDefaultHdrChange = { hdr = it }
                )
            }
        }
        compose.onNodeWithText("HDR ze zdjęcia").assertIsOff()
        compose.onRoot().captureRoboImage("src/test/screenshots/ustawienia-hdr.png")
        compose.onNodeWithText("HDR ze zdjęcia").performClick()
        assertEquals(true, hdr)
    }

    @Test fun ustawienia_dynamic() {
        settings(
            SettingsUiState(dynamicColor = true, dynamicColorSupported = true, versionName = VERSION),
            SettingsGroup.Appearance
        )
        compose.onRoot().captureRoboImage("src/test/screenshots/ustawienia-dynamic.png")
    }

    @Test fun licencje() {
        compose.setContent {
            RetroFilmTheme { LicensesScreen(ThirdPartyLicense.FILM_SIMULATOR, {}, {}) }
        }
        compose.onNodeWithText("Permission is hereby granted", substring = true).assertIsDisplayed()
        compose.onRoot().captureRoboImage("src/test/screenshots/ustawienia-licencje.png")
    }

    @Test fun dynamicToggleHiddenBelowApi31() {
        settings(SettingsUiState(dynamicColorSupported = false, versionName = VERSION), SettingsGroup.Appearance)
        compose.onNodeWithText("Dynamiczne kolory (Material You)").assertDoesNotExist()
    }

    @Test fun defaultsAndLicenseAssetsPresent() {
        assertFalse(SettingsUiState().dynamicColor)
        assertEquals(BuildConfig.APP_VERSION, SettingsUiState().versionName)
        val ctx = org.robolectric.RuntimeEnvironment.getApplication()
        ThirdPartyLicense.entries.forEach { lic ->
            val text = ctx.assets.open(lic.assetPath).bufferedReader().use { it.readText() }
            assertTrue(lic.assetPath, text.length > 500)
        }
    }

    @Test fun noExifParametersInUi() {
        // Jedyna wzmianka o EXIF to nota prywatności; żadnych parametrów (ISO, przysłona, czas...).
        settings(SettingsUiState(versionName = VERSION), SettingsGroup.About)
        listOf("ISO", "Przysłona", "Ogniskowa", "Czas naświetlania").forEach {
            compose.onNodeWithText(it, substring = true).assertDoesNotExist()
        }
    }

    private fun tools(
        dark: Boolean,
        tools: SettingsToolsState,
        actions: SettingsToolsActions = SettingsToolsActions(),
        group: SettingsGroup = SettingsGroup.Diagnostics
    ) {
        compose.setContent {
            RetroFilmTheme(dynamicColor = false, darkTheme = dark) {
                SettingsScreen(
                    SettingsUiState(defaultHdrFromPhoto = true, tools = tools, versionName = VERSION),
                    {},
                    {},
                    {},
                    {},
                    group = group,
                    toolsActions = actions
                )
            }
        }
    }

    private fun scrollTo(tag: String) {
        compose.onNode(hasScrollAction()).performScrollToNode(hasTestTag(tag))
    }

    @Test fun ustawieniaNarzedziaCiemne() {
        var perf: Boolean? = null
        tools(
            dark = true,
            SettingsToolsState(perfLogEnabled = false, perfLogCount = 0),
            SettingsToolsActions(onPerfLogChange = { perf = it })
        )
        compose.onRoot().captureRoboImage("src/test/screenshots/ustawienia-narzedzia.png")
        scrollTo("perf-log-export")
        compose.onNodeWithTag("perf-log-switch").assertIsOff()
        compose.onNodeWithTag("perf-log-export").assertIsNotEnabled().assertHeightIsAtLeast(48.dp)
        scrollTo("perf-log-switch")
        compose.onNodeWithTag("perf-log-switch").performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
        assertEquals(true, perf)
    }

    @Test fun eksportKopii() {
        var exported = false
        tools(
            dark = true,
            SettingsToolsState(),
            SettingsToolsActions(onExportBackup = { exported = true }),
            SettingsGroup.Backup
        )
        compose.onRoot().captureRoboImage("src/test/screenshots/ustawienia-kopia.png")
        compose.onNodeWithTag("backup-export").performSemanticsAction(SemanticsActions.OnClick)
        assertTrue(exported)
    }

    @Test
    @Config(qualifiers = "w390dp-h844dp-notnight-xxhdpi")
    fun ustawieniaNarzedziaJasne() {
        var cleared = false
        tools(
            dark = false,
            SettingsToolsState(perfLogEnabled = true, perfLogCount = 42),
            SettingsToolsActions(onClearPerfLog = {
                cleared =
                    true
            })
        )
        compose.onRoot().captureRoboImage("src/test/screenshots/ustawienia-narzedzia-jasne.png")
        scrollTo("perf-log-clear")
        compose.onNodeWithTag("perf-log-switch").assertIsOn()
        compose.onNodeWithText("Wpisy w logu: 42", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("perf-log-clear").assertIsEnabled().performClick()
        assertTrue(cleared)
    }

    @Test fun przywracanieKopiiCiemne() = restoreDialog(dark = true, "ustawienia-przywracanie.png")

    @Test
    @Config(qualifiers = "w390dp-h844dp-notnight-xxhdpi")
    fun przywracanieKopiiJasne() = restoreDialog(dark = false, "ustawienia-przywracanie-jasne.png")

    private fun restoreDialog(dark: Boolean, name: String) {
        var replace: Boolean? = null
        tools(
            dark,
            SettingsToolsState(restorePrompt = RestorePrompt("0.9.0", 14, 3, 5)),
            SettingsToolsActions(onRestoreConfirm = {
                replace =
                    it
            })
        )
        compose.onNodeWithText("Kopia z wersji 0.9.0", substring = true).assertIsDisplayed()
        compose.onNodeWithTag("restore-dialog").captureRoboImage("src/test/screenshots/$name")
        compose.onNodeWithText("Zastąp").performClick()
        assertEquals(true, replace)
    }

    @Test fun bladKopii() {
        tools(dark = true, SettingsToolsState(notice = ToolsNotice.NewerSchema))
        compose.onNodeWithText("Kopia pochodzi z nowszej wersji", substring = true).assertIsDisplayed()
    }

    private fun frameAndGpu(
        dark: Boolean,
        outward: Boolean,
        gpu: Boolean,
        group: SettingsGroup = SettingsGroup.Photos,
        onFrame: (Boolean) -> Unit = {}
    ) {
        compose.setContent {
            RetroFilmTheme(dynamicColor = false, darkTheme = dark) {
                SettingsScreen(
                    SettingsUiState(
                        defaultHdrFromPhoto = false,
                        frameOutward = outward,
                        tools = SettingsToolsState(gpuSave = gpu),
                        versionName = VERSION
                    ),
                    {},
                    {},
                    {},
                    {},
                    group = group,
                    onFrameOutwardChange = onFrame
                )
            }
        }
    }

    @Test fun trybRamkiCiemny() {
        var picked: Boolean? = null
        frameAndGpu(dark = true, outward = true, gpu = true) { picked = it }
        scrollTo("frame-mode-original")
        compose.onNodeWithTag("frame-mode-outward").assertIsSelected()
        compose.onRoot().captureRoboImage("src/test/screenshots/ustawienia-tryb-ramki.png")
        compose.onNodeWithTag("frame-mode-original").performClick()
        assertEquals(false, picked)
    }

    @Test
    @Config(qualifiers = "w390dp-h844dp-notnight-xxhdpi")
    fun trybRamkiJasny() {
        frameAndGpu(dark = false, outward = false, gpu = true)
        scrollTo("frame-mode-original")
        compose.onNodeWithTag("frame-mode-original").assertIsSelected()
        compose.onRoot().captureRoboImage("src/test/screenshots/ustawienia-tryb-ramki-jasne.png")
    }

    @Test fun zapisGpuCiemny() {
        frameAndGpu(dark = true, outward = true, gpu = true, SettingsGroup.Diagnostics)
        scrollTo("gpu-save-switch")
        compose.onNodeWithTag("gpu-save-switch").assertIsOn()
        compose.onRoot().captureRoboImage("src/test/screenshots/ustawienia-zapis-gpu.png")
    }

    @Test
    @Config(qualifiers = "w390dp-h844dp-notnight-xxhdpi")
    fun zapisGpuJasny() {
        frameAndGpu(dark = false, outward = true, gpu = false, SettingsGroup.Diagnostics)
        scrollTo("gpu-save-switch")
        compose.onNodeWithTag("gpu-save-switch").assertIsOff()
        compose.onRoot().captureRoboImage("src/test/screenshots/ustawienia-zapis-gpu-jasne.png")
    }
}
