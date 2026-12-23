package io.integapp.android

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal val WidgetStyle.alignment get() = when (align) {
    "center" -> Alignment.CenterHorizontally
    "end" -> Alignment.End
    else -> Alignment.Start
}

internal fun WidgetStyle.typography(base: TextStyle) = base.copy(
    color = color?.let { Color(it) } ?: base.color,
    fontSize = fontSize?.sp ?: base.fontSize,
    lineHeight = fontSize?.let { (it * 1.35f).sp } ?: base.lineHeight,
    fontWeight = if (bold) FontWeight.Bold else base.fontWeight,
    fontStyle = if (italic) FontStyle.Italic else base.fontStyle,
    textAlign = when (align) { "center" -> TextAlign.Center; "end" -> TextAlign.End; else -> TextAlign.Start }
)

internal fun Modifier.widgetStyle(s: WidgetStyle): Modifier {
    if (s === WidgetStyle.Default) return this
    var mod = when {
        s.width != null -> width(s.width.dp)
        s.fill -> fillMaxWidth()
        else -> this
    }
    if (s.height != null) mod = mod.height(s.height.dp)
    val shape = RoundedCornerShape(s.radius.dp)
    if (s.elevation > 0) mod = mod.shadow(s.elevation.dp, shape)
    if (s.radius > 0 || s.height != null || s.width != null) mod = mod.clip(shape)
    if (s.background != null) mod = mod.background(Color(s.background), shape)
    if (s.border != null) mod = mod.border(s.borderWidth.dp, Color(s.border), shape)
    return if (s.padding > 0) mod.padding(s.padding.dp) else mod
}

@Composable
internal fun WidgetHost.Editor(widget: NativeWidget.Input, style: WidgetStyle) {
    val id = widget.id
    val keyboard = when (widget.inputType) {
        "decimal" -> KeyboardType.Decimal
        "number" -> KeyboardType.Number
        "phone" -> KeyboardType.Phone
        "email" -> KeyboardType.Email
        "uri" -> KeyboardType.Uri
        "password" -> KeyboardType.Password
        "pin" -> KeyboardType.NumberPassword
        else -> KeyboardType.Text
    }
    val mask = keyboard == KeyboardType.Password || keyboard == KeyboardType.NumberPassword
    val transform = if (mask) PasswordVisualTransformation() else VisualTransformation.None
    val manager = LocalFocusManager.current
    val options = KeyboardOptions(keyboardType = keyboard,
        imeAction = if (widget.onSubmit == null) ImeAction.Default else ImeAction.Done)
    val actions = if (widget.onSubmit == null) KeyboardActions.Default else KeyboardActions(onDone = {
        if (enabled && !widget.readOnly) { manager.clearFocus(); event(widget.onSubmit) }
    })
    val limit = overLimitField == id
    val support: (@Composable () -> Unit)? = if (limit || widget.supportingText != null) {
        {
            if (limit) Text(stringResource(R.string.runner_input_limit, INPUT_LIMIT))
            else Text(widget.supportingText.orEmpty())
        }
    } else null
    val hint: (@Composable () -> Unit)? = widget.placeholder?.let { { Text(it) } }
    val lines = minOf(widget.lines, (inputHeight / 28.dp).toInt().coerceAtLeast(1))
    val modifier = Modifier.fillMaxWidth().heightIn(max = inputHeight)
    val typography = style.typography(MaterialTheme.typography.bodyLarge)
    if (widget.filled) TextField(
        value = fields.getValue(id), onValueChange = { edit(id, it) }, modifier = modifier,
        readOnly = !enabled || widget.readOnly, label = { Text(widget.label) }, placeholder = hint,
        supportingText = support, isError = limit, singleLine = widget.lines == 1, minLines = lines,
        keyboardOptions = options, keyboardActions = actions, visualTransformation = transform, textStyle = typography
    ) else OutlinedTextField(
        value = fields.getValue(id), onValueChange = { edit(id, it) }, modifier = modifier,
        readOnly = !enabled || widget.readOnly, label = { Text(widget.label) }, placeholder = hint,
        supportingText = support, isError = limit, singleLine = widget.lines == 1, minLines = lines,
        keyboardOptions = options, keyboardActions = actions, visualTransformation = transform, textStyle = typography
    )
}

private fun actionIcon(name: String?) = when (name) {
    "back" -> Icons.AutoMirrored.Filled.ArrowBack
    "next" -> Icons.AutoMirrored.Filled.ArrowForward
    "send" -> Icons.AutoMirrored.Filled.Send
    "check" -> Icons.Default.Check
    "close" -> Icons.Default.Close
    "delete" -> Icons.Default.Delete
    "edit" -> Icons.Default.Edit
    "favorite" -> Icons.Default.Favorite
    "home" -> Icons.Default.Home
    "info" -> Icons.Default.Info
    "menu" -> Icons.Default.Menu
    "more" -> Icons.Default.MoreVert
    "person" -> Icons.Default.Person
    "play" -> Icons.Default.PlayArrow
    "refresh" -> Icons.Default.Refresh
    "search" -> Icons.Default.Search
    "settings" -> Icons.Default.Settings
    "share" -> Icons.Default.Share
    "star" -> Icons.Default.Star
    else -> Icons.Default.Add
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun WidgetHost.ActionButton(widget: NativeWidget.Button, index: Int, style: WidgetStyle) {
    val click = { press(index, widget) }
    val mod = if (style.fill || style.width != null) Modifier.fillMaxWidth() else Modifier
    val body: @Composable RowScope.() -> Unit = {
        if (widget.icon != null) {
            Icon(actionIcon(widget.icon), null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(widget.label, style = style.typography(MaterialTheme.typography.labelLarge))
    }
    when (widget.kind) {
        "imageButton" -> Surface(onClick = click, enabled = enabled, shape = MaterialTheme.shapes.medium, modifier = mod) {
            AppPicture(store, app, NativeWidget.Picture(checkNotNull(widget.path), widget.label))
        }
        "iconButton" -> IconButton(onClick = click, enabled = enabled) {
            Icon(actionIcon(widget.icon), widget.label, tint = style.color?.let { Color(it) } ?: LocalContentColor.current)
        }
        "fab", "extendedFab" -> {
            // Surface supplies disabled semantics (the Material FAB API has no enabled state).
            val scheme = MaterialTheme.colorScheme
            Surface(onClick = click, enabled = enabled, shape = MaterialTheme.shapes.large, shadowElevation = 5.dp,
                color = if (enabled) scheme.primaryContainer else scheme.surfaceContainerHighest) {
                Row(Modifier.sizeIn(minWidth = 56.dp, minHeight = 56.dp).padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    Icon(actionIcon(widget.icon), widget.label.takeIf { widget.kind == "fab" })
                    if (widget.kind == "extendedFab") Text(widget.label, Modifier.padding(start = 8.dp),
                        style = style.typography(MaterialTheme.typography.labelLarge), maxLines = 1)
                }
            }
        }
        "textButton" -> TextButton(click, modifier = mod, enabled = enabled, content = body)
        "outlinedButton" -> OutlinedButton(click, modifier = mod, enabled = enabled, content = body)
        "tonalButton" -> FilledTonalButton(click, modifier = mod, enabled = enabled, content = body)
        "elevatedButton" -> ElevatedButton(click, modifier = mod, enabled = enabled, content = body)
        else -> Button(onClick = click, modifier = mod, shapes = ButtonDefaults.shapes(), enabled = enabled, content = body)
    }
}
