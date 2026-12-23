package io.integapp.android

import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class LogSource(@get:androidx.annotation.StringRes val label: Int) {
    All(R.string.all), Install(R.string.log_install), Debug(R.string.debug)
}

@Composable
internal fun DeveloperScreen(model: LibraryModel, modifier: Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val events by model.host.events.collectAsState()
    val installs = model.installHistory
    val apps = model.apps
    var source by rememberSaveable { mutableStateOf(LogSource.All) }
    var instance by rememberSaveable { mutableStateOf<String?>(null) }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var confirm by rememberSaveable { mutableStateOf(false) }
    var diagnostics by rememberSaveable { mutableStateOf(false) }
    var exportText by rememberSaveable { mutableStateOf<String?>(null) }

    val includeDebug = source != LogSource.Install
    val activeInstance = instance.takeIf { includeDebug }
    val includeInstall = source != LogSource.Debug && activeInstance == null
    val app = apps.firstOrNull { it.instance == activeInstance }
    val sources = remember(apps, events, context) {
        buildMap {
            apps.forEach { put(it.instance, "${it.name} · ${it.id}") }
            events.forEach { event ->
                event.instance?.let { putIfAbsent(it, context.getString(R.string.uninstalled_source, event.detail.substringBefore(" · "))) }
            }
        }
    }
    val scoped = remember(events, installs, includeDebug, includeInstall, activeInstance) {
        val debug = if (includeDebug) events.filter { activeInstance == null || it.instance == activeInstance } else emptyList()
        mergeLogEvents(debug, if (includeInstall) installs else emptyList())
    }
    val categories = remember(scoped) { scoped.map { it.event }.distinct().sorted() }
    val activeCategory = category?.takeIf { it in categories }
    val text = remember(scoped, query, activeCategory) { logText(scoped, activeCategory, query) }

    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        val snapshot = exportText
        exportText = null
        if (uri?.scheme == "content" && snapshot != null) scope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    val stream = context.contentResolver.openOutputStream(uri, "wt") ?: error("Could not open output stream")
                    stream.bufferedWriter(Charsets.UTF_8).use { it.write(snapshot) }
                }.isSuccess
            }
            Toast.makeText(context, if (saved) R.string.log_exported else R.string.log_export_failed, Toast.LENGTH_SHORT).show()
        }
    }

    Column(
        modifier.verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 124.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        PageHeader(title = stringResource(R.string.developer_tab), kicker = versionKicker())
        DeveloperOptions(model.host)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.logs), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            MetaChip(stringResource(R.string.log_event_count, scoped.size), mono = true)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LogSource.entries.forEach { option ->
                FilterChip(
                    selected = source == option,
                    onClick = {
                        source = option
                        category = null
                    },
                    label = { Text(stringResource(option.label)) }
                )
            }
        }
        if (includeDebug) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val allApps = stringResource(R.string.log_all_apps)
                LogFilter(allApps, sources[activeInstance] ?: allApps, sources) {
                    instance = it
                    category = null
                }
                val allCategories = stringResource(R.string.log_all_categories)
                LogFilter(allCategories, activeCategory ?: allCategories, categories.associateWith { it }) {
                    category = it
                }
            }
        }
        OutlinedTextField(query, { query = it.take(100) }, singleLine = true,
            label = { Text(stringResource(R.string.log_search)) }, modifier = Modifier.fillMaxWidth())
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            FilledTonalButton({
                exportText = text
                export.launch("IntegApp-logs.txt")
            }, enabled = text.isNotEmpty()) { Text(stringResource(R.string.log_export)) }
            TextButton({ diagnostics = true }) { Text(stringResource(R.string.log_info)) }
            TextButton({ confirm = true }, enabled = scoped.isNotEmpty()) { Text(stringResource(R.string.log_clear)) }
        }
        Surface(
            Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            if (text.isEmpty()) {
                Text(if (scoped.isEmpty()) stringResource(R.string.log_empty) else stringResource(R.string.log_no_results),
                    Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Box(Modifier.horizontalScroll(rememberScrollState())) {
                    SelectionContainer(Modifier.padding(16.dp)) {
                        Text(text, style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace, softWrap = false)
                    }
                }
            }
        }
    }

    if (diagnostics) AlertDialog(
        onDismissRequest = { diagnostics = false },
        title = { Text(stringResource(R.string.log_info)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Android API ${Build.VERSION.SDK_INT}")
                app?.let {
                    Text(it.id)
                    Text(stringResource(R.string.log_package_format, it.format, it.entry))
                    val labels = model.store.grants(it).joinToString { grant -> context.getString(grant.label) }
                    val none = stringResource(R.string.none)
                    Text(stringResource(R.string.log_enabled_permissions, labels.ifEmpty { none }))
                }
            }
        },
        confirmButton = { TextButton({ diagnostics = false }) { Text(stringResource(R.string.close)) } }
    )
    if (confirm) {
        val target = when {
            activeInstance != null -> stringResource(R.string.log_scope_app)
            includeDebug && includeInstall -> stringResource(R.string.log_scope_all)
            includeDebug -> stringResource(R.string.log_scope_debug)
            else -> stringResource(R.string.log_scope_install)
        }
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(R.string.log_confirm_clear)) },
            text = { Text(stringResource(R.string.log_clear_description, target)) },
            confirmButton = { TextButton({
                if (includeDebug) model.host.clear(activeInstance)
                if (includeInstall) model.clearInstallHistory()
                if (app == null) instance = null
                category = null
                confirm = false
            }) { Text(stringResource(R.string.clear)) } },
            dismissButton = { TextButton({ confirm = false }) { Text(stringResource(R.string.cancel)) } }
        )
    }
}

