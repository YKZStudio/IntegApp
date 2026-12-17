package io.integapp.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

@Composable
internal fun RestoreReview(plan: RestorePlan, cancel: () -> Unit, restore: (Set<String>, Boolean) -> Unit) {
    var chosen by rememberSaveable(plan) { mutableStateOf(plan.defaults) }
    var catalog by rememberSaveable(plan) { mutableStateOf(false) }
    val selected = chosen.toSet()
    AlertDialog(
        onDismissRequest = cancel,
        title = { Text(stringResource(R.string.backup_review)) },
        text = {
            Column(Modifier.heightIn(max = 470.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.backup_warning))
                if (plan.backup.catalog.isNotEmpty()) {
                    RestoreItem(stringResource(R.string.backup_catalog, plan.backup.catalog.size), catalog) { catalog = it }
                }
                for (data in plan.backup.apps) {
                    Hairline()
                    val target = plan.targets[data.id]
                    if (target == null) {
                        Text(stringResource(R.string.backup_missing, data.id, data.version))
                    } else {
                        RestoreItem(stringResource(R.string.backup_app, target.name, data.values.size), data.id in selected) {
                            chosen = if (it) chosen + data.id else chosen - data.id
                        }
                        Text("${data.id} · ${data.version}", style = MaterialTheme.typography.bodySmall)
                        if (target.version != data.version) Text(
                            stringResource(R.string.backup_version_change, data.version, target.version),
                            color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = selected.isNotEmpty() || catalog, onClick = { restore(selected, catalog) }) {
                Text(stringResource(R.string.backup_confirm))
            }
        },
        dismissButton = { TextButton(onClick = cancel) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
private fun RestoreItem(label: String, selected: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(selected, role = Role.Checkbox, onValueChange = onChange)
        .padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Checkbox(selected, onCheckedChange = null)
        Text(label, modifier = Modifier.weight(1f))
    }
}
