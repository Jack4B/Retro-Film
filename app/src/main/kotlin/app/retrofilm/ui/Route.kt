package app.retrofilm.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalUriHandler
import app.retrofilm.core.ui.ThemeMode
import app.retrofilm.engine.AppGraph
import app.retrofilm.feature.settings.LicensesScreen
import app.retrofilm.feature.settings.SettingsGroup
import app.retrofilm.feature.settings.SettingsRoutes
import app.retrofilm.feature.settings.SettingsScreen
import app.retrofilm.feature.settings.SettingsUiState
import app.retrofilm.feature.settings.ThirdPartyLicense
import app.retrofilm.feature.settings.UpdateActions
import app.retrofilm.feature.settings.UpdateUiState
import app.retrofilm.feature.settings.lut.LutDownloadScreen
import app.retrofilm.perf.PerfLog
import app.retrofilm.pipeline.SaveBackend
import app.retrofilm.update.GitHubUpdateSource
import kotlinx.coroutines.launch

/** Trasy aplikacji. Nazwy tras są stałe (deep linki / testy); podtrasy ustawień z feature:settings. */
enum class Route(val path: String) {
    Main("main"),
    Settings("settings"),

    /** Grupa „Aktualizacje” otwarta wprost ze Startu. */
    Updates("ustawienia/aktualizacje"),
    Licenses(SettingsRoutes.LICENSES),
    Filters(SettingsRoutes.FILTERS);

    /** Trasa, do której prowadzi „Wstecz”. */
    val parent: Route? get() = when (this) {
        Main -> null
        Settings, Updates -> Main
        Licenses, Filters -> Settings
    }
}

/** Minimalna nawigacja bez dodatkowych zależności: Main → Ustawienia → Licencje / Filtry. */
@Composable
fun RetroFilmNavHost(
    graph: AppGraph,
    dynamicColor: Boolean,
    themeMode: ThemeMode,
    main: @Composable (navigate: (Route) -> Unit) -> Unit
) {
    var route by rememberSaveable { mutableStateOf(Route.Main) }
    var license by rememberSaveable { mutableStateOf<ThirdPartyLicense?>(null) }
    var licensesParent by rememberSaveable { mutableStateOf(Route.Settings) }
    var group by rememberSaveable { mutableStateOf<SettingsGroup?>(null) }
    var filtersParent by rememberSaveable { mutableStateOf(Route.Settings) }
    val defaultHdr by graph.appSettings.defaultHdrFromPhoto.collectAsState(initial = false)
    val diagnostics = applyDiagnostics(graph)
    val parent = mapOf(Route.Licenses to licensesParent, Route.Filters to filtersParent)[route] ?: route.parent
    val back: () -> Unit = {
        if (route == Route.Settings && group != null) group = null else parent?.let { route = it }
    }
    parent?.let { BackHandler(onBack = back) }
    when (route) {
        Route.Main -> main {
            if (it == Route.Filters) filtersParent = Route.Main
            route = it
        }

        Route.Settings, Route.Updates -> SettingsRoute(
            graph,
            dynamicColor,
            themeMode,
            defaultHdr,
            diagnostics,
            GroupNav(if (route == Route.Updates) SettingsGroup.Updates else group) { group = it },
            back,
            onOpenFilters = {
                filtersParent = Route.Settings
                route = Route.Filters
            },
            onOpenLicense = {
                license = it
                licensesParent = Route.Settings
                route = Route.Licenses
            }
        )

        Route.Licenses -> LicensesScreen(
            selected = license,
            onBack = back,
            onSelect = { license = if (license == it) null else it }
        )

        Route.Filters -> FiltersRoute(graph, onBack = back, onOpenLicenses = {
            licensesParent = Route.Filters
            route = Route.Licenses
        })
    }
}

/** Stosuje ustawienia diagnostyki (działają na każdym ekranie); zwraca „log czasów” i „zapis na GPU”. */
@Composable
private fun applyDiagnostics(graph: AppGraph): Pair<Boolean, Boolean> {
    val scope = rememberCoroutineScope()
    val perfLogOn by graph.appSettings.perfLogEnabled.collectAsState(initial = false)
    LaunchedEffect(perfLogOn) { PerfLog.recorder = if (perfLogOn) PerfLog.ring else null }
    val gpuSave by graph.appSettings.gpuSave.collectAsState(initial = false)
    val gpuSkipAgsl by graph.appSettings.gpuSkipAgsl.collectAsState(initial = false)
    LaunchedEffect(gpuSave) { SaveBackend.gpuEnabled = gpuSave }
    LaunchedEffect(gpuSkipAgsl) { SaveBackend.skipAgsl = gpuSkipAgsl }
    LaunchedEffect(Unit) {
        SaveBackend.onSkipAgsl = { on -> scope.launch { graph.appSettings.setGpuSkipAgsl(on) } }
    }
    return perfLogOn to gpuSave
}

