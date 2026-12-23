package io.integapp.android

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.roundToInt

@Composable
internal fun WidgetHost.ExtraControl(widget: NativeWidget.Control) = key(widget.id, widget.kind) {
    val text = value(widget.id)
    val select: (String) -> Unit = { next ->
        // A platform callback can arrive between recompositions. Read the live field map.
        if (enabled && value(widget.id) != next) {
            change(widget.id, next)
            event(widget.onChange)
        }
    }
    when (widget.kind) {
        ControlKind.Chips, ControlKind.Segmented, ControlKind.Tabs, ControlKind.MultiChoice ->
            ChoiceControl(widget, text, enabled, select)
        ControlKind.Stepper -> Stepper(widget, text.toInt(), enabled, select)
        ControlKind.RangeSlider, ControlKind.ColorPicker -> DragControl(widget, text)
        ControlKind.Search, ControlKind.AutoComplete -> QueryControl(widget)
        else -> ExtraControlView(widget, text, select)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChoiceControl(widget: NativeWidget.Control, text: String, enabled: Boolean, select: (String) -> Unit) {
    Text(widget.label, style = MaterialTheme.typography.titleMedium)
    val options = widget.options
    when (widget.kind) {
        ControlKind.Chips -> FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { option ->
                FilterChip(selected = option.value == text, enabled = enabled, label = { Text(option.label) },
                    onClick = { select(option.value) })
            }
        }
        ControlKind.Segmented -> SingleChoiceSegmentedButtonRow(Modifier.horizontalScroll(rememberScrollState())) {
            options.forEachIndexed { index, option ->
                SegmentedButton(selected = option.value == text, enabled = enabled,
                    onClick = { select(option.value) }, shape = SegmentedButtonDefaults.itemShape(index, options.size),
                    label = { Text(option.label, Modifier.widthIn(max = 200.dp), maxLines = 2, overflow = TextOverflow.Ellipsis) })
            }
        }
        ControlKind.Tabs -> PrimaryScrollableTabRow(
            selectedTabIndex = options.indexOfFirst { it.value == text }, edgePadding = 0.dp
        ) {
            options.forEach { option ->
                Tab(selected = option.value == text, enabled = enabled, onClick = { select(option.value) },
                    text = { Text(option.label, Modifier.widthIn(max = 200.dp), maxLines = 2, overflow = TextOverflow.Ellipsis) })
            }
        }
        ControlKind.MultiChoice -> {
            val selected = remember(options, text) { selectedOptions(text, options).orEmpty() }
            options.forEach { option ->
                val checked = option.value in selected
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, enabled, Role.Checkbox) { add ->
                        select(choiceValue(options, if (add) selected + option.value else selected - option.value))
                    }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Checkbox(checked, onCheckedChange = null, enabled = enabled)
                    Text(option.label)
                }
            }
        }
        else -> error("Not an option group")
    }
}

