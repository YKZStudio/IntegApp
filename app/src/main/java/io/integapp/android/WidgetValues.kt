package io.integapp.android

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeParseException
import java.util.Locale

private val languageTag = Regex("[a-zA-Z]{2,8}(?:-[a-zA-Z0-9]{1,8})*")

/** Resolve display text only. Callers apply their own length and character rules to every variant. */
internal fun localizedText(raw: Any?, locale: Locale): String? {
    if (raw is String) return raw
    if (raw !is JSONObject || raw.length() !in 1..64 || !raw.has("default")) return null
    val variants = mutableMapOf<String, String>()
    for (tag in raw.keys()) {
        if (tag.length > 63 || !languageTag.matches(tag)) return null
        val text = raw.opt(tag) as? String ?: return null
        if (variants.put(tag.lowercase(Locale.ROOT), text) != null) return null
    }
    // Android can supply zh-Hans-CN even when a package author specified just zh-CN.
    val language = locale.language
    val candidates = listOf(
        locale.toLanguageTag(), locale.stripExtensions().toLanguageTag(),
        listOf(language, locale.script, locale.country).filter { it.isNotEmpty() }.joinToString("-"),
        "$language-${locale.script}", "$language-${locale.country}", language, "default"
    )
    return candidates.firstNotNullOfOrNull { variants[it.lowercase(Locale.ROOT)] }
}

internal data class WidgetOption(val value: String, val label: String)

internal enum class ControlKind(val wire: String) {
    Switch("switch"), Checkbox("checkbox"), Radio("radio"), Dropdown("dropdown"),
    Slider("slider"), Date("date"), Time("time"),
    ToggleButton("toggleButton"), Chips("chips"), Segmented("segmented"), Tabs("tabs"),
    MultiChoice("multiChoice"), Rating("rating"), Stepper("stepper"), NumberPicker("numberPicker"),
    RangeSlider("rangeSlider"), Calendar("calendar"), ColorPicker("colorPicker"),
    AutoComplete("autoComplete"), Search("search"), TimePicker("timePicker"), DatePicker("datePicker"),
    Spinner("spinner"), PopupMenu("popupMenu"), SeekBar("seekBar")
}

internal fun ControlKind.usesOptions(): Boolean = when (this) {
    ControlKind.Radio, ControlKind.Dropdown, ControlKind.Chips, ControlKind.Segmented,
    ControlKind.Tabs, ControlKind.MultiChoice, ControlKind.AutoComplete,
    ControlKind.Spinner, ControlKind.PopupMenu -> true
    else -> false
}

internal fun ControlKind.usesRange(): Boolean = when (this) {
    ControlKind.Slider, ControlKind.Rating, ControlKind.Stepper, ControlKind.NumberPicker,
    ControlKind.RangeSlider, ControlKind.SeekBar -> true
    else -> false
}

internal fun ControlKind.defaultRange(): IntRange = if (this == ControlKind.Rating) 0..5 else 0..100

internal fun ControlKind.validConfig(options: List<WidgetOption>, range: IntRange): Boolean {
    // The layout reader already validates each option and every translation of its label.
    if (usesOptions()) {
        if (options.size !in 1..32 || options.any { it.value.isBlank() || it.label.isBlank() ||
                it.value.length > 80 || it.label.length > 120 }) return false
        if (options.map { it.value }.toSet().size != options.size) return false
    } else if (options.isNotEmpty()) return false
    if (!usesRange()) return true
    if (range.first < -1_000_000 || range.last > 1_000_000 || range.first >= range.last) return false
    return when (this) {
        ControlKind.Rating -> range.first == 0 && range.last <= 10
        ControlKind.NumberPicker -> range.last - range.first <= 10_000
        else -> true
    }
}

/** Embedded pickers always show a real value, unlike the optional dialog fields. */
internal fun ControlKind.defaultValue(options: List<WidgetOption>, range: IntRange): String = when (this) {
    ControlKind.Switch, ControlKind.Checkbox, ControlKind.ToggleButton -> "false"
    ControlKind.Radio, ControlKind.Dropdown, ControlKind.Chips, ControlKind.Segmented,
    ControlKind.Tabs, ControlKind.Spinner, ControlKind.PopupMenu -> options.first().value
    ControlKind.MultiChoice -> "[]"
    ControlKind.Slider, ControlKind.Rating, ControlKind.Stepper,
    ControlKind.NumberPicker, ControlKind.SeekBar -> range.first.toString()
    ControlKind.RangeSlider -> "${range.first},${range.last}"
    ControlKind.Calendar, ControlKind.DatePicker -> LocalDate.now()
        .coerceIn(LocalDate.of(1900, 1, 1), LocalDate.of(2100, 12, 31)).toString()
    ControlKind.TimePicker -> LocalTime.now().withSecond(0).withNano(0).toString()
    ControlKind.ColorPicker -> "#000000"
    ControlKind.Date, ControlKind.Time, ControlKind.AutoComplete, ControlKind.Search -> ""
}

