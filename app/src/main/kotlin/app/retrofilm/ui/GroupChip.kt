package app.retrofilm.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.retrofilm.R

private val DotSize = 6.dp
private val DotGap = 6.dp

/** Chip grupy suwaków; kropka (dla TalkBack „zmienione”) pokazuje, że w grupie coś ustawiono. */
@Composable
internal fun GroupChip(label: Int, selected: Boolean, changed: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(DotGap),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(label))
                if (changed) {
                    val cd = stringResource(R.string.group_changed_cd)
                    Box(
                        Modifier.size(DotSize).background(MaterialTheme.colorScheme.primary, CircleShape)
                            .semantics { contentDescription = cd }
                    )
                }
            }
        }
    )
}
