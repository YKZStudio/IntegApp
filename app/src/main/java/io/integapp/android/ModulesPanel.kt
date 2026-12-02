package io.integapp.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

private const val IntegAppRepository = "https://github.com/YKZStudio/IntegApp"

@Composable
internal fun ModulesPanel(modules: Modules, onImport: () -> Unit) {
    val entries by modules.entries.collectAsState()
    var removal by rememberSaveable { mutableStateOf<String?>(null) }
    SettingsPanel(stringResource(R.string.modules_title)) {
        Text(stringResource(R.string.modules_help), style = MaterialTheme.typography.bodySmall)
        FilledTonalButton(onClick = onImport) { Text(stringResource(R.string.module_import)) }
        for (entry in entries) {
            val def = entry.definition
            HorizontalDivider()
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(def.name, style = MaterialTheme.typography.titleSmall)
                    val targets = listOfNotNull("IntegApp".takeIf { def.host != null }) +
                        def.apps.map { "${it.id} ${it.version}" }
                    Text(targets.joinToString(", "), style = MaterialTheme.typography.bodySmall)
                }
                Switch(entry.enabled, onCheckedChange = { modules.setEnabled(def.id, it) },
                    modifier = Modifier.semantics { contentDescription = def.name })
            }
            TextButton(onClick = { removal = def.id }) { Text(stringResource(R.string.module_remove)) }
        }
    }
    val candidate = entries.firstOrNull { it.definition.id == removal }
    if (candidate != null) AlertDialog(
        onDismissRequest = { removal = null },
        title = { Text(stringResource(R.string.module_remove_confirm, candidate.definition.name)) },
        confirmButton = {
            TextButton(onClick = { modules.remove(candidate.definition.id); removal = null }) {
                Text(stringResource(R.string.module_remove))
            }
        },
        dismissButton = { TextButton(onClick = { removal = null }) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
internal fun AboutPanel() {
    val uri = LocalUriHandler.current
    SettingsPanel(stringResource(R.string.about_title)) {
        Text("Copyright © 2026 YKZStudio")
        TextButton(onClick = { uri.openUri(IntegAppRepository) }) { Text("GitHub · YKZStudio/IntegApp") }
        Text(stringResource(R.string.about_font), style = MaterialTheme.typography.bodySmall)
    }
}
