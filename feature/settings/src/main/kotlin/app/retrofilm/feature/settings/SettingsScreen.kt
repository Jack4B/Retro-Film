package app.retrofilm.feature.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.retrofilm.core.ui.ThemeMode

private val MinTouch = 48.dp

/**
 * Ekran Ustawienia (trasa [SettingsRoutes.SETTINGS]): lista grup albo zawartość jednej ([group]). Bezstanowy: stan w
 * [state], akcje przez callbacki; „Wstecz” z grupy obsługuje wywołujący ([onBack]).
 */
@Composable
fun SettingsScreen(
    state: SettingsUiState,
    onBack: () -> Unit,
    onDynamicColorChange: (Boolean) -> Unit,
    onOpenFilters: () -> Unit,
    onOpenLicense: (ThirdPartyLicense) -> Unit,
    modifier: Modifier = Modifier,
    group: SettingsGroup? = null,
    onOpenGroup: (SettingsGroup) -> Unit = {},
    onThemeModeChange: (ThemeMode) -> Unit = {},
    onDefaultHdrChange: (Boolean) -> Unit = {},
    onFrameOutwardChange: (Boolean) -> Unit = {},
    toolsActions: SettingsToolsActions = SettingsToolsActions(),
    updateActions: UpdateActions = UpdateActions()
) {
    state.tools?.let { ToolsDialogs(it, toolsActions) }
    Scaffold(
        modifier = modifier,
        topBar = { SettingsTopBar(stringResource(group?.title ?: R.string.settings_title), onBack) }
    ) { padding ->
        // osobna lista (i jej przewinięcie) dla każdej grupy
        key(group) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    top = padding.calculateTopPadding(),
                    bottom = padding.calculateBottomPadding() + 16.dp
                )
            ) {
                when (group) {
                    null -> groupList(state, onOpenGroup, onOpenFilters)
                    SettingsGroup.Appearance -> appearanceSection(state, onThemeModeChange, onDynamicColorChange)
                    SettingsGroup.Photos -> photosSection(state, onDefaultHdrChange, onFrameOutwardChange)
                    SettingsGroup.Backup -> backupSection(toolsActions)
                    SettingsGroup.Updates -> updateSection(state.versionName, state.update, updateActions)
                    SettingsGroup.Diagnostics -> state.tools?.let { diagnosticsSection(it, toolsActions) }
                    SettingsGroup.About -> aboutSection(state.versionName, onOpenLicense)
                }
            }
        }
    }
}

@Composable
internal fun ThemeModeRow(selected: ThemeMode, onChange: (ThemeMode) -> Unit) {
    val options = listOf(
        ThemeMode.System to R.string.settings_theme_system,
        ThemeMode.Dark to R.string.settings_theme_dark,
        ThemeMode.Light to R.string.settings_theme_light
    )
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(stringResource(R.string.settings_theme), style = MaterialTheme.typography.bodyLarge)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            options.forEachIndexed { index, (mode, label) ->
                SegmentedButton(
                    selected = mode == selected,
                    onClick = { onChange(mode) },
                    shape = SegmentedButtonDefaults.itemShape(index, options.size),
                    modifier = Modifier.heightIn(min = MinTouch)
                ) { Text(stringResource(label)) }
            }
        }
    }
}

@Composable
internal fun FrameModeRow(outward: Boolean, onChange: (Boolean) -> Unit) {
    val options = listOf(
        Triple(true, R.string.settings_frame_outward, "frame-mode-outward"),
        Triple(false, R.string.settings_frame_original, "frame-mode-original")
    )
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(stringResource(R.string.settings_frame_mode), style = MaterialTheme.typography.bodyLarge)
        Text(
            stringResource(
                if (outward) R.string.settings_frame_outward_subtitle else R.string.settings_frame_original_subtitle
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            options.forEachIndexed { index, (value, label, tag) ->
                SegmentedButton(
                    selected = value == outward,
                    onClick = { onChange(value) },
                    shape = SegmentedButtonDefaults.itemShape(index, options.size),
                    modifier = Modifier.heightIn(min = MinTouch).testTag(tag)
                ) { Text(stringResource(label)) }
            }
        }
    }
}

@Composable
internal fun DynamicColorRow(checked: Boolean, onChange: (Boolean) -> Unit) = SwitchRow(
    checked,
    onChange,
    R.string.settings_dynamic_color,
    R.string.settings_dynamic_color_subtitle,
    icon = { Icon(Icons.Outlined.Palette, contentDescription = null) }
)

@Composable
internal fun SwitchRow(
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    @StringRes title: Int,
    @StringRes subtitle: Int,
    modifier: Modifier = Modifier,
    icon: (@Composable () -> Unit)? = null
) {
    val toggleState = stringResource(if (checked) R.string.settings_on else R.string.settings_off)
    ListItem(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = MinTouch)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .semantics { stateDescription = toggleState },
        headlineContent = { Text(stringResource(title)) },
        supportingContent = { Text(stringResource(subtitle)) },
        leadingContent = icon,
        trailingContent = { Switch(checked = checked, onCheckedChange = null) },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.background)
    )
}

@Composable
internal fun NavRow(
    title: String,
    subtitle: String,
    icon: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    clickLabel: String? = null
) {
    val label = clickLabel ?: stringResource(R.string.settings_open)
    ListItem(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = MinTouch)
            .clickable(onClickLabel = label, role = Role.Button, onClick = onClick),
        headlineContent = { Text(title) },
        supportingContent = { Text(subtitle) },
        leadingContent = icon,
        trailingContent = {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
        },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.background)
    )
}

@Composable
internal fun SectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 4.dp)
            .semantics { heading() }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsTopBar(title: String, onBack: () -> Unit) {
    TopAppBar(
        title = { Text(title, modifier = Modifier.semantics { heading() }) },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.settings_back))
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
    )
}
