package io.integapp.android

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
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
    val context = LocalContext.current
    var showSupport by rememberSaveable { mutableStateOf(false) }
    SettingsPanel(stringResource(R.string.about_title)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            LauncherMark(40)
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
        FilledTonalButton(onClick = {
            runCatching { uri.openUri(IntegAppRepository) }.onFailure {
                Toast.makeText(context, R.string.repository_open_failed, Toast.LENGTH_SHORT).show()
            }
        }, modifier = Modifier.fillMaxWidth()) {
            Icon(painterResource(R.drawable.ic_github), contentDescription = null, modifier = Modifier.size(20.dp))
            Text(stringResource(R.string.github_project), Modifier.padding(start = 8.dp))
        }
        FilledTonalButton(onClick = { showSupport = true }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Filled.Favorite, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(stringResource(R.string.support_development), Modifier.padding(start = 8.dp))
        }
        Text(stringResource(R.string.about_font), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
    }
    if (showSupport) AlertDialog(
        onDismissRequest = { showSupport = false },
        title = { Text(stringResource(R.string.support_development)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                WalletAddress("TRON", "TGyEaQL1rLVWzzscUTaEPznyguy1ZEGRku")
                Hairline()
                WalletAddress("GasFree", "TVnJdBWDd7L3J13ukYJai3A4Ercf2qqmp2")
            }
        },
        confirmButton = {
            TextButton(onClick = { showSupport = false }) { Text(stringResource(R.string.close)) }
        }
    )
}

@Composable
private fun WalletAddress(network: String, address: String) {
    val context = LocalContext.current
    Column(Modifier.fillMaxWidth()) {
        Text(network, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        Text(address, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium)
        TextButton(onClick = {
            context.getSystemService(ClipboardManager::class.java)
                .setPrimaryClip(ClipData.newPlainText(network, address))
            if (Build.VERSION.SDK_INT < 33) {
                Toast.makeText(context, R.string.runner_copied, Toast.LENGTH_SHORT).show()
            }
        }, modifier = Modifier.align(Alignment.End)) {
            Text(stringResource(R.string.copy_address, network))
        }
    }
}