@Composable
private fun LogFilter(label: String, selected: String, options: Map<String, String>, onSelect: (String?) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        TextButton({ expanded = true }) { Text(selected) }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(text = { Text(label) }, onClick = { expanded = false; onSelect(null) })
            options.forEach { (key, name) ->
                DropdownMenuItem(text = { Text(name) }, onClick = { expanded = false; onSelect(key) })
            }
        }
    }
}

@Composable
private fun DeveloperOptions(host: HostState) {
    val tools by host.developerTools.collectAsState()
    SettingsPanel(stringResource(R.string.developer_options)) {
        DeveloperSwitch(
            stringResource(R.string.settings_developer),
            stringResource(R.string.settings_developer_help),
            checked = true,
            onChange = host::setDeveloperMode
        )
        HorizontalDivider()
        DeveloperSwitch(stringResource(R.string.dev_show_touches), stringResource(R.string.dev_show_touches_help), tools.showTouches) {
            host.setDeveloperTools(host.developerTools.value.copy(showTouches = it))
        }
        DeveloperSwitch(stringResource(R.string.dev_pointer), stringResource(R.string.dev_pointer_help), tools.pointerLocation) {
            host.setDeveloperTools(host.developerTools.value.copy(pointerLocation = it))
        }
        HorizontalDivider()
        Text(stringResource(R.string.dev_drawing), style = MaterialTheme.typography.titleMedium)
        DeveloperSwitch(stringResource(R.string.dev_surface_updates), stringResource(R.string.dev_surface_updates_help), tools.showDraws) {
            host.setDeveloperTools(host.developerTools.value.copy(showDraws = it))
        }
        DeveloperSwitch(
            stringResource(R.string.developer_borders),
            stringResource(R.string.developer_borders_help),
            tools.layoutBorders
        ) { host.setDeveloperTools(host.developerTools.value.copy(layoutBorders = it)) }
        AnimationScale(stringResource(R.string.dev_window_scale), tools.windowScale) {
            host.setDeveloperTools(host.developerTools.value.copy(windowScale = it))
        }
        AnimationScale(stringResource(R.string.dev_transition_scale), tools.transitionScale) {
            host.setDeveloperTools(host.developerTools.value.copy(transitionScale = it))
        }
        AnimationScale(stringResource(R.string.dev_animator_scale), tools.animatorScale) {
            host.setDeveloperTools(host.developerTools.value.copy(animatorScale = it))
        }
        HorizontalDivider()
        DeveloperSwitch(
            stringResource(R.string.developer_debugger),
            stringResource(R.string.developer_debugger_help),
            tools.scriptDebugger
        ) { host.setDeveloperTools(host.developerTools.value.copy(scriptDebugger = it)) }
        DebugButtonSettings(host)
    }
}

@Composable
private fun DeveloperSwitch(title: String, description: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().layoutOutline().toggleable(checked, role = Role.Switch, onValueChange = onChange),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(description, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked, onCheckedChange = null)
    }
}


@Composable
private fun AnimationScale(title: String, scale: Float, onChange: (Float) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    fun label(value: Float): String = if (value == 0f) "0×" else "${value.toString().removeSuffix(".0")}×"
    Row(Modifier.fillMaxWidth().layoutOutline(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Box {
            TextButton(onClick = { expanded = true }) { Text(label(scale)) }
            DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
                for (value in listOf(0f, .5f, 1f, 1.5f, 2f, 5f, 10f)) {
                    DropdownMenuItem(text = { Text(label(value)) }, onClick = {
                        expanded = false
                        onChange(value)
                    })
                }
            }
        }
    }
}