@Composable
private fun Stepper(widget: NativeWidget.Control, number: Int, enabled: Boolean, select: (String) -> Unit) {
    Text(widget.label, style = MaterialTheme.typography.titleMedium)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        val decrease = stringResource(R.string.extra_decrease, widget.label)
        IconButton(enabled = enabled && number > widget.range.first, onClick = { select((number - 1).toString()) },
            modifier = Modifier.semantics { contentDescription = decrease }) {
            Text("−", style = MaterialTheme.typography.headlineSmall)
        }
        Text(number.toString(), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleLarge)
        val increase = stringResource(R.string.extra_increase, widget.label)
        IconButton(enabled = enabled && number < widget.range.last, onClick = { select((number + 1).toString()) },
            modifier = Modifier.semantics { contentDescription = increase }) {
            Text("+", style = MaterialTheme.typography.headlineSmall)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WidgetHost.DragControl(widget: NativeWidget.Control, text: String) {
    var changed by remember(enabled) { mutableStateOf(false) }
    val update: (String) -> Unit = { next ->
        if (enabled && value(widget.id) != next) {
            change(widget.id, next)
            changed = true
        }
    }
    val finish: () -> Unit = {
        if (enabled && changed) {
            changed = false
            event(widget.onChange)
        }
    }
    if (widget.kind == ControlKind.RangeSlider) {
        val low = text.substringBefore(',').toInt()
        val high = text.substringAfter(',').toInt()
        KeyValueRow(widget.label, "$low – $high")
        // Do not allocate a tick or a float for every integer in a two-million-wide interval.
        RangeSlider(
            value = low.toFloat()..high.toFloat(), enabled = enabled,
            valueRange = widget.range.first.toFloat()..widget.range.last.toFloat(),
            onValueChange = { update("${it.start.roundToInt()},${it.endInclusive.roundToInt()}") },
            onValueChangeFinished = finish, modifier = Modifier.semantics { contentDescription = widget.label }
        )
    } else {
        val rgb = text.drop(1).toInt(16)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val shape = MaterialTheme.shapes.small
            Box(Modifier.size(40.dp).background(Color(rgb or 0xff000000.toInt()), shape)
                .border(1.dp, MaterialTheme.colorScheme.outline, shape))
            KeyValueRow(widget.label, text)
        }
        val channels = listOf(R.string.extra_red, R.string.extra_green, R.string.extra_blue)
        channels.forEachIndexed { index, resource ->
            val shift = (2 - index) * 8
            val number = (rgb shr shift) and 255
            val label = stringResource(resource)
            KeyValueRow(label, number.toString())
            Slider(value = number.toFloat(), enabled = enabled, valueRange = 0f..255f, steps = 254,
                onValueChange = {
                    val next = (rgb and (255 shl shift).inv()) or (it.roundToInt() shl shift)
                    update(String.format(Locale.ROOT, "#%06X", next))
                }, onValueChangeFinished = finish, modifier = Modifier.semantics { contentDescription = "${widget.label}: $label" })
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WidgetHost.QueryControl(widget: NativeWidget.Control) {
    val current = fields.getValue(widget.id)
    val suggest = widget.kind == ControlKind.AutoComplete
    var expanded by remember(enabled) { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    // Keep the IME's selection/composition in the normal host draft. Only explicit submission
    // invokes a script, so a slow script cannot steal focus on every keystroke.
    fun submit(replacement: String? = null) {
        if (!enabled) return
        expanded = false
        focus.clearFocus()
        if (replacement != null) change(widget.id, replacement)
        event(widget.onChange)
    }
    @Composable fun Editor(modifier: Modifier) {
        OutlinedTextField(value = current, enabled = enabled, singleLine = true, modifier = modifier.fillMaxWidth(),
            label = { Text(widget.label) }, onValueChange = { next ->
                if (enabled) {
                    // Let the existing over-limit message/rejection path handle a too-long edit.
                    edit(widget.id, if (next.text.length > INPUT_LIMIT) next else next.copy(text = widget.fieldValue(next.text)))
                    expanded = suggest
                }
            },
            isError = overLimitField == widget.id,
            keyboardOptions = KeyboardOptions(imeAction = if (suggest) ImeAction.Done else ImeAction.Search),
            keyboardActions = KeyboardActions(onDone = { submit() }, onSearch = { submit() }),
            leadingIcon = if (suggest) null else {
                {
                    IconButton(onClick = { submit() }, enabled = enabled) {
                        Icon(Icons.Default.Search, stringResource(R.string.extra_search, widget.label))
                    }
                }
            },
            trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (current.text.isNotEmpty()) IconButton(onClick = { submit("") }, enabled = enabled) {
                        Icon(Icons.Default.Clear, stringResource(R.string.extra_clear, widget.label))
                    }
                    if (suggest) ExposedDropdownMenuDefaults.TrailingIcon(expanded)
                }
            })
    }
    if (suggest) {
        val matches = remember(widget.options, current.text) {
            widget.options.filter { it.label.contains(current.text, ignoreCase = true) || it.value.contains(current.text, ignoreCase = true) }
        }
        val open = expanded && matches.isNotEmpty() && enabled
        ExposedDropdownMenuBox(expanded = open, onExpandedChange = { expanded = it && enabled }) {
            Editor(Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable, enabled))
            ExposedDropdownMenu(expanded = open, onDismissRequest = { expanded = false }) {
                matches.forEach { option ->
                    DropdownMenuItem(text = { Text(option.label) }, enabled = enabled, onClick = { submit(option.value) })
                }
            }
        }
    } else Editor(Modifier)
    if (overLimitField == widget.id) Text(stringResource(R.string.runner_input_limit, INPUT_LIMIT),
        Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error)
}
