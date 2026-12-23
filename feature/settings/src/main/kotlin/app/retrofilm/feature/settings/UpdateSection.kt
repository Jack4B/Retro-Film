package app.retrofilm.feature.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Update
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** Dlaczego aktualizacja się nie udała; [text] mówi też, co zrobić. */
enum class UpdateFailure(@StringRes val text: Int) {
    Network(R.string.update_fail_network),
    Checksum(R.string.update_fail_checksum),
    Storage(R.string.update_fail_storage),
    Permission(R.string.update_fail_permission),
    Install(R.string.update_fail_install)
}

/** Przebieg aktualizacji aplikacji: sprawdzenie → pobranie → systemowe okno instalacji. */
sealed interface UpdateStatus {
    data object Idle : UpdateStatus
    data object Checking : UpdateStatus
    data object UpToDate : UpdateStatus

    /** [reinstall] = zainstalowana kopia ma inny podpis, więc system nie przyjmie aktualizacji. */
    data class Available(val version: String, val megabytes: Int, val notes: String, val reinstall: Boolean) :
        UpdateStatus

    data class Downloading(val version: String, val percent: Int) : UpdateStatus
    data object Installing : UpdateStatus
    data class Failed(val reason: UpdateFailure) : UpdateStatus
}

@Immutable
data class UpdateUiState(
    val status: UpdateStatus = UpdateStatus.Idle,
    val auto: Boolean = false,
    val testing: Boolean = false
)

@Immutable
data class UpdateActions(
    val onCheck: () -> Unit = {},
    val onInstall: () -> Unit = {},
    val onCancel: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onOpenReleases: () -> Unit = {},
    val onAutoChange: (Boolean) -> Unit = {},
    val onTestingChange: (Boolean) -> Unit = {}
)

internal fun LazyListScope.updateSection(version: String, state: UpdateUiState, actions: UpdateActions) {
    item { UpdateCard(version, state.status, actions) }
    item {
        SwitchRow(
            checked = state.auto,
            onChange = actions.onAutoChange,
            title = R.string.update_auto,
            subtitle = R.string.update_auto_subtitle,
            modifier = Modifier.testTag("update-auto"),
            icon = { Icon(Icons.Outlined.Update, contentDescription = null) }
        )
    }
    item {
        SwitchRow(
            checked = state.testing,
            onChange = actions.onTestingChange,
            title = R.string.update_testing,
            subtitle = R.string.update_testing_subtitle,
            modifier = Modifier.testTag("update-testing"),
            icon = { Icon(Icons.Outlined.Science, contentDescription = null) }
        )
    }
}

/** Zainstalowana wersja, stan i jedno działanie, które ma teraz sens. */
@Composable
private fun UpdateCard(version: String, status: UpdateStatus, actions: UpdateActions) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(stringResource(R.string.update_installed, version), style = MaterialTheme.typography.bodyLarge)
        Text(
            statusText(status),
            style = MaterialTheme.typography.bodyMedium,
            color = if (status is UpdateStatus.Failed) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.padding(top = 4.dp).testTag("update-status").semantics {
                // procenty pobierania nie są odczytywane przy każdej zmianie
                if (status !is UpdateStatus.Downloading) liveRegion = LiveRegionMode.Polite
            }
        )
        if (status is UpdateStatus.Available && status.notes.isNotEmpty()) {
            Text(
                status.notes,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
        if (status is UpdateStatus.Downloading) {
            LinearProgressIndicator(
                progress = { status.percent / PERCENT },
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
            )
        }
        UpdateButton(status, actions, Modifier.padding(top = 12.dp).heightIn(min = 48.dp).testTag("update-action"))
    }
}

@Composable
private fun UpdateButton(status: UpdateStatus, actions: UpdateActions, modifier: Modifier) = when (status) {
    is UpdateStatus.Available -> Button(
        onClick = if (status.reinstall) actions.onOpenReleases else actions.onInstall,
        modifier = modifier
    ) { Text(stringResource(if (status.reinstall) R.string.update_open_page else R.string.update_install)) }

    is UpdateStatus.Downloading -> OutlinedButton(onClick = actions.onCancel, modifier = modifier) {
        Text(stringResource(R.string.update_cancel))
    }

    // okno systemu można zamknąć bez odpowiedzi, więc instalację da się wywołać jeszcze raz
    UpdateStatus.Installing -> OutlinedButton(onClick = actions.onRetry, modifier = modifier) {
        Text(stringResource(R.string.update_retry))
    }

    is UpdateStatus.Failed -> Button(onClick = actions.onRetry, modifier = modifier) {
        Text(stringResource(R.string.update_retry))
    }

    else -> OutlinedButton(
        onClick = actions.onCheck,
        enabled = status == UpdateStatus.Idle || status == UpdateStatus.UpToDate,
        modifier = modifier
    ) { Text(stringResource(R.string.update_check)) }
}

@Composable
private fun statusText(status: UpdateStatus): String = when (status) {
    UpdateStatus.Idle -> stringResource(R.string.update_idle)

    UpdateStatus.Checking -> stringResource(R.string.update_checking)

    UpdateStatus.UpToDate -> stringResource(R.string.update_none)

    is UpdateStatus.Available -> stringResource(
        if (status.reinstall) R.string.update_reinstall else R.string.update_available,
        status.version,
        status.megabytes
    )

    is UpdateStatus.Downloading -> stringResource(R.string.update_downloading, status.version, status.percent)

    UpdateStatus.Installing -> stringResource(R.string.update_installing)

    is UpdateStatus.Failed -> stringResource(status.reason.text)
}

private const val PERCENT = 100f
