package io.integapp.android

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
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

    Box(
        Modifier.fillMaxSize().safeDrawingPadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        AnimatedContent(
            targetState = destination,
            modifier = Modifier.fillMaxSize().widthIn(max = 640.dp),
            transitionSpec = {
                // No entry delay: the incoming page has to start blending on the same
                // frame as the tap, otherwise the switch reads as a stutter even when
                // every frame is on time.
                val direction = if (targetState.position > initialState.position) 1 else -1
                val enter = fadeIn(tween(170.scaled(tools.transitionScale), easing = FastOutSlowInEasing)) +
                    slideInHorizontally(tween(200.scaled(tools.transitionScale), easing = FastOutSlowInEasing)) { direction * it / 40 }
                val exit = fadeOut(tween(90.scaled(tools.transitionScale), easing = FastOutSlowInEasing)) +
                    slideOutHorizontally(tween(150.scaled(tools.transitionScale), easing = FastOutSlowInEasing)) { -direction * it / 48 }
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
                    val assets = context.assets
                    val language = stringResource(R.string.starter_asset_language)
                    LibraryHome(
                        model.apps, model.busy, onImport, customization,
                        onInstallStarter = { starter -> model.install { starter.archive(language, assets::open) } },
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
        SnackbarHost(
            snackbar,
            Modifier.align(Alignment.BottomCenter).padding(bottom = 104.dp, start = 16.dp, end = 16.dp)
        )
        AnimatedVisibility(
            visible = destination !is LibraryPage.Details,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp),
            enter = fadeIn(tween(160.scaled(tools.transitionScale))) + expandVertically(tween(200.scaled(tools.transitionScale))),
            exit = shrinkVertically(tween(140.scaled(tools.transitionScale))) + fadeOut(tween(100.scaled(tools.transitionScale))),
            label = "Navigation bar"
        ) {
            NavigationCapsule(
                destination = destination,
                showCatalog = !customization.hideCatalog,
                showDeveloper = developerMode,
                onApps = { tab = "apps"; selected = null },
                onCatalog = { tab = "catalog"; selected = null },
                onDeveloper = { tab = "logs"; selected = null },
                onSettings = { tab = "settings"; selected = null }
            )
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

@Composable
private fun NavigationCapsule(
    destination: LibraryPage,
    showCatalog: Boolean,
    showDeveloper: Boolean,
    onApps: () -> Unit,
    onCatalog: () -> Unit,
    onDeveloper: () -> Unit,
    onSettings: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(30.dp),
        color = colors.surfaceContainerHigh,
        border = BorderStroke(1.dp, colors.outlineVariant),
        shadowElevation = 8.dp
    ) {
        Row(
            Modifier.padding(horizontal = 11.dp, vertical = 9.dp).layoutOutline(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            NavigationPill(destination == LibraryPage.Apps, Icons.Filled.Home, stringResource(R.string.apps), onApps)
            if (showCatalog) {
                NavigationPill(destination == LibraryPage.Catalog, Icons.AutoMirrored.Filled.List, stringResource(R.string.catalog), onCatalog)
            }
            if (showDeveloper) {
                NavigationPill(destination == LibraryPage.Developer, Icons.Filled.Build, stringResource(R.string.developer_tab), onDeveloper)
            }
            NavigationPill(destination == LibraryPage.Settings, Icons.Filled.Settings, stringResource(R.string.settings), onSettings)
        }
    }
}

/**
 * One dock destination. The selection used to swap colour, padding and label in a
 * single frame, which read as a jump: the capsule re-centred and the labels snapped.
 * Now colour tweens, the label grows out of the icon and the padding never changes,
 * so the only motion is the capsule widening to its new width.
 */
@Composable
private fun NavigationPill(selected: Boolean, icon: ImageVector, label: String, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val easing = FastOutSlowInEasing
    val container by animateColorAsState(
        if (selected) colors.primaryContainer else Color.Transparent,
        tween(190, easing = easing),
        label = "Dock pill container"
    )
    val content by animateColorAsState(
        if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
        tween(190, easing = easing),
        label = "Dock pill content"
    )
    val iconScale by animateFloatAsState(
        if (selected) 1f else .92f,
        tween(220, easing = easing),
        label = "Dock pill icon"
    )
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(23.dp),
        color = container,
        contentColor = content
    ) {
        Row(
            Modifier.padding(horizontal = 15.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, null, Modifier.size(22.dp).graphicsLayer { scaleX = iconScale; scaleY = iconScale })
            AnimatedVisibility(
                visible = selected,
                enter = fadeIn(tween(130)) + expandHorizontally(tween(220, easing = easing), expandFrom = Alignment.Start),
                exit = fadeOut(tween(90)) + shrinkHorizontally(tween(150, easing = easing), shrinkTowards = Alignment.Start)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.width(8.dp))
                    Text(label, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun LibraryHome(
    apps: List<MiniApp>,
    busy: Boolean,
    onImport: () -> Unit,
    customization: HostModulePatch,
    onInstallStarter: (StarterApp) -> Unit,
    onDetails: (MiniApp) -> Unit,
    onOpen: (MiniApp) -> Unit,
    modifier: Modifier
) {
    // Reveal the installed list after a successful install, but keep the shelf open on cancel.
    var expanded by rememberSaveable(apps.size) { mutableStateOf(false) }
    var query by rememberSaveable(apps.size) { mutableStateOf("") }
    val visibleApps = remember(apps, query) {
        val term = query.trim()
        apps.filter { it.name.contains(term, ignoreCase = true) || it.id.contains(term, ignoreCase = true) }
    }
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 124.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "heading") {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                PageHeader(
                    title = customization.homeTitle ?: stringResource(R.string.home_title),
                    kicker = versionKicker(),
                    subtitle = if (apps.isEmpty()) stringResource(R.string.home_empty)
                        else stringResource(R.string.home_installed_count, apps.size)
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Button(onClick = onImport, enabled = !busy, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(19.dp))
                        Text(stringResource(R.string.home_import), Modifier.padding(start = 8.dp))
                    }
                    if (apps.isNotEmpty()) {
                        FilledTonalButton(onClick = { expanded = !expanded }, modifier = Modifier.weight(1f)) {
                            Text(stringResource(if (expanded) R.string.starter_hide else R.string.starter_title))
                        }
                    }
                }
            }
        }

        if (apps.isEmpty() || expanded) {
            item(key = "starters") { StarterShelf(apps, busy, onInstallStarter) }
        }

        if (apps.isNotEmpty()) {
            item(key = "search") {
                OutlinedTextField(
                    query,
                    { query = it.take(100) },
                    singleLine = true,
                    placeholder = { Text(stringResource(R.string.home_search)) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(19.dp)) },
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        if (apps.isEmpty()) {
            item(key = "empty") {
                Text(
                    stringResource(if (customization.hideCatalog) R.string.home_empty_local else R.string.home_empty_help),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else if (visibleApps.isEmpty()) {
            item(key = "no-match") {
                EmptyNote(stringResource(R.string.home_no_results), null)
            }
        } else {
            item(key = "label") { SectionLabel(stringResource(R.string.apps)) }
            items(visibleApps, key = { it.instance }) { app ->
                AppRow(app, busy, onOpen = { onOpen(app) }, onDetails = { onDetails(app) })
            }
        }
    }
}

@Composable
private fun StarterShelf(apps: List<MiniApp>, busy: Boolean, onInstall: (StarterApp) -> Unit) {
    val colors = MaterialTheme.colorScheme
    SurfaceCard(tonal = true) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.starter_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.starter_hint), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        StarterApp.entries.forEach { starter ->
            Hairline()
            val name = stringResource(starter.title)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(name, style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(starter.description), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
                // An external package can occupy this ID. Do not launch it from a built-in listing.
                if (starter.isInstalled(apps)) {
                    MetaChip(stringResource(R.string.catalog_installed))
                } else {
                    val label = stringResource(R.string.starter_install_named, name)
                    FilledTonalButton(
                        onClick = { onInstall(starter) }, enabled = !busy,
                        modifier = Modifier.semantics { contentDescription = label }
                    ) { Text(stringResource(R.string.install_action)) }
                }
            }
        }
    }
}

@Composable
private fun AppRow(app: MiniApp, busy: Boolean, onOpen: () -> Unit, onDetails: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = { if (!busy) onOpen() },
        enabled = !busy,
        shape = RoundedCornerShape(22.dp),
        color = colors.surfaceContainerLow,
        border = BorderStroke(1.dp, colors.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            Modifier.padding(start = 14.dp, end = 8.dp, top = 13.dp, bottom = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(13.dp)
        ) {
            AppMark(app, 46)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(app.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    MetaChip("v${app.version}", mono = true)
                    if (app.description.isNotEmpty()) {
                        Text(
                            app.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            IconButton(onClick = onDetails, enabled = !busy) {
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = stringResource(R.string.home_app_settings, app.name),
                    tint = colors.onSurfaceVariant
                )
            }
        }
    }
}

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
        modifier.verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = colors.primaryContainer,
            contentColor = colors.onPrimaryContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(15.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    AppMark(app, 56)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(app.name, style = MaterialTheme.typography.headlineMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            MetaChip("v${app.version}", container = colors.primary, content = colors.onPrimary, mono = true)
                            if (!app.isNative) {
                                MetaChip(stringResource(R.string.app_legacy), container = colors.errorContainer, content = colors.onErrorContainer)
                            }
                        }
                    }
                }
                if (app.description.isNotEmpty()) {
                    Text(app.description, style = MaterialTheme.typography.bodyMedium)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    Button(onClick = onOpen, enabled = !busy, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.PlayArrow, null, Modifier.size(18.dp))
                        Text(stringResource(R.string.open), Modifier.padding(start = 5.dp))
                    }
                    FilledTonalButton(onClick = onPin, enabled = !busy && app.isNative, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.Home, null, Modifier.size(18.dp))
                        Text(stringResource(R.string.app_pin), Modifier.padding(start = 5.dp))
                    }
                }
            }
        }

        SectionLabel(stringResource(R.string.app_permissions))
        if (app.permissions.isEmpty()) {
            EmptyNote(stringResource(R.string.app_no_permissions), null)
        }
        val granted = Capability.entries.filter { it in app.permissions }
        if (granted.isNotEmpty()) {
            SurfaceCard {
                granted.forEachIndexed { index, permission ->
                    if (index > 0) Hairline()
                    val enabled = permission in grants
                    val blockedBySystem = enabled && systemGrants[permission] != true
                    val permissionLabel = stringResource(permission.label)
                    val isService = Service.entries.any { it.capability == permission }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(permissionLabel, style = MaterialTheme.typography.titleMedium)
                            Text(
                                when {
                                    !blockedBySystem -> stringResource(permission.description)
                                    isService -> stringResource(R.string.app_connect_services)
                                    permission == Capability.Root -> stringResource(R.string.app_authorize_root)
                                    else -> stringResource(R.string.app_permission_unavailable)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (blockedBySystem) colors.error else colors.onSurfaceVariant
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
        }
        if (grants.any { it in setOf(Capability.Camera, Capability.Notifications) && systemGrants[it] != true }) {
            TextButton(onClick = onSystemSettings) {
                Icon(Icons.Filled.Settings, null, Modifier.size(17.dp))
                Text(stringResource(R.string.app_open_android_settings), Modifier.padding(start = 7.dp))
            }
        }
        if (app.permissions.any { it in setOf(Capability.Shizuku, Capability.Dhizuku, Capability.Root) && systemGrants[it] != true }) {
            TextButton(onClick = onServiceSettings) { Text(stringResource(R.string.app_open_service_settings)) }
        }

        SectionLabel(stringResource(R.string.app_about))
        SurfaceCard {
            KeyValueRow(stringResource(R.string.app_id), app.id)
            Hairline()
            KeyValueRow(stringResource(R.string.app_version_label), app.version)
            Hairline()
            KeyValueRow(stringResource(R.string.app_package_format), app.format.toString())
            Hairline()
            KeyValueRow(stringResource(R.string.app_debuggable), stringResource(
                if (app.debuggable) R.string.app_debuggable_allowed else R.string.app_debuggable_denied
            ))
        }

        SectionLabel(stringResource(R.string.app_danger_zone))
        SurfaceCard {
            Text(stringResource(R.string.app_remove_help), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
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
    val shape = RoundedCornerShape((size * 0.34).dp)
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
                Text(
                    app.name.substring(0, end),
                    style = if (size >= 52) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}
