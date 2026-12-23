package io.integapp.android

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

internal data class MediaWidget(
    val kind: String, val label: String, val path: String?, val text: String?, val source: String?
) : NativeWidget

@Composable
internal fun WidgetHost.Media(widget: MediaWidget) {
    Text(widget.label, style = MaterialTheme.typography.titleMedium)
    when (widget.kind) {
        "video", "audio" -> MediaPlayback(widget)
        "drawingPad" -> MediaDrawingPad(widget.label, enabled)
        "htmlText" -> {
            val raw = widget.source?.let { value(it) } ?: widget.text.orEmpty()
            Text(remember(raw) { mediaHtml(raw) }, style = MaterialTheme.typography.bodyLarge)
        }
    }
}
