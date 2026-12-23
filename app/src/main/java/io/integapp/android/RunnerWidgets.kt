package io.integapp.android

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.graphics.Bitmap
import android.text.format.DateFormat
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** Revisiting a page pops back to it, bounding the history by the number of pages. */
internal fun List<String>.openPage(page: String): List<String> {
    val index = indexOf(page)
    return if (index < 0) this + page else take(index + 1)
}

internal data class WidgetHost(
    val store: IntegStore,
    val app: MiniApp,
    val fields: Map<String, TextFieldValue>,
    val busy: Boolean,
    private val pickerFree: Boolean,
    val overLimitField: String?,
    val activeWidget: Int,
    val preview: Bitmap?,
    val inputHeight: Dp,
    val edit: (String, TextFieldValue) -> Unit,
    val change: (String, String) -> Unit,
    val event: (String?) -> Unit,
    val press: (Int, NativeWidget.Button) -> Unit
) {
    val enabled = !busy && pickerFree
    fun value(id: String) = fields.getValue(id).text
}

@Composable
internal fun RunnerWidgets(
    layout: NativeLayout, patch: AppModulePatch?, page: String?, navigate: (String) -> Unit,
    host: WidgetHost, modifier: Modifier, onBottomHeight: (Int) -> Unit
) {
    val hidden = patch?.hidden.orEmpty()
    val widgets = layout.widgets
    // Module indices refer to the original top-level array, not the current filtered page.
    val visible = remember(layout, hidden, page) {
        if (hidden.isEmpty() && layout.widgetPages.isEmpty() && layout.pinned.isEmpty()) null else widgets.indices.filter { index ->
            index !in layout.pinned && index + 1 !in hidden && (layout.widgetPages[index]?.let { it == page } ?: true)
        }
    }
    host.NavigationFrame(layout, patch, page, navigate, modifier, onBottomHeight) {
        key(page) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 10.dp),
                verticalArrangement = Arrangement.spacedBy(13.dp)) {
                patch?.title?.let { title -> item("title") { Text(title, style = MaterialTheme.typography.headlineMedium) } }
                items(
                    count = visible?.size ?: widgets.size,
                    key = { visible?.get(it) ?: it },
                    contentType = { widgets[visible?.get(it) ?: it].javaClass }
                ) { position ->
                    val index = visible?.get(position) ?: position
                    host.Render(widgets[index].withModuleLabel(patch?.labels?.get(index + 1)), index)
                }
            }
        }
    }
}

@Composable
internal fun WidgetHost.Render(node: NativeWidget, index: Int, modifier: Modifier = Modifier) {
    val style = node.decor
    if (!isVisible(node)) return
    val disabled = style.enabledWhen?.let { value(it) != style.expected } == true
    val host = if (disabled) copy(busy = true) else this
    Column(modifier.widgetStyle(style).layoutOutline(), verticalArrangement = Arrangement.spacedBy(6.dp),
        horizontalAlignment = style.alignment) {
        val widget = node.bare
        val background = style.background?.let { Color(it) }
        if (background != null && background.alpha == 1f) {
            // Child labels inherit the contrast of the actual card, not the window theme.
            val foreground = readableForeground(background, LocalContentColor.current)
            CompositionLocalProvider(LocalContentColor provides foreground) { host.RenderContent(widget, index, style) }
        } else host.RenderContent(widget, index, style)
    }
}

internal fun readableForeground(background: Color, inherited: Color): Color {
    val bg = background.luminance() + 0.05f
    val fg = inherited.luminance() + 0.05f
    if (inherited.alpha == 1f && maxOf(bg, fg) >= 4.5f * minOf(bg, fg)) return inherited
    return if (bg / 0.05f >= 1.05f / bg) Color.Black else Color.White
}

@Composable
private fun WidgetHost.RenderContent(widget: NativeWidget, index: Int, style: WidgetStyle) {
        when (widget) {
            is NativeWidget.Text -> Text(widget.source?.let { value(it) } ?: widget.value,
                style = style.typography(if (widget.heading) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.bodyLarge))
            is DisplayWidget -> Display(widget)
            is MediaWidget -> Media(widget)
            is WidgetGroup -> Group(widget, index)
            is WidgetSpace -> if (widget.verticalLine) VerticalDivider(Modifier.height(widget.size.dp)) else Spacer(Modifier.size(widget.size.dp))
            is StyledWidget -> error("Unexpected nested style wrapper")
            is NativeWidget.Picture -> AppPicture(store, app, widget)
            is NativeWidget.Input -> Editor(widget, style)
            is NativeWidget.Button -> {
                val actionIndex = widget.nestedIndex ?: index
                ActionButton(widget, actionIndex, style)
                if (actionIndex == activeWidget && widget.action == NativeAction.Camera && preview != null) {
                    Image(preview.asImageBitmap(), stringResource(R.string.camera_preview), Modifier.fillMaxWidth())
                }
            }
            is NativeWidget.Control -> Control(widget)
            is NativeWidget.Progress -> {
                val number = value(widget.source).toFloatOrNull()?.takeIf { it.isFinite() } ?: widget.range.first.toFloat()
                val fraction = ((number - widget.range.first) / (widget.range.last - widget.range.first)).coerceIn(0f, 1f)
                KeyValueRow(widget.label, "${(fraction * 100).toInt()}%")
                LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
            }
            is NativeWidget.Markdown -> {
                val raw = widget.source?.let { value(it) } ?: widget.text.orEmpty()
                Text(remember(raw) { widgetMarkdown(raw) }, style = style.typography(MaterialTheme.typography.bodyLarge))
            }
            is NativeWidget.Card -> SurfaceCard {
                Text(widget.label, style = MaterialTheme.typography.titleLarge)
                widget.children.forEach { child -> Render(child, index) }
            }
            NativeWidget.Divider -> HorizontalDivider()
            is NativeWidget.Collection -> CollectionView(widget)
            is NativeWidget.Dialog -> {
                var open by rememberSaveable { mutableStateOf(false) }
                OutlinedButton(onClick = { open = true }, enabled = enabled) { Text(widget.label) }
                if (open) AlertDialog(
                    onDismissRequest = { open = false }, title = { Text(widget.label) },
                    text = { Text(widget.text, Modifier.verticalScroll(rememberScrollState())) },
                    confirmButton = {
                        TextButton(enabled = enabled, onClick = { open = false; event(widget.script) }) {
                            Text(stringResource(android.R.string.ok))
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { open = false }) { Text(stringResource(android.R.string.cancel)) }
                    }
                )
            }
        }
}

