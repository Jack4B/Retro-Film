package app.retrofilm.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.outlined.Compare
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.retrofilm.R
import app.retrofilm.core.frame.SignatureFitStatus
import app.retrofilm.pipeline.GeometryMath
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val MinTouch = 48.dp
private const val CAPTION_ALPHA = 0.55f
private val CaptionCorner = 16.dp
private val SIDE_BY_SIDE_MIN_WIDTH = 560.dp
private const val SIDE_PANEL_FRACTION = 0.42f
private val SIDE_PANEL_MIN = 320.dp
private val SIDE_PANEL_MAX = 460.dp
private const val PERCENT = 100
private val CaptionPad = 6.dp
private const val BADGE_ALPHA = 0.72f
private val EdgePad = 8.dp
private val BadgePad = 12.dp
private val InfoDot = 28.dp
private val InfoPad = 4.dp
private const val ZOOM_READOUT_MIN = 1.01f
private const val INFO_IDLE_ALPHA = 0.28f
private const val INFO_ACTIVE_ALPHA = 0.5f
private const val INFO_ICON_ALPHA = 0.85f
private val PanelCorner = 20.dp
private val PanelElevation = 8.dp

/**
 * Edytor: zdjęcie na pierwszym planie (cały obszar), narzędzia w szufladzie na dole (zakładki Kadr / Korekty / Film /
 * Efekty / Ramka; poziomo szyna nawigacji i panel z boku). Nad zakładkami pasek serii (gdy zdjęć jest kilka).
 * Pasek górny: Cofnij / Ponów, „Przed” (oryginał) i „Zapisz” (otwiera arkusz zapisu).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Suppress("LongParameterList", "LongMethod") // zdarzenia ekranu przekazywane jawnie; tylko układ, bez logiki
@Composable
fun EditorScreen(
    state: MainState,
    onBack: () -> Unit,
    onSave: () -> Unit,
    onOpenLibrary: () -> Unit,
    onSelectPhoto: (Int) -> Unit,
    snackbar: @Composable () -> Unit
) {
    var tab by rememberSaveable { mutableStateOf(EditorTab.Adjust) }
    var showBefore by rememberSaveable { mutableStateOf(false) }
    var sheet by rememberSaveable { mutableStateOf(SheetMode.Compact) }
    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceDim),
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.size(MinTouch)) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.editor_back)
                        )
                    }
                },
                title = { EditorTitle(state) },
                actions = { EditorActions(state, showBefore, { showBefore = !showBefore }, onSave) }
            )
        },
        containerColor = MaterialTheme.colorScheme.surfaceDim,
        snackbarHost = snackbar
    ) { inner ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(inner)) {
            val sideBySide = maxWidth > maxHeight && maxWidth >= SIDE_BY_SIDE_MIN_WIDTH
            val panelWidth = (maxWidth * SIDE_PANEL_FRACTION).coerceIn(SIDE_PANEL_MIN, SIDE_PANEL_MAX)
            val onStep = { d: Int ->
                val i = state.index + d
                if (!state.busy && i in state.uris.indices) onSelectPhoto(i)
            }
            val preview = PreviewMode(
                crop = tab == EditorTab.Crop,
                filmActions = tab == EditorTab.Film,
                onOpenLibrary = onOpenLibrary,
                onStep = onStep
            )
            if (sideBySide) {
                // poziomo: podgląd na całą wysokość po lewej, panel zakładek po prawej
                // szyna nawigacji przy krawędzi, podgląd w środku, panel zakładki z prawej (tablet / poziomo)
                Row(Modifier.fillMaxSize()) {
                    EditorRail(tab, { tab = it })
                    PreviewPane(state, showBefore, preview, Modifier.weight(1f).fillMaxHeight())
                    SidePanel(state, tab, onSelectPhoto, Modifier.width(panelWidth).fillMaxHeight())
                }
            } else {
                // pionowo: podgląd na cały obszar, panel to szuflada na dole; zdjęcie dopasowuje się nad szufladą
                var sheetPx by remember { mutableIntStateOf(0) }
                val bottom = with(LocalDensity.current) { sheetPx.toDp() }
                Box(Modifier.fillMaxSize()) {
                    PreviewPane(state, showBefore, preview, Modifier.fillMaxSize(), bottom)
                    EditorSheet(
                        state,
                        tab,
                        { tab = it },
                        SheetControl(sheet, { sheet = it }, { sheetPx = it }),
                        Modifier.align(Alignment.BottomCenter),
                        header = { SeriesStrip(state, onSelectPhoto) }
                    )
                }
            }
        }
    }
}

/** Panel boczny (układ poziomy): pasek serii i zawartość zakładki z przewijaniem; zakładki są w szynie nawigacji. */
@Composable
private fun SidePanel(state: MainState, tab: EditorTab, onSelectPhoto: (Int) -> Unit, modifier: Modifier) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(topStart = PanelCorner, bottomStart = PanelCorner),
        shadowElevation = PanelElevation
    ) {
        Column(Modifier.fillMaxHeight()) {
            SeriesStrip(state, onSelectPhoto)
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
                TabContent(state, tab)
            }
        }
    }
}

