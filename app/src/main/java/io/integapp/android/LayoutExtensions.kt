package io.integapp.android

import org.json.JSONObject

internal const val GROUP_DEPTH = 6
internal const val GROUP_SIZE = 32
internal const val GROUP_BUDGET = 256
internal val groupKinds = setOf("row", "column", "flowRow", "stack", "gridLayout", "surface", "horizontalScroll",
    "expandable", "bottomSheet", "dialogPanel", "pager", "toolbar", "bottomBar")
internal val labeledGroups = setOf("expandable", "bottomSheet", "dialogPanel")
internal val buttonKinds = setOf("button", "textButton", "tonalButton", "outlinedButton", "elevatedButton",
    "iconButton", "imageButton", "fab", "extendedFab")
internal val mediaKinds = setOf("video", "audio", "drawingPad", "htmlText")
internal val inputTypes = setOf("text", "number", "decimal", "phone", "email", "uri", "password", "pin")
internal val navigationKinds = setOf("none", "bottom", "tabs", "rail", "drawer", "auto")
internal val actionIcons = setOf("add", "back", "check", "close", "delete", "edit", "favorite", "home", "info", "menu",
    "more", "next", "person", "play", "refresh", "search", "send", "settings", "share", "star")

internal data class WidgetGroup(
    val kind: String, val label: String?, val children: List<NativeWidget>, val gap: Int, val columns: Int
) : NativeWidget

internal data class WidgetSpace(val verticalLine: Boolean, val size: Int) : NativeWidget
internal data class StyledWidget(val content: NativeWidget, val style: WidgetStyle) : NativeWidget
internal val NativeWidget.bare get() = if (this is StyledWidget) content else this
internal val NativeWidget.decor get() = (this as? StyledWidget)?.style ?: WidgetStyle.Default
internal val NativeWidget.pin: String? get() = when (val raw = bare) {
    is WidgetGroup -> raw.kind.takeIf { it == "toolbar" || it == "bottomBar" }
    is NativeWidget.Button -> if (raw.kind == "fab" || raw.kind == "extendedFab") "fab" else null
    else -> null
}

/** Pre-order iteration preserves existing module indices; the outer widgets array stays lazy. */
internal fun NativeWidget.tree(): Sequence<NativeWidget> = sequence {
    yield(this@tree)
    when (val raw = this@tree) {
        is StyledWidget -> yieldAll(raw.content.tree())
        is WidgetGroup -> for (child in raw.children) yieldAll(child.tree())
        is NativeWidget.Card -> for (child in raw.children) yieldAll(child.tree())
        else -> Unit
    }
}

internal data class WidgetStyle(
    val width: Int? = null, val height: Int? = null, val weight: Int = 1, val fill: Boolean = false,
    val padding: Int = 0, val radius: Int = 0, val background: Long? = null, val color: Long? = null,
    val border: Long? = null, val borderWidth: Int = 1, val elevation: Int = 0,
    val fontSize: Int? = null, val bold: Boolean = false, val italic: Boolean = false,
    val align: String = "start", val visibleWhen: String? = null, val enabledWhen: String? = null,
    val expected: String = "true"
) {
    companion object { val Default = WidgetStyle() }
}

private val colorPattern = Regex("#(?:[0-9a-fA-F]{2})?[0-9a-fA-F]{6}")
private val styleKeys = setOf("width", "height", "weight", "fill", "padding", "radius", "background", "color",
    "border", "borderWidth", "elevation", "fontSize", "bold", "italic", "align", "visibleWhen", "enabledWhen", "equals")

internal fun JSONObject.widgetStyle(): WidgetStyle {
    if (keys().asSequence().any { it !in styleKeys }) invalid("style")
    fun length(key: String, range: IntRange): Int? = if (!has(key)) null else
        (opt(key) as? Int)?.takeIf { it in range } ?: invalid(key)
    fun color(key: String): Long? {
        if (!has(key)) return null
        val hex = layoutText(key, 9)
        if (!colorPattern.matches(hex)) invalid(key)
        return hex.drop(1).let { if (it.length == 6) "FF$it" else it }.toLong(16)
    }
    fun optional(key: String, size: Int = 40) = if (has(key)) layoutText(key, size) else null
    val align = optional("align") ?: "start"
    if (align != "start" && align != "center" && align != "end") invalid("align")
    if (has("equals") && !has("visibleWhen") && !has("enabledWhen")) invalid("equals")
    if (has("width") && (has("weight") || flag("fill"))) invalid("width")
    return WidgetStyle(length("width", 1..2048), length("height", 1..2048), length("weight", 1..100) ?: 1,
        flag("fill"), length("padding", 0..96) ?: 0, length("radius", 0..128) ?: 0,
        color("background"), color("color"), color("border"), length("borderWidth", 1..16) ?: 1,
        length("elevation", 0..24) ?: 0, length("fontSize", 8..96), flag("bold"), flag("italic"), align,
        optional("visibleWhen"), optional("enabledWhen"), optional("equals", 240) ?: "true")
}

internal fun JSONObject.flag(key: String) = if (has(key)) opt(key) as? Boolean ?: invalid(key) else false
