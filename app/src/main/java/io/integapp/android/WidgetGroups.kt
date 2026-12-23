package io.integapp.android

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp

internal fun WidgetHost.isVisible(node: NativeWidget) = node.decor.visibleWhen?.let { value(it) == node.decor.expected } != false

/** Index keys survive a sibling becoming hidden, including dialogs and other stateful children. */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun WidgetHost.Group(group: WidgetGroup, index: Int) {
    val visible = group.children.indices.filter { isVisible(group.children[it]) }
    val spacing = Arrangement.spacedBy(group.gap.dp)
    val label = group.label
    val body: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth(), verticalArrangement = spacing) {
            visible.forEach { i -> key(i) { Render(group.children[i], index) } }
        }
    }
    if (label != null && group.kind !in labeledGroups) Text(label, style = MaterialTheme.typography.titleMedium)
    when (group.kind) {
        "row", "toolbar", "bottomBar" -> Row(
            Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = spacing
        ) {
            visible.forEach { i -> key(i) {
                val node = group.children[i]
                val mod = if (node.decor.width != null || node.bare is WidgetSpace) Modifier else Modifier.weight(node.decor.weight.toFloat())
                Render(node, index, mod)
            } }
        }
        "column" -> body()
        "surface" -> Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth()) { Box(Modifier.padding(14.dp)) { body() } }
        "stack" -> Box(Modifier.fillMaxWidth()) {
            visible.forEach { i -> key(i) {
                val child = group.children[i]
                val anchor = when (child.decor.align) {
                    "center" -> Alignment.Center
                    "end" -> Alignment.TopEnd
                    else -> Alignment.TopStart
                }
                Render(child, index, Modifier.align(anchor))
            } }
        }
        "gridLayout" -> Column(Modifier.fillMaxWidth(), verticalArrangement = spacing) {
            visible.chunked(group.columns).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = spacing) {
                    row.forEach { i -> key(i) { Render(group.children[i], index, Modifier.weight(1f)) } }
                    repeat(group.columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        "horizontalScroll" -> Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = spacing) {
            // Nested lazy layouts and pagers must never receive infinite width.
            visible.forEach { i -> key(i) { Render(group.children[i], index, Modifier.widthIn(max = 320.dp)) } }
        }
        "flowRow" -> FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = spacing, verticalArrangement = spacing) {
            visible.forEach { i -> key(i) { Render(group.children[i], index) } }
        }
        "pager" -> if (visible.isNotEmpty()) {
            val pager = rememberPagerState { visible.size }
            HorizontalPager(state = pager, modifier = Modifier.fillMaxWidth(), userScrollEnabled = enabled,
                key = { visible[it] }, pageSpacing = group.gap.dp, verticalAlignment = Alignment.Top) { page ->
                Render(group.children[visible[page]], index, Modifier.fillMaxWidth())
            }
            Text("${(pager.currentPage + 1).coerceAtMost(visible.size)} / ${visible.size}", style = MaterialTheme.typography.labelSmall)
        }
        "expandable" -> {
            var open by rememberSaveable { mutableStateOf(false) }
            val description = stringResource(if (open) R.string.group_expanded else R.string.group_collapsed)
            TextButton(onClick = { open = !open }, enabled = enabled,
                modifier = Modifier.fillMaxWidth().semantics { stateDescription = description }) {
                Text(label.orEmpty(), Modifier.weight(1f))
                Icon(if (open) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, null)
            }
            if (open) body()
        }
        "bottomSheet", "dialogPanel" -> {
            var open by rememberSaveable { mutableStateOf(false) }
            OutlinedButton(onClick = { open = true }, enabled = enabled) { Text(label.orEmpty()) }
            if (open) {
                val close: @Composable () -> Unit = {
                    TextButton(onClick = { open = false }) { Text(stringResource(android.R.string.ok)) }
                }
                if (group.kind == "bottomSheet") {
                    ModalBottomSheet(onDismissRequest = { open = false }) {
                        Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = spacing) {
                            Text(label.orEmpty(), style = MaterialTheme.typography.titleLarge)
                            body()
                            close()
                        }
                    }
                } else AlertDialog(onDismissRequest = { open = false }, title = { Text(label.orEmpty()) },
                    text = { Box(Modifier.verticalScroll(rememberScrollState())) { body() } }, confirmButton = close)
            }
        }
    }
}