/** Otwarta grupa ustawień (`null` = lista) i przejście do innej. */
private class GroupNav(val group: SettingsGroup?, val open: (SettingsGroup) -> Unit)

@Composable
@Suppress("LongParameterList") // trasa spina stan z kilku źródeł; ekran pozostaje bezstanowy
private fun SettingsRoute(
    graph: AppGraph,
    dynamicColor: Boolean,
    themeMode: ThemeMode,
    defaultHdr: Boolean,
    diagnostics: Pair<Boolean, Boolean>,
    nav: GroupNav,
    onBack: () -> Unit,
    onOpenFilters: () -> Unit,
    onOpenLicense: (ThirdPartyLicense) -> Unit
) {
    val scope = rememberCoroutineScope()
    val (perfLogOn, gpuSave) = diagnostics
    val tools = rememberSettingsTools(graph, perfLogOn, gpuSave)
    val frameOutward by graph.appSettings.frameOutward.collectAsState(initial = true)
    val updates = graph.updates
    val updateStatus by updates.status.collectAsState()
    val updateAuto by graph.appSettings.updateAuto.collectAsState(initial = false)
    val testingChoice by graph.appSettings.updateTesting.collectAsState(initial = null)
    val testing = testingChoice ?: updates.installed.isTesting
    val uriHandler = LocalUriHandler.current
    SettingsScreen(
        state = SettingsUiState(
            dynamicColor = dynamicColor,
            themeMode = themeMode,
            defaultHdrFromPhoto = defaultHdr,
            frameOutward = frameOutward,
            tools = tools.state,
            update = UpdateUiState(updateStatus, updateAuto, testing),
            versionName = updates.installed.versionName
        ),
        group = nav.group,
        onOpenGroup = nav.open,
        updateActions = UpdateActions(
            onCheck = { updates.check(testing) },
            onInstall = updates::install,
            onCancel = updates::cancel,
            onRetry = { updates.retry(testing) },
            onOpenReleases = { uriHandler.openUri(GitHubUpdateSource.PAGE_URL) },
            onAutoChange = { scope.launch { graph.appSettings.setUpdateAuto(it) } },
            onTestingChange = {
                updates.reset()
                scope.launch { graph.appSettings.setUpdateTesting(it) }
            }
        ),
        onFrameOutwardChange = { scope.launch { graph.appSettings.setFrameOutward(it) } },
        onDefaultHdrChange = { scope.launch { graph.appSettings.setDefaultHdrFromPhoto(it) } },
        onBack = onBack,
        onDynamicColorChange = { scope.launch { graph.appSettings.setDynamicColor(it) } },
        onThemeModeChange = { scope.launch { graph.appSettings.setThemeMode(it) } },
        onOpenFilters = onOpenFilters,
        onOpenLicense = onOpenLicense,
        toolsActions = tools.actions
    )
}

/** Ekran filtrów (#16) zasilany stanem z [AppGraph.lutDownloadStateHolder]. Pobieranie: LutDownloadFeature. */
@Composable
private fun FiltersRoute(graph: AppGraph, onBack: () -> Unit, onOpenLicenses: () -> Unit) {
    val holder = graph.lutDownloadStateHolder
    val state by holder.state.collectAsState()
    LutDownloadScreen(
        state = state,
        onBack = onBack,
        onDownload = holder::download,
        onCancel = holder::cancel,
        onDelete = holder::delete,
        onDownloadAll = { state.toDownload.forEach { holder.download(it.id) } },
        onOnlyWifiChange = holder::setOnlyWifi,
        onOpenLicenses = onOpenLicenses,
        onClearCacheRequest = holder::onClearCacheRequest,
        onClearCacheConfirm = holder::onClearCacheConfirm,
        onClearCacheDismiss = holder::onClearCacheDismiss
    )
}
