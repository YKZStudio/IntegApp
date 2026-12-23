package io.integapp.android

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Only top-level slots are fixed. All screen items retain their original one-based module addresses. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WidgetHost.NavigationFrame(
    layout: NativeLayout, patch: AppModulePatch?, page: String?, navigate: (String) -> Unit,
    modifier: Modifier, onBottomHeight: (Int) -> Unit, content: @Composable () -> Unit
) {
    val pinned = layout.pinned.entries.filter { (i, _) ->
        i + 1 !in patch?.hidden.orEmpty() && (layout.widgetPages[i]?.let { it == page } ?: true) && isVisible(layout.widgets[i])
    }.associate { (i, slot) -> slot to i }
    val pages = layout.pages
    val active = pages.indexOfFirst { it.value == page }.coerceAtLeast(0)
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val insets = WindowInsets(0, 0, 0, 0)
    BoxWithConstraints(modifier) {
        val mode = if (layout.navigation != "auto") layout.navigation else if (maxWidth >= 600.dp) "rail" else "bottom"
        val barLimit = (maxHeight * 0.24f).coerceAtMost(128.dp)
        val slot: @Composable (String) -> Unit = { name ->
            pinned[name]?.let { i -> key(i) {
                val node = layout.widgets[i].withModuleLabel(patch?.labels?.get(i + 1))
                if (name == "fab") Render(node, i) else Box(
                    Modifier.fillMaxWidth().heightIn(max = barLimit).verticalScroll(rememberScrollState())
                ) { Render(node, i) }
            } }
        }
        val main: @Composable () -> Unit = {
            Row(Modifier.fillMaxSize()) {
                if (mode == "rail") NavigationRail(windowInsets = insets, modifier = Modifier.width(84.dp)) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        pages.forEachIndexed { i, option ->
                            NavigationRailItem(i == active, onClick = { navigate(option.value) }, enabled = enabled,
                                icon = { Text("${i + 1}") }, label = { PageLabel(option.label) })
                        }
                    }
                }
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    if (mode == "drawer") Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(enabled = enabled, onClick = { scope.launch { drawer.open() } }) {
                            Icon(Icons.Default.Menu, stringResource(R.string.group_open_drawer))
                        }
                        PageLabel(pages[active].label)
                    }
                    slot("toolbar")
                    if (mode == "tabs") PrimaryScrollableTabRow(selectedTabIndex = active, edgePadding = 0.dp) {
                        pages.forEachIndexed { i, option ->
                            Tab(selected = i == active, enabled = enabled, onClick = { navigate(option.value) },
                                text = { PageLabel(option.label) })
                        }
                    }
                    Box(Modifier.fillMaxWidth().weight(1f)) {
                        if (layout.refreshScript != null) {
                            PullToRefreshBox(isRefreshing = busy, onRefresh = { if (enabled) event(layout.refreshScript) },
                                modifier = Modifier.fillMaxSize()) { content() }
                        } else content()
                        if ("fab" in pinned) Box(Modifier.align(Alignment.BottomEnd).padding(12.dp)
                            .widthIn(max = 280.dp).heightIn(max = 104.dp)) { slot("fab") }
                    }
                    // Keep measuring even when both slots disappear (e.g. auto changes to rail).
                    Column(Modifier.onSizeChanged { onBottomHeight(it.height) }) {
                        slot("bottomBar")
                        if (mode == "bottom") NavigationBar(windowInsets = insets) {
                            pages.forEachIndexed { i, option ->
                                NavigationBarItem(selected = i == active, onClick = { navigate(option.value) }, enabled = enabled,
                                    icon = { Text("${i + 1}", style = MaterialTheme.typography.labelLarge) },
                                    label = { PageLabel(option.label) })
                            }
                        }
                    }
                }
            }
        }
        if (mode == "drawer") {
            ModalNavigationDrawer(drawerState = drawer, gesturesEnabled = enabled, drawerContent = {
                ModalDrawerSheet(windowInsets = insets) {
                    Column(Modifier.verticalScroll(rememberScrollState()).padding(12.dp)) {
                        Text(app.name, Modifier.padding(12.dp), style = MaterialTheme.typography.titleLarge)
                        pages.forEachIndexed { i, option ->
                            NavigationDrawerItem(label = { PageLabel(option.label) }, selected = i == active,
                                onClick = { if (enabled) { navigate(option.value); scope.launch { drawer.close() } } })
                        }
                    }
                }
            }, content = main)
        } else main()
    }
}

@Composable
private fun PageLabel(text: String) = Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis)
