package app.retrofilm.feature.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FilterVintage
import androidx.compose.material.icons.outlined.HdrOn
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import app.retrofilm.core.ui.ThemeMode

/** Grupa ustawień otwierana z listy głównej; każda mieści się na jednym ekranie. */
enum class SettingsGroup(@StringRes val title: Int, val icon: ImageVector) {
    Appearance(R.string.settings_section_appearance, Icons.Outlined.Palette),
    Photos(R.string.settings_group_photos, Icons.Outlined.Image),
    Backup(R.string.settings_section_backup, Icons.Outlined.Save),
    Updates(R.string.settings_group_updates, Icons.Outlined.SystemUpdate),
    Diagnostics(R.string.settings_section_diagnostics, Icons.Outlined.Timer),
    About(R.string.settings_group_about, Icons.Outlined.Info);

    val tag: String get() = "settings-group-${name.lowercase()}"
}

/** Lista główna: grupy, które mają co pokazać, i wejście do filmów. */
internal fun LazyListScope.groupList(
    state: SettingsUiState,
    onOpenGroup: (SettingsGroup) -> Unit,
    onOpenFilters: () -> Unit
) {
    groupItem(SettingsGroup.Appearance, onOpenGroup) { stringResource(R.string.settings_group_appearance_hint) }
    if (state.defaultHdrFromPhoto != null || state.frameOutward != null) {
        groupItem(SettingsGroup.Photos, onOpenGroup) { stringResource(R.string.settings_group_photos_hint) }
    }
    item {
        NavRow(
            title = stringResource(R.string.settings_section_filters),
            subtitle = stringResource(R.string.settings_filters_subtitle),
            icon = { Icon(Icons.Outlined.FilterVintage, contentDescription = null) },
            onClick = onOpenFilters
        )
    }
    if (state.tools != null) {
        groupItem(SettingsGroup.Backup, onOpenGroup) { stringResource(R.string.settings_group_backup_hint) }
    }
    groupItem(SettingsGroup.Updates, onOpenGroup) {
        val found = state.update.status as? UpdateStatus.Available
        stringResource(
            if (found != null) R.string.settings_group_updates_new else R.string.settings_group_updates_hint,
            found?.version ?: state.versionName
        )
    }
    if (state.tools != null) {
        groupItem(SettingsGroup.Diagnostics, onOpenGroup) { stringResource(R.string.settings_group_diagnostics_hint) }
    }
    groupItem(SettingsGroup.About, onOpenGroup) { stringResource(R.string.settings_group_about_hint) }
}

private fun LazyListScope.groupItem(
    group: SettingsGroup,
    onOpen: (SettingsGroup) -> Unit,
    hint: @Composable () -> String
) = item {
    NavRow(
        title = stringResource(group.title),
        subtitle = hint(),
        icon = { Icon(group.icon, contentDescription = null) },
        onClick = { onOpen(group) },
        modifier = Modifier.testTag(group.tag)
    )
}

internal fun LazyListScope.appearanceSection(
    state: SettingsUiState,
    onThemeModeChange: (ThemeMode) -> Unit,
    onDynamicColorChange: (Boolean) -> Unit
) {
    state.themeMode?.let { mode -> item { ThemeModeRow(mode, onThemeModeChange) } }
    if (state.dynamicColorSupported) {
        item { DynamicColorRow(state.dynamicColor, onDynamicColorChange) }
    }
}

internal fun LazyListScope.photosSection(
    state: SettingsUiState,
    onDefaultHdrChange: (Boolean) -> Unit,
    onFrameOutwardChange: (Boolean) -> Unit
) {
    state.frameOutward?.let { outward -> item { FrameModeRow(outward, onFrameOutwardChange) } }
    state.defaultHdrFromPhoto?.let { hdr ->
        item {
            SwitchRow(
                checked = hdr,
                onChange = onDefaultHdrChange,
                title = R.string.settings_hdr_default,
                subtitle = R.string.settings_hdr_default_subtitle,
                modifier = Modifier.testTag("settings-hdr-default"),
                icon = { Icon(Icons.Outlined.HdrOn, contentDescription = null) }
            )
        }
    }
}

internal fun LazyListScope.aboutSection(versionName: String, onOpenLicense: (ThirdPartyLicense) -> Unit) {
    item { InfoRow(Icons.Outlined.Info, stringResource(R.string.settings_version), versionName) }
    item { InfoRow(Icons.Outlined.Lock, stringResource(R.string.settings_section_privacy), privacyNote()) }
    item { SectionHeader(stringResource(R.string.settings_section_licenses)) }
    items(ThirdPartyLicense.entries, key = { it.name }) { lic ->
        NavRow(
            title = stringResource(lic.title),
            subtitle = "${lic.author} · ${lic.license}",
            icon = { Icon(Icons.Outlined.Description, contentDescription = null) },
            onClick = { onOpenLicense(lic) },
            clickLabel = stringResource(R.string.settings_show_license)
        )
    }
}

@Composable
private fun privacyNote() = stringResource(R.string.settings_privacy_note)

@Composable
private fun InfoRow(icon: ImageVector, title: String, text: String) = ListItem(
    modifier = Modifier.semantics(mergeDescendants = true) {},
    headlineContent = { Text(title) },
    supportingContent = { Text(text) },
    leadingContent = { Icon(icon, contentDescription = null) },
    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.background)
)
