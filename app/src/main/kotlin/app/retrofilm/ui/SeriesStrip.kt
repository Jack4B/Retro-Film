package app.retrofilm.ui

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.retrofilm.R
import app.retrofilm.pipeline.PhotoLoader
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val ThumbSize = 48.dp
private val ThumbGap = 8.dp
private val StripPad = 12.dp
private val SelectedBorder = 2.dp
private val ScopePad = PaddingValues(horizontal = 10.dp)
private const val THUMB_SIDE = 160
private const val LABEL_ALPHA = 0.6f

/** Najwyżej dwie miniatury naraz: dekodowanie serii nie konkuruje z podglądem. */
private val ThumbDispatcher = Dispatchers.IO.limitedParallelism(2)

/**
 * Pasek serii (gdy zdjęć jest kilka) w jednym rzędzie: przełącznik zakresu „Cała seria | To zdjęcie” i miniatury
 * zdjęć z numerem („✎” = zdjęcie z osobną edycją). Włączenie „Cała seria” przy osobnych edycjach innych zdjęć pyta o
 * potwierdzenie.
 */
@Composable
internal fun SeriesStrip(state: MainState, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    if (state.uris.size < 2) return
    Row(
        modifier.fillMaxWidth().padding(horizontal = StripPad, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(ThumbGap),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ScopeSwitch(state)
        val list = rememberLazyListState()
        val thumbs = remember(state.uris) { mutableStateMapOf<Uri, ImageBitmap>() }
        LaunchedEffect(state.index) { list.animateScrollToItem(state.index) }
        LazyRow(
            state = list,
            horizontalArrangement = Arrangement.spacedBy(ThumbGap),
            modifier = Modifier.weight(1f)
        ) {
            itemsIndexed(state.uris) { i, uri ->
                LoadThumb(uri, thumbs)
                SeriesThumb(state, i, thumbs[uri], onSelect)
            }
        }
    }
}

@Composable
private fun ScopeSwitch(state: MainState) {
    var confirm by remember { mutableStateOf(false) }
    SingleChoiceSegmentedButtonRow(Modifier.width(IntrinsicSize.Max)) {
        val options = listOf(true to R.string.series_scope_all, false to R.string.series_scope_one)
        options.forEachIndexed { i, (all, label) ->
            SegmentedButton(
                selected = state.scopeAll == all,
                enabled = !state.busy,
                onClick = {
                    when {
                        all == state.scopeAll -> Unit
                        all && otherOwnEdits(state) -> confirm = true
                        else -> state.changeScopeAll(all)
                    }
                },
                shape = SegmentedButtonDefaults.itemShape(i, options.size),
                contentPadding = ScopePad,
                icon = {}
            ) { Text(stringResource(label), style = MaterialTheme.typography.labelMedium, maxLines = 1) }
        }
    }
    if (confirm) {
        ScopeAllDialog(onConfirm = {
            confirm = false
            state.changeScopeAll(true)
        }, onDismiss = { confirm = false })
    }
}

/** Miniatura oryginału: osadzona w EXIF, a gdy jej nie ma, zdjęcie zdekodowane w pomniejszeniu. */
@Composable
private fun LoadThumb(uri: Uri, thumbs: MutableMap<Uri, ImageBitmap>) {
    val resolver = LocalContext.current.contentResolver
    LaunchedEffect(uri) {
        if (uri in thumbs) return@LaunchedEffect
        val open = { resolver.openInputStream(uri) ?: throw IOException("Brak pliku") }
        // błąd odczytu (dowolny dostawca zdjęć) = zostaje sam numer
        val bitmap = withContext(ThumbDispatcher) {
            runCatching { PhotoLoader.thumbnail(open) ?: PhotoLoader.load(open, THUMB_SIDE) }.getOrNull()
        }
        if (bitmap != null) thumbs[uri] = bitmap.asImageBitmap()
    }
}

private fun otherOwnEdits(state: MainState): Boolean = state.uris.indices.any {
    it != state.index &&
        state.isIndividual(it)
}

@Composable
private fun SeriesThumb(state: MainState, i: Int, image: ImageBitmap?, onSelect: (Int) -> Unit) {
    val current = i == state.index
    val own = state.isIndividual(i)
    val cd = stringResource(if (own) R.string.series_thumb_own_cd else R.string.series_thumb_cd, i + 1, state.uris.size)
    val colors = MaterialTheme.colorScheme
    val number = if (own) "${i + 1}✎" else "${i + 1}"
    Surface(
        onClick = { if (!current) onSelect(i) },
        enabled = !state.busy,
        shape = MaterialTheme.shapes.small,
        color = if (current) colors.primaryContainer else colors.surfaceContainerHighest,
        border = if (current) BorderStroke(SelectedBorder, colors.primary) else null,
        modifier = Modifier.size(ThumbSize).semantics {
            contentDescription = cd
            selected = current
            role = Role.Tab
        }
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (image != null) {
                Image(image, null, Modifier.fillMaxSize().testTag("series-thumb"), contentScale = ContentScale.Crop)
                Text(
                    number,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    modifier = Modifier.align(Alignment.BottomEnd)
                        .background(Color.Black.copy(alpha = LABEL_ALPHA), MaterialTheme.shapes.extraSmall)
                        .padding(horizontal = 4.dp)
                )
            } else {
                Text(
                    number,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (current) FontWeight.Bold else FontWeight.Normal,
                    color = if (current) colors.onPrimaryContainer else colors.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ScopeAllDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.series_scope_all_confirm_title)) },
        text = { Text(stringResource(R.string.series_scope_all_confirm_text)) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.scope_apply_all_ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.preset_cancel)) } }
    )
}
