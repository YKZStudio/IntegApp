package io.integapp.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private enum class CatalogFilter(@get:androidx.annotation.StringRes val label: Int) {
    All(R.string.all), Available(R.string.catalog_available), Installed(R.string.catalog_installed)
}

@Composable
internal fun CatalogScreen(model: LibraryModel, onPick: () -> Unit, modifier: Modifier) {
    var showImport by rememberSaveable { mutableStateOf(false) }
    var address by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(CatalogFilter.All) }
    val apps = model.apps
    val catalog = model.catalogApps
    val installed = remember(apps) { apps.map { it.id }.toSet() }
    val visible = remember(catalog, installed, query, filter) {
        val term = query.trim()
        catalog.filter { app ->
            val matchesFilter = when (filter) {
                CatalogFilter.All -> true
                CatalogFilter.Available -> app.id !in installed
                CatalogFilter.Installed -> app.id in installed
            }
            matchesFilter && (app.name.contains(term, ignoreCase = true) ||
                app.id.contains(term, ignoreCase = true) || app.description.contains(term, ignoreCase = true))
        }
    }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = RoundedCornerShape(32.dp)
            ) {
                Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text(stringResource(R.string.catalog), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.SemiBold)
                    Button(onClick = { showImport = true }, enabled = !model.busy) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(stringResource(R.string.catalog_import), Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
        if (catalog.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedTextField(
                        value = query, onValueChange = { query = it.take(100) },
                        modifier = Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text(stringResource(R.string.catalog_search)) },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        shape = RoundedCornerShape(20.dp)
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CatalogFilter.entries.forEach { entry ->
                            FilterChip(filter == entry, onClick = { filter = entry }, label = { Text(stringResource(entry.label)) })
                        }
                    }
                }
            }
        }
        if (visible.isEmpty()) {
            item {
                val title = when {
                    catalog.isEmpty() -> stringResource(R.string.catalog_empty)
                    query.isNotBlank() -> stringResource(R.string.catalog_no_results)
                    filter == CatalogFilter.Installed -> stringResource(R.string.catalog_none_installed)
                    else -> stringResource(R.string.catalog_all_installed)
                }
                Surface(
                    Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(title, style = MaterialTheme.typography.titleMedium)
                        if (catalog.isEmpty()) {
                            Text(stringResource(R.string.catalog_empty_help),
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        items(visible, key = { it.id }) { app ->
            CatalogCard(app, app.id in installed, model.busy) { model.install(app) }
        }
    }
    if (showImport) {
        val canImportLink = !model.busy && address.isNotBlank()
        val importLink = {
            model.importCatalog(address)
            showImport = false
        }
        AlertDialog(
            onDismissRequest = { showImport = false },
            title = { Text(stringResource(R.string.catalog_import)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    FilledTonalButton(
                        onClick = {
                            showImport = false
                            onPick()
                        },
                        enabled = !model.busy,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(stringResource(R.string.catalog_pick_file)) }
                    OutlinedTextField(
                        value = address, onValueChange = { address = it.take(2048) },
                        label = { Text(stringResource(R.string.catalog_link)) },
                        placeholder = { Text("https://…/catalog.json") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = { if (canImportLink) importLink() }),
                        modifier = Modifier.fillMaxWidth(), singleLine = true
                    )
                }
            },
            confirmButton = { TextButton(onClick = importLink, enabled = canImportLink) { Text(stringResource(R.string.catalog_import_link)) } },
            dismissButton = { TextButton(onClick = { showImport = false }) { Text(stringResource(R.string.cancel)) } }
        )
    }
}

@Composable
private fun CatalogCard(app: CatalogApp, installed: Boolean, busy: Boolean, onInstall: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(
                    modifier = Modifier.size(48.dp), shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(app.name.take(1).uppercase(), style = MaterialTheme.typography.titleMedium)
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(app.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(app.id, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (app.description.isNotBlank()) Text(app.description, style = MaterialTheme.typography.bodyMedium)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.app_version, app.version), style = MaterialTheme.typography.labelMedium)
                    Text(remember(app.url) { catalogUrl(app.url).host }, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (installed) {
                    Text(stringResource(R.string.catalog_installed), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                } else {
                    FilledTonalButton(onClick = onInstall, enabled = !busy) { Text(stringResource(R.string.catalog_review_install)) }
                }
            }
        }
    }
}
