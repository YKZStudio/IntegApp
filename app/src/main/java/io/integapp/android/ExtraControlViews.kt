package io.integapp.android

import android.content.Context
import android.text.format.DateFormat
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CalendarView
import android.widget.DatePicker
import android.widget.NumberPicker
import android.widget.PopupMenu
import android.widget.RatingBar
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TimePicker
import android.widget.ToggleButton
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** The field map, not Android hierarchy state, owns the value. Detach before applying a script,
 * storage load, or restored draft; listeners installed afterwards capture the current host only. */
@Composable
private fun <V : View> WidgetHost.PlatformControl(
    modifier: Modifier = Modifier, factory: (Context) -> V, unbind: (V) -> Unit, bind: (V) -> Unit
) {
    AndroidView(
        factory = { context -> factory(context).apply { isSaveEnabled = false; isSaveFromParentEnabled = false } },
        modifier = modifier.heightIn(min = 48.dp), onReset = null, onRelease = unbind,
        update = { view ->
            unbind(view)
            if (view.isEnabled != enabled) view.isEnabled = enabled
            bind(view)
        }
    )
}

@Composable
internal fun WidgetHost.ExtraControlView(widget: NativeWidget.Control, text: String, select: (String) -> Unit) {
    val label = widget.label
    val range = widget.range
    when (widget.kind) {
        ControlKind.ToggleButton -> {
            val on = stringResource(R.string.extra_toggle_on, label)
            val off = stringResource(R.string.extra_toggle_off, label)
            PlatformControl(factory = { ToggleButton(it).apply { isAllCaps = false } },
                unbind = { it.setOnCheckedChangeListener(null) }) { toggle ->
                toggle.textOn = on
                toggle.textOff = off
                toggle.isChecked = text == "true"
                toggle.text = if (toggle.isChecked) on else off
                toggle.setOnCheckedChangeListener { _, checked -> select(checked.toString()) }
            }
        }
        ControlKind.Spinner, ControlKind.PopupMenu -> {
            Text(label, style = MaterialTheme.typography.titleMedium)
            // Detaching closes even an open framework Spinner dialog, which has no public dismiss().
            key(enabled, widget.options) { OptionView(widget, text, select) }
        }
        ControlKind.Rating -> {
            KeyValueRow(label, "$text / ${range.last}")
            PlatformControl(Modifier.horizontalScroll(rememberScrollState()), factory = { context ->
                RatingBar(context).apply { numStars = range.last; stepSize = 1f; setIsIndicator(false) }
            }, unbind = { it.onRatingBarChangeListener = null }) { stars ->
                stars.contentDescription = label
                val rating = text.toFloat()
                if (stars.rating != rating) stars.rating = rating
                stars.setOnRatingBarChangeListener { _, value, user -> if (user) select(value.toInt().toString()) }
            }
            TextButton(onClick = { select("0") }, enabled = enabled && text != "0") {
                Text(stringResource(R.string.extra_clear, label))
            }
        }
        ControlKind.NumberPicker -> {
            KeyValueRow(label, text)
            PlatformControl(Modifier.widthIn(min = 112.dp), factory = { context ->
                // NumberPicker requires nonnegative indices. Formatting avoids a table of 10,001 strings.
                NumberPicker(context).apply {
                    minValue = 0
                    maxValue = range.last - range.first
                    wrapSelectorWheel = false
                    descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                    setFormatter { (it + range.first).toString() }
                }
            }, unbind = { it.setOnValueChangedListener(null) }) { picker ->
                picker.contentDescription = label
                val offset = text.toInt() - range.first
                if (picker.value != offset) picker.value = offset
                picker.setOnValueChangedListener { _, _, next -> select((next + range.first).toString()) }
            }
        }
        ControlKind.SeekBar -> SeekControl(widget, text, select)
        ControlKind.Calendar, ControlKind.DatePicker, ControlKind.TimePicker -> {
            KeyValueRow(label, text)
            EmbeddedPicker(widget.kind, text, select)
        }
        else -> error("Not a platform control")
    }
}

@Composable
private fun WidgetHost.SeekControl(widget: NativeWidget.Control, text: String, select: (String) -> Unit) {
    KeyValueRow(widget.label, text)
    var dragging by remember(enabled) { mutableStateOf(false) }
    var changed by remember(enabled) { mutableStateOf(false) }
    PlatformControl(Modifier.fillMaxWidth(), factory = { context ->
        SeekBar(context).apply {
            // The platform clamps each bound against the other, including during setup.
            if (widget.range.first < 0) min = widget.range.first
            max = widget.range.last
            min = widget.range.first
        }
    }, unbind = { it.setOnSeekBarChangeListener(null) }) { bar ->
        bar.contentDescription = widget.label
        val number = text.toInt()
        if (bar.progress != number) bar.progress = number
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onStartTrackingTouch(seekBar: SeekBar) {
                dragging = true
                changed = false
            }
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                if (!fromUser || !enabled) return
                if (dragging) {
                    change(widget.id, progress.toString())
                    changed = true
                } else select(progress.toString()) // Keyboard and accessibility changes do not start a drag.
            }
            override fun onStopTrackingTouch(seekBar: SeekBar) {
                dragging = false
                if (changed && enabled) event(widget.onChange)
                changed = false
            }
        })
    }
}