/** Nazwa wybranego filmu i jego moc jako półprzezroczysta nakładka na dole zdjęcia: zawsze widać, co jest nałożone. */
@Composable
private fun FilmCaption(state: MainState, modifier: Modifier) {
    val text = if (state.film == IDENTITY_ID) {
        stringResource(R.string.film_none)
    } else {
        val name = state.library.films.firstOrNull { it.id == state.film }?.name.orEmpty()
        stringResource(R.string.film_caption, name, (state.intensity * PERCENT).roundToInt())
    }
    Surface(
        color = Color.Black.copy(alpha = CAPTION_ALPHA),
        shape = RoundedCornerShape(CaptionCorner),
        modifier = modifier.padding(EdgePad)
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelLarge,
            color = Color.White,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = BadgePad, vertical = CaptionPad)
        )
    }
}

/** Tytuł edytora: przy serii pozycja zdjęcia („2 z 5”), przy jednym zdjęciu pusty (więcej miejsca na akcje). */
@Composable
private fun EditorTitle(state: MainState) {
    if (state.uris.size < 2) return
    Text(
        stringResource(R.string.editor_title_series, state.index + 1, state.uris.size),
        style = MaterialTheme.typography.titleMedium,
        maxLines = 1
    )
}

@Composable
private fun RowScope.EditorActions(
    state: MainState,
    showBefore: Boolean,
    onToggleBefore: () -> Unit,
    onSave: () -> Unit
) {
    val history = state.history
    IconButton(onClick = state::undo, enabled = !state.busy && history.canUndo) {
        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = stringResource(R.string.editor_undo))
    }
    IconButton(onClick = state::redo, enabled = !state.busy && history.canRedo) {
        Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = stringResource(R.string.editor_redo))
    }
    IconToggleButton(checked = showBefore, onCheckedChange = { onToggleBefore() }) {
        Icon(Icons.Outlined.Compare, contentDescription = stringResource(R.string.editor_before_cd))
    }
    val many = state.uris.size > 1
    val saveCd = if (many) stringResource(R.string.editor_save_all_cd, state.uris.size) else null
    Button(
        onClick = onSave,
        enabled = !state.busy,
        modifier = Modifier.padding(start = 4.dp, end = EdgePad).heightIn(min = MinTouch).semantics {
            saveCd?.let { contentDescription = it }
        }
    ) {
        Text(stringResource(R.string.editor_save), fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
@Suppress("LongMethod", "CyclomaticComplexMethod") // układ i gesty podglądu, bez logiki
private fun PreviewPane(
    state: MainState,
    beforeOn: Boolean,
    mode: PreviewMode,
    modifier: Modifier,
    sheetHeight: Dp = 0.dp
) {
    val cropMode = mode.crop
    val zoom = remember { ZoomState() }
    var held by remember { mutableStateOf(false) }
    val showBefore = beforeOn || held
    val sliding = state.sliderFocus.text
    // przeciągany suwak: zdjęcie bierze miejsce szuflady (powiększone zostaje, żeby kadr nie uciekł)
    val full = sliding != null && zoom.scale <= ZOOM_READOUT_MIN
    val grown by animateFloatAsState(if (full) 1f else 0f, label = "zdjęcie")
    var showInfo by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.photo, cropMode) {
        zoom.reset()
        held = false
    }
    LaunchedEffect(zoom.isDetailed) { state.updateDetail(zoom.isDetailed) }
    LaunchedEffect(zoom.scale, zoom.offset, zoom.size, zoom.isDetailed) {
        if (!zoom.isDetailed || zoom.size.width <= 0) return@LaunchedEffect
        state.updateZoomViewport(
            zoom.scale,
            zoom.offset.x,
            zoom.offset.y,
            zoom.size.width,
            zoom.size.height
        )
    }
    val shown = if (showBefore) state.before else state.preview
    val shownNow by rememberUpdatedState(shown)
    val cd = stringResource(if (showBefore) R.string.editor_preview_before_cd else R.string.editor_preview_cd)
    val series = state.uris.size > 1
    val next = stringResource(R.string.photos_next_cd)
    val previous = stringResource(R.string.photos_previous_cd)
    Box(
        modifier
            .padding(bottom = sheetHeight * (1f - grown))
            .clipToBounds()
            .onSizeChanged { zoom.size = it }
            .photoSeries(series, { canSwipe(cropMode, zoom) && !held }, mode.onStep, next, previous)
            .pointerInput(cropMode) {
                detectTransformGestures { centroid, pan, z, _ ->
                    if (cropMode) dragCrop(state, shownNow, size, pan, z) else zoom.transform(centroid, pan, z)
                }
            }
            .pointerInput(cropMode) {
                detectTapGestures(
                    onPress = {
                        tryAwaitRelease()
                        held = false
                    },
                    // przytrzymanie = oryginał; w kadrowaniu palec przesuwa kadr
                    onLongPress = { if (!cropMode) held = true },
                    onDoubleTap = {
                        if (cropMode) {
                            state.updateGeometry(state.geometry.copy(zoom = 1f, panX = 0f, panY = 0f))
                        } else {
                            zoom.toggle(it)
                        }
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        if (shown != null) {
            val layer = Modifier.fillMaxSize().graphicsLayer {
                scaleX = zoom.scale
                scaleY = zoom.scale
                translationX = zoom.offset.x
                translationY = zoom.offset.y
            }
            val patch = state.detail.patch?.takeIf { it.base === state.preview }
            Image(
                bitmap = shown.asImageBitmap(),
                contentDescription = cd,
                contentScale = ContentScale.Fit,
                modifier = layer.detailPatch(patch, showBefore, Dim(shown.width, shown.height))
            )
            state.maskOverlay?.let { MaskOverlayImage(it, shown.width, shown.height, layer) }
        }
        if (shown != null && cropMode) ThirdsGrid(shown.width, shown.height)
        if (shown != null) PreviewInfo(state, shown.width, shown.height, zoom, showInfo) { showInfo = !showInfo }
        LoadingIndicator(shown == null || state.busy, state.loadingRaw)
        PreviewBadges(state, showBefore)
        if (sliding != null) {
            Badge(sliding, Modifier.align(Alignment.TopCenter).testTag("slider-value"))
        }
        if (mode.filmActions && shown != null) {
            FilmActions(state, mode.onOpenLibrary, Modifier.align(Alignment.TopEnd).padding(top = MinTouch))
        }
    }
}

/** Tryb podglądu zależny od zakładki: kadrowanie gestem i przyciski filmu (biblioteka, preset) na zdjęciu. */
private class PreviewMode(
    val crop: Boolean,
    val filmActions: Boolean,
    val onOpenLibrary: () -> Unit,
    val onStep: (Int) -> Unit
)

/** Nakładki na zdjęciu: znaczek „Przed” i ostrzeżenie o zbyt długim podpisie. */
@Composable
private fun BoxScope.PreviewBadges(state: MainState, showBefore: Boolean) {
    if (showBefore) Badge(stringResource(R.string.editor_badge_before), Modifier.align(Alignment.BottomStart))
    RenderingIndicator(state.rendering && state.preview != null, Modifier.align(Alignment.TopCenter))
    if (state.signatureStatus() == SignatureFitStatus.TooLong) {
        Badge(
            stringResource(R.string.signature_too_long),
            Modifier.align(Alignment.BottomCenter),
            color = MaterialTheme.colorScheme.error
        )
    }
}

/**
 * Nakładki podglądu: skala pośrodku (tylko przy powiększeniu, ledwo widoczna) oraz mała ikona „i” w rogu,
 * która pokazuje albo chowa rozmiar zdjęcia (piksele i megapiksele zapisywanego obrazu) i nazwę wybranego filmu z
 * intensywnością (nazwa nie zasłania podpisu w ramce, dopóki nie dotkniesz „i”).
 */
@Suppress("LongParameterList") // stan podglądu i zdarzenie przełączenia przekazywane jawnie
@Composable
private fun BoxScope.PreviewInfo(
    state: MainState,
    shownW: Int,
    shownH: Int,
    zoom: ZoomState,
    showInfo: Boolean,
    onToggleInfo: () -> Unit
) {
    val photo = state.photo ?: return
    val (srcW, srcH) = state.sourceOf(photo)
    val (outW, outH) = GeometryMath.outputSize(srcW, srcH, state.geometry)
    val exportLong = maxOf(outW, outH)
    val (w, h) = ZoomMath.exportSize(shownW, shownH, exportLong)
    val percent = ZoomMath.percent(Dim(zoom.size.width, zoom.size.height), Dim(shownW, shownH), exportLong, zoom.scale)
    val mp = String.format(Locale.forLanguageTag("pl"), "%.1f", ZoomMath.megapixels(w, h))
    if (zoom.scale > ZOOM_READOUT_MIN) {
        ZoomReadout(
            text = "$percent%",
            description = stringResource(R.string.zoom_percent_cd, percent),
            modifier = Modifier.align(Alignment.Center),
            subtle = true
        )
    }
    if (showInfo) {
        Column(
            modifier = Modifier.align(Alignment.TopCenter).padding(top = EdgePad, end = MinTouch),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            ZoomReadout(
                text = stringResource(R.string.info_size, w, h, mp),
                description = stringResource(R.string.info_size_cd, w, h, mp)
            )
            if (state.preview != null) FilmCaption(state, Modifier)
        }
    }
    if (state.photoHasGainMap) {
        val scope = rememberCoroutineScope()
        HdrChip(
            on = state.hdrFromPhoto,
            onToggle = { scope.launch { state.setHdrFromPhoto(it) } },
            modifier = Modifier.align(Alignment.TopStart).testTag("hdr-badge")
        )
    }
    InfoButton(showInfo, onToggleInfo, Modifier.align(Alignment.TopEnd))
}

@Composable
private fun InfoButton(active: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val cd = stringResource(if (active) R.string.info_hide_cd else R.string.info_show_cd)
    IconButton(onClick = onClick, modifier = modifier.size(MinTouch).semantics { contentDescription = cd }) {
        Surface(
            color = Color.Black.copy(alpha = if (active) INFO_ACTIVE_ALPHA else INFO_IDLE_ALPHA),
            shape = CircleShape,
            modifier = Modifier.size(InfoDot)
        ) {
            Icon(
                Icons.Filled.Info,
                contentDescription = null,
                tint = Color.White.copy(alpha = INFO_ICON_ALPHA),
                modifier = Modifier.padding(InfoPad)
            )
        }
    }
}

@Composable
private fun Badge(text: String, modifier: Modifier, color: Color = Color.White) {
    Surface(
        color = Color.Black.copy(alpha = BADGE_ALPHA),
        shape = MaterialTheme.shapes.medium,
        modifier = modifier.padding(BadgePad)
    ) {
        Text(text, color = color, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(BadgePad))
    }
}
