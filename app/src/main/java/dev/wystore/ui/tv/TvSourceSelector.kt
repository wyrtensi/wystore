package dev.wystore.ui.tv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import androidx.tv.material3.Text
import dev.wystore.R
import dev.wystore.data.AppSourceChoice
import dev.wystore.data.ManagedSource
import dev.wystore.ui.components.HubTag
import dev.wystore.ui.components.sourceDisplayName
import dev.wystore.ui.components.sourceTint
import androidx.compose.material3.MaterialTheme as M3Theme

/**
 * TV source selector matching the phone's `AppSourceSelector` segmented pill look inside a calm
 * Wy Hub container so source switching is visually distinct from primary Install/Update actions.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalTvMaterial3Api::class)
@Composable
fun TvSourceSelector(
    choices: List<AppSourceChoice>,
    preview: ManagedSource,
    managed: ManagedSource?,
    onChoose: (AppSourceChoice) -> Unit
) {
    if (choices.size < 2) return
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = M3Theme.shapes.large,
        colors = SurfaceDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
        border = tvPanelBorder()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = stringResource(R.string.source_choose),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                managed?.let { managedSource ->
                    val managedName = sourceDisplayName(managedSource.name)
                    HubTag(
                        text = stringResource(R.string.source_managed, managedName),
                        tint = sourceTint(managedName)
                    )
                }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                choices.forEach { choice ->
                    val name = sourceDisplayName(choice.source.name)
                    TvFilterChip(
                        label = name,
                        selected = choice.source == preview,
                        onClick = { onChoose(choice) }
                    )
                }
            }
        }
    }
}
