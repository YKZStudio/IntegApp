package io.integapp.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

private fun Set<String>.toggle(id: String, checked: Boolean) = if (checked) this + id else this - id

@Composable
internal fun RestoreReview(plan: RestorePlan, cancel: () -> Unit, restore: (RestoreSelection) -> Unit) {
    var selected by remember(plan) { mutableStateOf(plan.defaults.toSet()) }
    var grants by remember(plan) { mutableStateOf(emptySet<String>()) }
    var licenses by remember(plan) { mutableStateOf(emptySet<String>()) }
    var catalog by remember(plan) { mutableStateOf(false) }
    var modules by remember(plan) { mutableStateOf(false) }
    val context = LocalContext.current
    val missingLicense = plan.backup.apps.any {
        it.id in selected && it.id !in plan.targets && it.bundle?.plan?.license != null && it.id !in licenses
    }
    AlertDialog(
        onDismissRequest = cancel,
        title = { Text(stringResource(R.string.backup_review)) },
        text = {
            LazyColumn(Modifier.heightIn(max = 470.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item { Text(stringResource(R.string.backup_warning)) }
                if (plan.backup.catalog.isNotEmpty()) item {
                    RestoreItem(stringResource(R.string.backup_catalog, plan.backup.catalog.size), catalog) { catalog = it }
                }
                if (plan.backup.modules.isNotEmpty()) item {
                    RestoreItem(stringResource(R.string.backup_modules, plan.backup.modules.size), modules) { modules = it }
                    for (module in plan.backup.modules) {
                        val state = stringResource(if (module.enabled) R.string.backup_on else R.string.backup_off)
                        Text("${module.definition.name} · ${module.definition.id} · $state", style = MaterialTheme.typography.bodySmall)
                    }
                }
                items(plan.backup.apps, key = { it.id }) { data ->
                    Hairline()
                    val target = plan.targets[data.id]
                    val bundle = data.bundle
                    val app = target ?: bundle?.plan?.app
                    if (app == null) {
                        Text(stringResource(R.string.backup_missing, data.id, data.version))
                    } else {
                        val label = if (target == null) R.string.backup_install else R.string.backup_app
                        RestoreItem(stringResource(label, app.name, data.values.size), data.id in selected) {
                            selected = selected.toggle(data.id, it)
                            if (!it) {
                                grants = grants - data.id
                                licenses = licenses - data.id
                            }
                        }
                        Text("${data.id} · ${data.version}", style = MaterialTheme.typography.bodySmall)
                        if (app.version != data.version) Text(
                            stringResource(R.string.backup_version_change, data.version, app.version),
                            color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall
                        )
                        if (target == null && app.permissions.isNotEmpty()) {
                            Text(stringResource(R.string.install_permissions, app.permissions.joinToString { context.getString(it.label) }))
                        }
                        if (bundle != null && data.id in selected) {
                            if (target == null) bundle.plan.license?.let { license ->
                                Text(license, style = MaterialTheme.typography.bodySmall)
                                RestoreItem(stringResource(R.string.install_accept_license), data.id in licenses) {
                                    licenses = licenses.toggle(data.id, it)
                                }
                            }
                            if (data.id in plan.grantTargets) {
                                val labels = bundle.grants.joinToString { context.getString(it.label) }
                                val action = if (labels.isEmpty()) stringResource(R.string.backup_revoke)
                                    else stringResource(R.string.backup_grants, labels)
                                RestoreItem(action, data.id in grants) { grants = grants.toggle(data.id, it) }
                            } else if (bundle.plan.app.permissions.isNotEmpty()) {
                                Text(stringResource(R.string.backup_grants_mismatch))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !missingLicense && (selected.isNotEmpty() || catalog || modules), onClick = {
                restore(RestoreSelection(selected, grants, licenses, catalog, modules))
            }) { Text(stringResource(R.string.backup_confirm)) }
        },
        dismissButton = { TextButton(onClick = cancel) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
internal fun RestoreItem(label: String, selected: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(selected, role = Role.Checkbox, onValueChange = onChange)
        .padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Checkbox(selected, onCheckedChange = null)
        Text(label, modifier = Modifier.weight(1f))
    }
}