private class OptionButton(context: Context, options: List<WidgetOption>) : Button(context) {
    val popup = PopupMenu(context, this)
    init {
        isAllCaps = false
        options.forEachIndexed { index, option -> popup.menu.add(0, index + 1, index, option.label) }
        popup.menu.setGroupCheckable(0, true, true)
        setOnClickListener { popup.show() }
    }
    override fun onDetachedFromWindow() {
        popup.dismiss()
        super.onDetachedFromWindow()
    }
}

@Composable
private fun WidgetHost.OptionView(widget: NativeWidget.Control, text: String, select: (String) -> Unit) {
    val options = widget.options
    val index = options.indexOfFirst { it.value == text }
    if (widget.kind == ControlKind.Spinner) {
        PlatformControl(Modifier.fillMaxWidth(), factory = { context ->
            Spinner(context).apply {
                adapter = ArrayAdapter(context, android.R.layout.simple_spinner_item, options.map { it.label }).apply {
                    setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
                }
            }
        }, unbind = { it.onItemSelectedListener = null }) { spinner ->
            spinner.contentDescription = widget.label
            if (spinner.selectedItemPosition != index) spinner.setSelection(index, false)
            spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: AdapterView<*>) = Unit
                override fun onItemSelected(parent: AdapterView<*>, view: View?, position: Int, id: Long) {
                    // AdapterView can post selection notifications after a programmatic setSelection.
                    if (position != index && position == parent.selectedItemPosition && position in options.indices) {
                        select(options[position].value)
                    }
                }
            }
        }
    } else {
        val hint = stringResource(R.string.extra_options, widget.label)
        PlatformControl(factory = { OptionButton(it, options) }, unbind = { it.popup.setOnMenuItemClickListener(null) }) { button ->
            button.text = "⋮  ${options[index].label}"
            button.contentDescription = "$hint: ${options[index].label}"
            button.popup.menu.getItem(index).isChecked = true
            button.popup.setOnMenuItemClickListener { item ->
                select(options[item.itemId - 1].value)
                true
            }
        }
    }
}

// CalendarView is a ViewGroup; disabling the outer frame alone leaves day cells touchable.
private class InlineCalendar(context: Context) : CalendarView(context) {
    override fun onInterceptTouchEvent(event: MotionEvent): Boolean = !isEnabled || super.onInterceptTouchEvent(event)
}

@Composable
private fun WidgetHost.EmbeddedPicker(kind: ControlKind, text: String, select: (String) -> Unit) {
    if (kind == ControlKind.TimePicker) {
        val time = LocalTime.parse(text)
        PlatformControl(Modifier.horizontalScroll(rememberScrollState()), factory = { context ->
            TimePicker(context).apply { setIs24HourView(DateFormat.is24HourFormat(context)) }
        }, unbind = { it.setOnTimeChangedListener(null) }) { picker ->
            if (picker.hour != time.hour) picker.hour = time.hour
            if (picker.minute != time.minute) picker.minute = time.minute
            picker.setOnTimeChangedListener { _, hour, minute -> select(LocalTime.of(hour, minute).toString()) }
        }
        return
    }
    val day = LocalDate.parse(text)
    val zone = ZoneId.systemDefault()
    fun LocalDate.millis() = atStartOfDay(zone).toInstant().toEpochMilli()
    fun pick(year: Int, month: Int, date: Int) = select(LocalDate.of(year, month + 1, date).toString())
    if (kind == ControlKind.Calendar) {
        PlatformControl(Modifier.fillMaxWidth().heightIn(min = 320.dp), factory = { context ->
            InlineCalendar(context).apply {
                minDate = LocalDate.of(1900, 1, 1).millis()
                maxDate = LocalDate.of(2100, 12, 31).millis()
            }
        }, unbind = { it.setOnDateChangeListener(null) }) { calendar ->
            calendar.importantForAccessibility = if (enabled) View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
                else View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            if (Instant.ofEpochMilli(calendar.date).atZone(zone).toLocalDate() != day) {
                calendar.setDate(day.millis(), false, true)
            }
            calendar.setOnDateChangeListener { _, year, month, date -> pick(year, month, date) }
        }
    } else {
        PlatformControl(Modifier.horizontalScroll(rememberScrollState()), factory = { context ->
            DatePicker(context, null, 0, R.style.ExtraControlDatePicker).apply {
                minDate = LocalDate.of(1900, 1, 1).millis()
                maxDate = LocalDate.of(2100, 12, 31).millis()
            }
        }, unbind = { it.setOnDateChangedListener(null) }) { picker ->
            if (picker.year != day.year || picker.month != day.monthValue - 1 || picker.dayOfMonth != day.dayOfMonth) {
                picker.updateDate(day.year, day.monthValue - 1, day.dayOfMonth)
            }
            picker.setOnDateChangedListener { _, year, month, date -> pick(year, month, date) }
        }
    }
}
