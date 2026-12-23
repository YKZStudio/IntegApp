package io.integapp.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private enum class CatalogFilter(@get:androidx.annotation.StringRes val label: Int) {
    All(R.string.all), Available(R.string.catalog_available), Installed(R.string.catalog_installed),
    Updates(R.string.catalog_updates), Official(R.string.catalog_official), Modules(R.string.catalog_modules)
}

@Composable
internal fun CatalogScreen(model: LibraryModel, onPick: () -> Unit, modifier: Modifier) {
    var showImport by rememberSaveable { mutableStateOf(false) }
    var showSubmission by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(CatalogFilter.All) }
    var category by rememberSaveable { mutableStateOf("") }
    val catalog = model.catalogApps
    val modules by model.modules.entries.collectAsState()
    val installed = remember(model.apps, modules) {
        model.apps.associate { "app:${it.id}" to it.version } + modules.associate { "module:${it.definition.id}" to "" }
    }
    val categories = remember(catalog) { catalog.map { it.category }.filter { it.isNotEmpty() }.distinct().sorted() }
    val activeCategory = category.takeIf { it in categories }.orEmpty()
    val visible = remember(catalog, installed, query, filter, activeCategory) {
        catalog.filter { app ->
            val matchesFilter = when (filter) {
                CatalogFilter.All -> true
                CatalogFilter.Available -> app.key !in installed && app.sha256 != null
                CatalogFilter.Installed -> app.key in installed
                CatalogFilter.Updates -> app.hasUpdate(installed[app.key])
                CatalogFilter.Official -> app.official
                CatalogFilter.Modules -> app.isModule
            }
            matchesFilter && (activeCategory.isEmpty() || activeCategory == app.category) && app.matches(query)
        }
    }
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 124.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp)
    ) {
        item(key = "header") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                PageHeader(
                    title = stringResource(R.string.catalog), kicker = stringResource(R.string.catalog_kicker),
                    subtitle = stringResource(R.string.catalog_subtitle, catalog.size)
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { showImport = true }, enabled = !model.busy) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(17.dp))
                        Text(stringResource(R.string.catalog_import), Modifier.padding(start = 6.dp))
                    }
                    FilledTonalButton(onClick = model::checkCatalogUpdates, enabled = !model.busy && catalog.isNotEmpty()) {
                        Text(stringResource(R.string.catalog_check))
                    }
                    TextButton(onClick = { showSubmission = true }, enabled = !model.busy) {
                        Text(stringResource(R.string.catalog_submit))
                    }
                }
            }
        }
        if (model.catalogPending.isNotEmpty()) {
            item(key = "queue") { SectionLabel(stringResource(R.string.catalog_pending, model.catalogPending.size)) }
            items(model.catalogPending, key = { "pending:${it.key}" }) { app ->
                CatalogCard(app, model, installed[app.key], pending = true)
            }
        }
        if (catalog.isNotEmpty()) {
            item(key = "search") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = query, onValueChange = { query = it.take(100) },
                        modifier = Modifier.fillMaxWidth(), singleLine = true,
                        placeholder = { Text(stringResource(R.string.catalog_search_fields)) },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(19.dp)) },
                        shape = RoundedCornerShape(18.dp)
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CatalogFilter.entries.forEach { entry ->
                            FilterChip(filter == entry, onClick = { filter = entry }, label = { Text(stringResource(entry.label)) })
                        }
                    }
                    if (categories.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(listOf("") + categories) { label ->
                            FilterChip(activeCategory == label, onClick = { category = label }, label = {
                                Text(if (label.isEmpty()) stringResource(R.string.catalog_all_categories) else label)
                            })
                        }
                    }
                }
            }
        }
        if (visible.isEmpty()) {
            item(key = "empty") {
                val empty = catalog.isEmpty()
                EmptyNote(
                    stringResource(if (empty) R.string.catalog_empty else R.string.catalog_no_results),
                    if (empty) stringResource(R.string.catalog_empty_help) else null
                )
            }
        }
        items(visible, key = { it.key }) { app -> CatalogCard(app, model, installed[app.key]) }
    }
    if (showImport) CatalogImport(model, onPick) { showImport = false }
    var draft by remember { mutableStateOf("") }
    if (showSubmission) AlertDialog(
        onDismissRequest = { showSubmission = false },
        title = { Text(stringResource(R.string.catalog_submit)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.catalog_submit_help))
                OutlinedTextField(
                    value = draft, onValueChange = { if (it.length <= SUBMISSION_LIMIT) draft = it },
                    label = { Text(stringResource(R.string.catalog_entry_json)) }, minLines = 4, maxLines = 9
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { model.submitCatalog(draft); showSubmission = false }, enabled = !model.busy && draft.isNotBlank()) {
                Text(stringResource(R.string.catalog_queue))
            }
        },
        dismissButton = { TextButton(onClick = { showSubmission = false }) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
private fun CatalogImport(model: LibraryModel, onPick: () -> Unit, close: () -> Unit) {
    var address by rememberSaveable { mutableStateOf("") }
    val canImportLink = !model.busy && address.isNotBlank()
    val importLink = { model.importCatalog(address); close() }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(stringResource(R.string.catalog_import)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                FilledTonalButton(onClick = { close(); onPick() }, enabled = !model.busy, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.catalog_pick_file))
                }
                OutlinedTextField(
                    value = address, onValueChange = { address = it.take(2048) },
                    label = { Text(stringResource(R.string.catalog_link)) },
                    placeholder = { Text("https://…/catalog.json") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { if (canImportLink) importLink() }),
                    modifier = Modifier.fillMaxWidth(), singleLine = true
                )
                Text(stringResource(R.string.catalog_source_help), style = MaterialTheme.typography.bodySmall)
                model.catalogSources.forEach { source ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(source.substringBefore('?'), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = { model.forgetCatalogSource(source) }, enabled = !model.busy) {
                            Text(stringResource(R.string.catalog_forget))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = importLink, enabled = canImportLink) { Text(stringResource(R.string.catalog_import_link)) } },
        dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
private fun CatalogCard(app: CatalogApp, model: LibraryModel, installed: String?, pending: Boolean = false) {
    var expanded by remember(app) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val update = app.hasUpdate(installed)
    SurfaceCard(tonal = pending) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MonogramBadge(app.name, 44)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(app.name, style = MaterialTheme.typography.titleMedium)
                Text(app.id, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (app.official) MetaChip(stringResource(R.string.catalog_verified), colors.primaryContainer, colors.onPrimaryContainer)
            else MetaChip(stringResource(R.string.catalog_unverified))
            if (app.isModule) MetaChip(stringResource(R.string.catalog_module))
            if (app.category.isNotBlank()) MetaChip(app.category)
            MetaChip(if (update) "v$installed → v${app.version}" else "v${app.version}", mono = true)
            if (installed != null && !pending && !update) MetaChip(stringResource(R.string.catalog_installed))
        }
        if (app.author.isNotBlank()) Text(stringResource(R.string.catalog_author, app.author), style = MaterialTheme.typography.bodySmall)
        if (app.description.isNotBlank()) Text(app.description, style = MaterialTheme.typography.bodyMedium)
        Text(remember(app.url) { catalogUrl(app.url).host }, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        if (app.sha256 == null) Text(stringResource(R.string.catalog_missing_hash), color = colors.error, style = MaterialTheme.typography.bodySmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TextButton(onClick = { expanded = true }) {
                Text(stringResource(if (pending) R.string.catalog_review_entry else R.string.catalog_details))
            }
            if (!pending && app.sha256 != null && (installed == null || update)) {
                FilledTonalButton(enabled = !model.busy, onClick = {
                    if (app.isModule) expanded = true else model.install(app)
                }) {
                    Text(stringResource(when {
                        app.isModule -> R.string.catalog_get_module
                        update -> R.string.catalog_update
                        else -> R.string.catalog_review_install
                    }))
                }
            }
        }
    }
    if (expanded) CatalogDetails(app, model, pending, installed != null) { expanded = false }
}