private val rgb = Regex("#[0-9A-Fa-f]{6}")
private val singleLineControl = Regex("[\\p{Cc}\\u202A-\\u202E\\u2066-\\u2069]")

/** Keep scripts, restored drafts, storage and the actual control in agreement. */
internal fun NativeWidget.Field.fieldValue(raw: String?): String {
    if (raw == null) return initial
    if (this is NativeWidget.Input) return raw.takeUtf16(INPUT_LIMIT)
    check(this is NativeWidget.Control)
    return when (kind) {
        ControlKind.Switch, ControlKind.Checkbox, ControlKind.ToggleButton -> raw.takeIf { it == "true" || it == "false" }
        ControlKind.Radio, ControlKind.Dropdown, ControlKind.Chips, ControlKind.Segmented,
        ControlKind.Tabs, ControlKind.Spinner, ControlKind.PopupMenu -> raw.takeIf { value -> options.any { it.value == value } }
        ControlKind.MultiChoice -> selectedOptions(raw, options)?.let { choiceValue(options, it) }
        ControlKind.Slider, ControlKind.Stepper, ControlKind.Rating, ControlKind.NumberPicker,
        ControlKind.SeekBar -> raw.toIntOrNull()?.coerceIn(range)?.toString()
        ControlKind.RangeSlider -> {
            val low = raw.substringBefore(',').toIntOrNull()
            val high = raw.substringAfter(',', "").toIntOrNull()
            if (low == null || high == null || low > high) null else "${low.coerceIn(range)},${high.coerceIn(range)}"
        }
        ControlKind.Date, ControlKind.Time, ControlKind.Calendar, ControlKind.DatePicker,
        ControlKind.TimePicker -> raw.takeIf { validPickerValue(kind, it) }
        ControlKind.ColorPicker -> raw.takeIf { rgb.matches(it) }?.uppercase(Locale.ROOT)
        ControlKind.AutoComplete, ControlKind.Search -> singleLineControl.replace(raw.takeUtf16(INPUT_LIMIT), " ")
    } ?: initial
}

internal fun selectedOptions(raw: String, options: List<WidgetOption>): Set<String>? {
    if (raw.length > INPUT_LIMIT) return null
    val array = try {
        readBoundedJson(raw, 32) as? JSONArray ?: return null
    } catch (_: org.json.JSONException) {
        return null
    }
    val selected = mutableSetOf<String>()
    for (index in 0 until array.length()) {
        val value = array.opt(index) as? String ?: return null
        if (options.none { it.value == value }) return null
        selected.add(value)
    }
    return selected
}

// Option values have no control characters. Escape only quotes and backslashes so Android,
// desktop org.json and the packer produce identical compact text, including for '/' and Unicode.
internal fun choiceValue(options: List<WidgetOption>, selected: Set<String>): String =
    options.filter { it.value in selected }.joinToString(",", "[", "]") {
        "\"" + it.value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
    }

private fun validPickerValue(kind: ControlKind, raw: String): Boolean {
    if (raw.isEmpty()) return kind == ControlKind.Date || kind == ControlKind.Time
    return try {
        if (kind == ControlKind.Time || kind == ControlKind.TimePicker) raw.length == 5 && LocalTime.parse(raw).second == 0
        else raw.length == 10 && LocalDate.parse(raw).year in 1900..2100
    } catch (_: DateTimeParseException) {
        false
    }
}

/** No recursive JSON structures in a list; JSONTokener itself has no depth limit on Android. */
private fun flatArray(text: String): JSONArray? {
    var quoted = false
    var escaped = false
    for (i in 1 until text.length) {
        val char = text[i]
        when {
            escaped -> escaped = false
            quoted && char == '\\' -> escaped = true
            char == '"' -> quoted = !quoted
            !quoted && char in "[{'/#" -> return null
        }
    }
    if (quoted) return null
    return try {
        val source = JSONTokener(text)
        (source.nextValue() as? JSONArray)?.takeIf { source.nextClean() == '\u0000' }
    } catch (_: org.json.JSONException) {
        null
    }
}

internal fun widgetItems(raw: String): List<String> {
    val text = raw.takeUtf16(INPUT_LIMIT).trim()
    val array = if (text.startsWith('[') && text.endsWith(']')) flatArray(text) else null
    val values = if (array == null) text.lineSequence() else (0 until array.length()).asSequence().mapNotNull {
        when (val item = array.opt(it)) {
            is String, is Boolean, is Number -> item.toString()
            else -> null
        }
    }
    return values.map { it.trim() }.filter { it.isNotEmpty() }.take(100).toList()
}
