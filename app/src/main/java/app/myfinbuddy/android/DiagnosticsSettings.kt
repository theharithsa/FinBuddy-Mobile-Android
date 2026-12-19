package app.myfinbuddy.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
internal fun AndroidDiagnosticsSetting(vm: BuddyModel) {
    val diagnostics = vm.diagnostics
    val enabled by diagnostics.enabled.collectAsStateWithLifecycle()
    Panel {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("Usage diagnostics", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Share app activity and SMS import outcomes with Dynatrace. Original texts and expense details stay out of diagnostics.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = enabled,
                onCheckedChange = diagnostics::setEnabled,
                modifier = Modifier.semantics { contentDescription = "Usage diagnostics" }
            )
        }
    }
}
