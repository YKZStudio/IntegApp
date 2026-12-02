package io.integapp.android

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private sealed class LibraryPage(val position: Int) {
    data object Apps : LibraryPage(0)
    data class Details(val app: MiniApp) : LibraryPage(1)
    data object Catalog : LibraryPage(2)
    data object Developer : LibraryPage(3)
    data object Settings : LibraryPage(4)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LibraryScreen(
    model: LibraryModel,
    onImport: () -> Unit,
    onCatalogImport: () -> Unit,
    onOpen: (MiniApp) -> Unit,
    onPin: (MiniApp) -> Unit,
    onGrant: (MiniApp, Capability, Boolean) -> Unit,
    systemGranted: (Capability) -> Boolean,
    settings: @Composable (Modifier, () -> Unit) -> Unit,
    onSystemSettings: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val tools = LocalDeveloperTools.current
    val modules by model.modules.entries.collectAsState()
    val customization = remember(modules) { modules.hostModulePatch() }
    val developerMode by model.host.developerMode.collectAsState()
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var tab by rememberSaveable { mutableStateOf("apps") }
    val savedPages = rememberSaveableStateHolder()
    var confirmRemoval by rememberSaveable { mutableStateOf(false) }
    val app = model.apps.find { it.instance == selected }
    val destination = when {
        tab == "settings" -> LibraryPage.Settings
        tab == "catalog" && !customization.hideCatalog -> LibraryPage.Catalog
        tab == "logs" -> if (developerMode) LibraryPage.Developer else LibraryPage.Settings
        app != null -> LibraryPage.Details(app)
        else -> LibraryPage.Apps
    }
    LaunchedEffect(customization.hideCatalog, tab) {
        if (customization.hideCatalog && tab == "catalog") tab = "apps"
    }
    LaunchedEffect(developerMode, tab) {
        if (!developerMode && tab == "logs") tab = "settings"
    }
    LaunchedEffect(app, selected) { if (app == null) selected = null }
    val snackbar = remember { SnackbarHostState() }
    val notice = model.notice
    val context = LocalContext.current
    LaunchedEffect(notice) {
        if (notice != null) snackbar.showSnackbar(notice.second.resolve(context))
    }
    BackHandler(tab != "apps" || app != null) {
        if (tab != "apps") tab = "apps" else selected = null
    }

    Scaffold(
        bottomBar = {
            AnimatedVisibility(
                visible = destination !is LibraryPage.Details,
                enter = expandVertically(animationSpec = tween(200.scaled(tools.transitionScale))) + fadeIn(tween(150.scaled(tools.transitionScale))),
                exit = shrinkVertically(animationSpec = tween(160.scaled(tools.transitionScale))) + fadeOut(tween(120.scaled(tools.transitionScale))),
                label = "Navigation bar"
            ) {
                NavigationBar(modifier = Modifier.layoutOutline(guides = true)) {
                    NavigationBarItem(
                        selected = destination == LibraryPage.Apps,
                        onClick = { tab = "apps"; selected = null },
                        icon = { Icon(Icons.Filled.Home, null) },
                        label = { Text(stringResource(R.string.apps)) }
                    )
                    if (!customization.hideCatalog) {
                        NavigationBarItem(
                            selected = destination == LibraryPage.Catalog,
                            onClick = { tab = "catalog"; selected = null },
                            icon = { Icon(Icons.AutoMirrored.Filled.List, null) },
                            label = { Text(stringResource(R.string.catalog)) }
                        )
                    }
                    if (developerMode) {
                        NavigationBarItem(
                            selected = destination == LibraryPage.Developer,
                            onClick = { tab = "logs"; selected = null },
                            icon = { Icon(Icons.Filled.Build, null) },
                            label = { Text(stringResource(R.string.developer_tab)) }
                        )
                    }
                    NavigationBarItem(
                        selected = destination == LibraryPage.Settings,
                        onClick = { tab = "settings"; selected = null },
                        icon = { Icon(Icons.Filled.Settings, null) },
                        label = { Text(stringResource(R.string.settings)) }
                    )
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { innerPadding ->
        Box(
            modifier = Modifier.fillMaxSize().layoutOutline(guides = true).padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            AnimatedContent(
                targetState = destination,
                modifier = Modifier.widthIn(max = 640.dp).fillMaxSize().clipToBounds(),
                transitionSpec = {
                    val direction = if (targetState.position > initialState.position) 1 else -1
                    val enter = fadeIn(tween(180.scaled(tools.transitionScale), delayMillis = 30.scaled(tools.transitionScale))) +
                        slideInHorizontally(tween(230.scaled(tools.transitionScale), easing = FastOutSlowInEasing)) { direction * it / 18 }
                    val exit = fadeOut(tween(105.scaled(tools.transitionScale))) +
                        slideOutHorizontally(tween(160.scaled(tools.transitionScale), easing = FastOutSlowInEasing)) { -direction * it / 28 }
                    enter togetherWith exit
                },
                label = "Main pages"
            ) { page ->
                val screen = Modifier.fillMaxSize().then(
                    if (page == destination) Modifier
                    else Modifier.semantics { hideFromAccessibility() }
                )
                when (page) {
                    LibraryPage.Catalog -> savedPages.SaveableStateProvider("catalog") { CatalogScreen(model, onCatalogImport, screen) }
                    LibraryPage.Developer -> savedPages.SaveableStateProvider("logs") { DeveloperScreen(model, screen) }
                    LibraryPage.Settings -> savedPages.SaveableStateProvider("settings") { settings(screen) { tab = "logs"; selected = null } }
                    LibraryPage.Apps -> savedPages.SaveableStateProvider("library") {
                        LibraryHome(
                            model.apps, model.busy, onImport, customization,
                            onDetails = { selected = it.instance },
                            onOpen = onOpen,
                            modifier = screen
                        )
                    }
                    is LibraryPage.Details -> {
                        val current = page.app
                        val grants = remember(current, model.authorizationRevision) { model.store.grants(current) }
                        val systemGrants = remember(current, model.authorizationRevision, model.services) {
                            current.permissions.associateWith(systemGranted)
                        }
                        AppDetails(
                            current, grants, systemGrants, model.busy,
                            onOpen = { onOpen(current) }, onPin = { onPin(current) },
                            onGrant = { permission, allowed -> onGrant(current, permission, allowed) },
                            onSystemSettings = onSystemSettings,
                            onServiceSettings = { tab = "settings" },
                            onRemove = { confirmRemoval = true },
                            modifier = screen
                        )
                    }
                }
            }
            if (model.busy) {
                LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter))
            }
        }
    }

    if (confirmRemoval && app != null) {
        AlertDialog(
            onDismissRequest = { confirmRemoval = false },
            title = { Text(stringResource(R.string.home_remove_title, app.name)) },
            text = { Text(stringResource(R.string.home_remove_description)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemoval = false
                    model.uninstall(app)
                }) { Text(stringResource(R.string.uninstall), color = colors.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemoval = false }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LibraryHome(
    apps: List<MiniApp>,
    busy: Boolean,
    onImport: () -> Unit,
    customization: HostModulePatch,
    onDetails: (MiniApp) -> Unit,
    onOpen: (MiniApp) -> Unit,
    modifier: Modifier
) {
    val colors = MaterialTheme.colorScheme
    var query by rememberSaveable { mutableStateOf("") }
    val visibleApps = remember(apps, query) {
        val term = query.trim()
        apps.filter { it.name.contains(term, ignoreCase = true) || it.id.contains(term, ignoreCase = true) }
    }
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item(key = "heading") {
            Surface(
                shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp, bottomStart = 32.dp, bottomEnd = 48.dp),
                color = colors.primaryContainer,
                contentColor = colors.onPrimaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            customization.homeTitle ?: stringResource(R.string.home_title), style = MaterialTheme.typography.displaySmall,
                            fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f)
                        )
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = colors.tertiaryContainer,
                            contentColor = colors.onTertiaryContainer
                        ) {
                            Text(
                                stringResource(R.string.home_installed_count, apps.size),
                                Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                    Button(
                        onClick = onImport,
                        shapes = ButtonDefaults.shapes(),
                        enabled = !busy,
                        modifier = Modifier.padding(top = 3.dp).height(52.dp)
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                        Text(stringResource(R.string.home_import), Modifier.padding(start = 8.dp))
                    }

                }
            }
        }

        if (apps.isEmpty()) {
            item(key = "empty") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerHigh),
                    shape = RoundedCornerShape(28.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(stringResource(R.string.home_empty), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(stringResource(if (customization.hideCatalog) R.string.home_empty_local else R.string.home_empty_help), color = colors.onSurfaceVariant)
                    }
                }
            }
        } else {
            item(key = "search") {
                OutlinedTextField(query, { query = it.take(100) }, singleLine = true,
                    label = { Text(stringResource(R.string.home_search)) }, modifier = Modifier.fillMaxWidth())
            }
            if (visibleApps.isEmpty()) item(key = "no-match") { Text(stringResource(R.string.home_no_results)) }
            items(visibleApps, key = { it.instance }) { app ->
                Card(
                    onClick = { onOpen(app) },
                    enabled = !busy,
                    shape = RoundedCornerShape(30.dp),
                    colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerHigh),
                    modifier = Modifier.fillMaxWidth().animateItem()
                ) {
                    Row(
                        Modifier.padding(start = 17.dp, end = 15.dp, top = 17.dp, bottom = 17.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        AppMark(app, 54)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(app.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                if (app.description.isEmpty()) stringResource(R.string.app_version, app.version) else app.description,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        FilledTonalIconButton(onClick = { onDetails(app) }, enabled = !busy) {
                            Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.home_app_settings, app.name))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AppDetails(
    app: MiniApp,
    grants: Set<Capability>,
    systemGrants: Map<Capability, Boolean>,
    busy: Boolean,
    onOpen: () -> Unit,
    onPin: () -> Unit,
    onGrant: (Capability, Boolean) -> Unit,
    onSystemSettings: () -> Unit,
    onServiceSettings: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(32.dp),
            color = colors.primaryContainer,
            contentColor = colors.onPrimaryContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(15.dp)) {
                    AppMark(app, 64)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(app.name, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                        Text(stringResource(R.string.app_version, app.version), style = MaterialTheme.typography.bodyMedium)
                    }
                }
                if (app.description.isNotEmpty()) Text(app.description)
                if (!app.isNative) Text(stringResource(R.string.app_legacy))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = onOpen, shapes = ButtonDefaults.shapes(), enabled = !busy, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.PlayArrow, null, Modifier.size(18.dp))
                        Text(stringResource(R.string.open), Modifier.padding(start = 5.dp))
                    }
                    FilledTonalButton(onClick = onPin, enabled = !busy && app.isNative, modifier = Modifier.weight(1.35f)) {
                        Icon(Icons.Filled.Home, null, Modifier.size(18.dp))
                        Text(stringResource(R.string.app_pin), Modifier.padding(start = 5.dp))
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.app_permissions), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            if (app.permissions.isEmpty()) {
                Text(stringResource(R.string.app_no_permissions), color = colors.onSurfaceVariant)
            }
            Capability.entries.filter { it in app.permissions }.forEach { permission ->
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = colors.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        Modifier.padding(horizontal = 15.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        val enabled = permission in grants
                        val blockedBySystem = enabled && systemGrants[permission] != true
                        val permissionLabel = stringResource(permission.label)
                    val isService = Service.entries.any { it.capability == permission }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(permissionLabel, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                when {
                                    !blockedBySystem -> stringResource(permission.description)
                                    isService -> stringResource(R.string.app_connect_services)
                                    permission == Capability.Root -> stringResource(R.string.app_authorize_root)
                                    else -> stringResource(R.string.app_permission_unavailable)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = enabled,
                            enabled = !busy,
                            onCheckedChange = { onGrant(permission, it) },
                            modifier = Modifier.semantics { contentDescription = permissionLabel }
                        )
                    }
                }
            }
            if (grants.any { it in setOf(Capability.Camera, Capability.Notifications) && systemGrants[it] != true }) {
                TextButton(onClick = onSystemSettings) {
                    Icon(Icons.Filled.Settings, null, Modifier.size(18.dp))
                    Text(stringResource(R.string.app_open_android_settings), Modifier.padding(start = 7.dp))
                }
            }
        }

        if (app.permissions.any { it in setOf(Capability.Shizuku, Capability.Dhizuku, Capability.Root) && systemGrants[it] != true }) {
            TextButton(onClick = onServiceSettings) { Text(stringResource(R.string.app_open_service_settings)) }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                app.id, color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onRemove, enabled = !busy) {
                Icon(Icons.Filled.Delete, null, Modifier.size(18.dp), tint = colors.error)
                Text(stringResource(R.string.uninstall), Modifier.padding(start = 6.dp), color = colors.error)
            }
        }
    }
}

@Composable
internal fun AppMark(app: MiniApp, size: Int) {
    val colors = MaterialTheme.colorScheme
    val icon = remember(app.instance) { app.iconFile?.let { BitmapFactory.decodeFile(it.path)?.asImageBitmap() } }
    val shape = RoundedCornerShape((size * 0.35).dp)
    if (icon != null) {
        Image(icon, contentDescription = null, modifier = Modifier.size(size.dp).clip(shape))
    } else {
        val alternate = app.id.hashCode() and 1 == 0
        Surface(
            modifier = Modifier.size(size.dp),
            shape = shape,
            color = if (alternate) colors.tertiaryContainer else colors.secondaryContainer,
            contentColor = if (alternate) colors.onTertiaryContainer else colors.onSecondaryContainer
        ) {
            Box(contentAlignment = Alignment.Center) {
                val end = app.name.offsetByCodePoints(0, 1)
                Text(app.name.substring(0, end), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            }
        }
    }
}
