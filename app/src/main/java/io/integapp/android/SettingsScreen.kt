package io.integapp.android

import android.os.Build
import android.os.SystemClock
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp

@Composable
internal fun SettingsScreen(
    host: HostState,
    modules: Modules,
    services: Map<Service, ServiceState>,
    statusMessage: UiText?,
    modifier: Modifier,
    busy: Boolean,
    onExportBackup: (Boolean) -> Unit,
    onImportBackup: () -> Unit,
    onImportModule: () -> Unit,
    onRefresh: () -> Unit,
    onRequest: (Service) -> Unit,
    onManager: (Service) -> Unit,
    rootBusy: Boolean,
    onRoot: (Boolean) -> Unit,
    onLanguage: (AppLanguage) -> Unit,
    onOpenDeveloper: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val appearance by host.appearance.collectAsState()
    val accent by host.accent.collectAsState()
    val developerMode by host.developerMode.collectAsState()
    val custom by host.customColor.collectAsState()
    val root by host.rootEnabled.collectAsState()
    val language = host.language
    val unlock = remember { DeveloperModeUnlock() }
    var showDeveloperNotice by rememberSaveable { mutableStateOf(false) }
    var fullBackup by rememberSaveable { mutableStateOf(false) }
    var chooseColor by rememberSaveable { mutableStateOf(false) }
    Column(
        modifier.verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 124.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        PageHeader(title = stringResource(R.string.settings), kicker = versionKicker())
        SettingsPanel(stringResource(R.string.settings_language)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppLanguage.entries.forEach { option ->
                    FilterChip(
                        selected = language == option,
                        onClick = { onLanguage(option) },
                        label = { Text(stringResource(option.label)) }
                    )
                }
            }
        }
        SettingsPanel(stringResource(R.string.settings_appearance)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Appearance.entries.forEach { option ->
                    FilterChip(
                        selected = appearance == option,
                        onClick = { host.setAppearance(option) },
                        label = { Text(stringResource(option.label)) }
                    )
                }
            }
            Hairline()
            Text(stringResource(R.string.settings_theme), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeColor.entries.filter { it != ThemeColor.Wallpaper || Build.VERSION.SDK_INT >= 31 }.forEach { option ->
                    FilterChip(
                        selected = accent == option,
                        onClick = { if (option == ThemeColor.Custom) chooseColor = true else host.setAccent(option) },
                        label = { Text(stringResource(option.label)) },
                        leadingIcon = (if (option == ThemeColor.Custom) custom else option.swatch)?.let { swatch ->
                            { Spacer(Modifier.size(14.dp).background(swatch, CircleShape)) }
                        })
                }
            }
        }
        SettingsPanel(stringResource(R.string.backup_title)) {
            Text(stringResource(R.string.backup_help), style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant)
            RestoreItem(stringResource(R.string.backup_full), fullBackup) { fullBackup = it }
            if (fullBackup) Text(stringResource(R.string.backup_full_help), style = MaterialTheme.typography.bodySmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { onExportBackup(fullBackup) }, enabled = !busy) { Text(stringResource(R.string.backup_export)) }
                TextButton(onClick = onImportBackup, enabled = !busy) { Text(stringResource(R.string.backup_import)) }
            }
        }
        SettingsPanel(stringResource(R.string.settings_services)) {
            Text(
                stringResource(R.string.settings_service_help),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant
            )
            Service.entries.forEach { service ->
                val state = services[service] ?: ServiceState.Checking
                Hairline()
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(service.label, style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(state.label), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                    when (state) {
                        ServiceState.PermissionNeeded -> FilledTonalButton({ onRequest(service) }) { Text(stringResource(R.string.settings_request)) }
                        ServiceState.Unavailable -> TextButton({ onManager(service) }) { Text(stringResource(R.string.settings_open_service)) }
                        else -> MetaChip(stringResource(state.label), container = colors.tertiaryContainer, content = colors.onTertiaryContainer)
                    }
                }
            }
            Hairline()
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Root", style = MaterialTheme.typography.titleMedium)
                    if (rootBusy) Text(stringResource(R.string.settings_checking_root), style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(R.string.settings_root_help), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
                Switch(root, onRoot, enabled = !rootBusy,
                    modifier = Modifier.semantics { contentDescription = "Root" })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onRefresh) { Text(stringResource(R.string.settings_refresh)) }
                statusMessage?.let {
                    Text(it.resolve(), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
            }
        }
        ModulesPanel(modules, onImportModule)
        AboutPanel()
        Surface(
            onClick = {
                if (developerMode) {
                    onOpenDeveloper()
                } else if (unlock.tap(SystemClock.elapsedRealtime())) {
                    host.setDeveloperMode(true)
                    showDeveloperNotice = true
                }
            },
            modifier = Modifier.fillMaxWidth(),
            color = colors.surfaceContainerLow,
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, colors.outlineVariant)
        ) {
            Row(
                Modifier.padding(horizontal = 18.dp, vertical = 15.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Kicker(stringResource(R.string.settings_version))
                    Text(
                        BuildVersion.display,
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = FontFamily.Monospace
                    )
                    if (developerMode) {
                        Text(stringResource(R.string.developer_open), style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (BuildVersion.isTest) {
                    MetaChip(
                        stringResource(R.string.version_test_short),
                        container = colors.primaryContainer,
                        content = colors.onPrimaryContainer
                    )
                }
            }
        }
    }
    if (showDeveloperNotice) AlertDialog(
        onDismissRequest = { showDeveloperNotice = false },
        title = { Text(stringResource(R.string.settings_developer_enabled)) },
        text = { Text(stringResource(R.string.developer_unlocked_help)) },
        confirmButton = {
            TextButton(onClick = {
                showDeveloperNotice = false
                onOpenDeveloper()
            }) { Text(stringResource(R.string.developer_open)) }
        },
        dismissButton = {
            TextButton(onClick = { showDeveloperNotice = false }) { Text(stringResource(R.string.close)) }
        }
    )
    if (chooseColor) CustomColorDialog(
        initial = custom,
        onDismiss = { chooseColor = false },
        onSave = { host.setCustomColor(it); chooseColor = false }
    )
}

internal class DeveloperModeUnlock {
    private var previousTap = 0L
    private var tapCount = 0

    fun tap(elapsedMillis: Long): Boolean {
        if (elapsedMillis - previousTap > 2_000) tapCount = 0
        previousTap = elapsedMillis
        if (++tapCount < 7) return false
        tapCount = 0
        return true
    }
}