@Composable
private fun WidgetHost.Control(widget: NativeWidget.Control) {
    val text = value(widget.id)
    val select: (String) -> Unit = { selected ->
        if (selected != text) {
            change(widget.id, selected)
            event(widget.onChange)
        }
    }
    when (widget.kind) {
        ControlKind.Switch, ControlKind.Checkbox -> {
            val checked = text == "true"
            val isSwitch = widget.kind == ControlKind.Switch
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(
                    value = checked, enabled = enabled, role = if (isSwitch) Role.Switch else Role.Checkbox,
                    onValueChange = { select(it.toString()) }
                ), verticalAlignment = Alignment.CenterVertically
            ) {
                Text(widget.label, Modifier.weight(1f))
                if (isSwitch) Switch(checked, onCheckedChange = null, enabled = enabled)
                else Checkbox(checked, onCheckedChange = null, enabled = enabled)
            }
        }
        ControlKind.Radio -> {
            Text(widget.label, style = MaterialTheme.typography.titleMedium)
            Column(Modifier.selectableGroup()) {
                widget.options.forEach { option ->
                    val selected = option.value == text
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(
                            selected, enabled, Role.RadioButton, onClick = { select(option.value) }
                        ), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        RadioButton(selected, onClick = null, enabled = enabled)
                        Text(option.label)
                    }
                }
            }
        }
        ControlKind.Dropdown -> {
            var expanded by remember { mutableStateOf(false) }
            val name = widget.options.firstOrNull { it.value == text }?.label.orEmpty()
            OutlinedButton(onClick = { expanded = true }, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
                Text("${widget.label}: $name  ▾")
            }
            DropdownMenu(expanded = expanded && enabled, onDismissRequest = { expanded = false }) {
                widget.options.forEach { option ->
                    DropdownMenuItem(text = { Text(option.label) }, onClick = { expanded = false; select(option.value) })
                }
            }
        }
        ControlKind.Slider -> {
            KeyValueRow(widget.label, text)
            Slider(
                value = text.toFloat(), enabled = enabled,
                onValueChange = { change(widget.id, kotlin.math.round(it).toInt().toString()) },
                onValueChangeFinished = { event(widget.onChange) },
                valueRange = widget.range.first.toFloat()..widget.range.last.toFloat(),
                modifier = Modifier.semantics { contentDescription = widget.label }
            )
        }
        ControlKind.Date, ControlKind.Time -> Picker(widget, text, enabled, select)
        else -> ExtraControl(widget)
    }
}

@Composable
private fun Picker(widget: NativeWidget.Control, text: String, enabled: Boolean, select: (String) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val date = widget.kind == ControlKind.Date
    val hint = stringResource(if (date) R.string.widget_choose_date else R.string.widget_choose_time)
    OutlinedButton(onClick = { open = true }, enabled = enabled) {
        Text("${widget.label}: ${text.ifEmpty { hint }}")
    }
    if (open && enabled) DisposableEffect(context, text) {
        val picker = if (date) {
            val day = if (text.isEmpty()) LocalDate.now() else LocalDate.parse(text)
            DatePickerDialog(context, { _, year, month, dayOfMonth ->
                open = false
                select(LocalDate.of(year, month + 1, dayOfMonth).toString())
            }, day.year, day.monthValue - 1, day.dayOfMonth)
        } else {
            val time = if (text.isEmpty()) LocalTime.now() else LocalTime.parse(text)
            TimePickerDialog(context, { _, hour, minute ->
                open = false
                select(LocalTime.of(hour, minute).format(DateTimeFormatter.ofPattern("HH:mm", java.util.Locale.ROOT)))
            }, time.hour, time.minute, DateFormat.is24HourFormat(context))
        }
        picker.setOnDismissListener { open = false }
        picker.show()
        onDispose {
            picker.setOnDismissListener(null)
            picker.dismiss()
        }
    }
}

@Composable
private fun WidgetHost.CollectionView(widget: NativeWidget.Collection) {
    val source = value(widget.source)
    val selected = value(widget.target)
    val rows = remember(source, widget.columns) { widgetItems(source).chunked(widget.columns) }
    Text(widget.label, style = MaterialTheme.typography.titleMedium)
    if (rows.isEmpty()) Text(stringResource(R.string.widget_empty), style = MaterialTheme.typography.bodyMedium)
    // A bounded inner viewport keeps large lists lazy even when inside a card.
    key(source) {
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 256.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(rows.size) { index ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    rows[index].forEach { item ->
                        Surface(
                            selected = selected == item, enabled = enabled, shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            color = if (item == selected) MaterialTheme.colorScheme.secondaryContainer
                                else MaterialTheme.colorScheme.surfaceContainerHigh,
                            onClick = { change(widget.target, item); event(widget.onChange) }
                        ) {
                            Text(item, Modifier.padding(12.dp), maxLines = 4, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    repeat(widget.columns - rows[index].size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}
