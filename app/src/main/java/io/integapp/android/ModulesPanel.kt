package io.integapp.android

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

private const val IntegAppRepository = "https://github.com/YKZStudio/IntegApp"

@Composable
internal fun ModulesPanel(modules: Modules, onImport: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val entries by modules.entries.collectAsState()
    var removal by rememberSaveable { mutableStateOf<String?>(null) }
    SettingsPanel(stringResource(R.string.modules_title)) {
        Text(stringResource(R.string.modules_help), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        FilledTonalButton(onClick = onImport) { Text(stringResource(R.string.module_import)) }
        for (entry in entries) {
            val def = entry.definition
            Hairline()
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(def.name, style = MaterialTheme.typography.titleMedium)
                    val targets = listOfNotNull("IntegApp".takeIf { def.host != null }) +
                        def.apps.map { "${it.id} ${it.version}" }
                    Text(
                        targets.joinToString(", "),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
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
    val colors = MaterialTheme.colorScheme
    val uri = LocalUriHandler.current
    SettingsPanel(stringResource(R.string.about_title)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Image(
                painter = painterResource(R.drawable.ic_integapp),
                contentDescription = null,
                modifier = Modifier.size(40.dp).clip(RoundedCornerShape(12.dp))
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("IntegApp", style = MaterialTheme.typography.titleMedium)
                Text(
                    "${BuildVersion.name} · ${stringResource(if (BuildVersion.isTest) R.string.version_test_short else R.string.version_stable_short)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }
        }
        Hairline()
        Text("Copyright © 2026 YKZStudio", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        TextButton(onClick = { uri.openUri(IntegAppRepository) }, modifier = Modifier.padding(start = 0.dp)) {
            Text("GitHub · YKZStudio/IntegApp")
        }
        Text(stringResource(R.string.about_font), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
    }
}
