package io.integapp.android

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** First nonblank line determines both width and delimiter. Preserve empty interior cells. */
internal fun displayRows(raw: String): List<List<String>> {
    val rows = raw.takeUtf16(INPUT_LIMIT).lineSequence().filter { it.isNotBlank() }.take(101).toList()
    val header = rows.firstOrNull() ?: return emptyList()
    val separator = if ('|' in header) '|' else '\t'
    val width = (1 + header.count { it == separator }).coerceAtMost(8)
    return rows.map { row ->
        val cells = row.split(separator, limit = width + 1)
        List(width) { cells.getOrNull(it)?.trim().orEmpty() }
    }
}

@Composable
internal fun DisplayTable(text: String, enabled: Boolean) {
    val rows = remember(text) { displayRows(text) }
    val header = rows.firstOrNull() ?: return Text(stringResource(R.string.widget_empty))
    val colors = MaterialTheme.colorScheme
    var expanded by remember(text) { mutableIntStateOf(-1) }
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = colors.surfaceContainerLow) {
        BoxWithConstraints {
            val cellWidth = maxOf(108.dp, maxWidth / header.size)
            // Header and body share one horizontal scroll position; only the body scrolls vertically.
            Column(Modifier.horizontalScroll(rememberScrollState())) {
                Row(Modifier.background(colors.secondaryContainer)) {
                    header.forEach { value ->
                        Text(value, Modifier.width(cellWidth).padding(10.dp).semantics { heading() },
                            color = colors.onSecondaryContainer, style = MaterialTheme.typography.labelLarge,
                            maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                }
                LazyColumn(Modifier.width(cellWidth * header.size).heightIn(max = 264.dp)) {
                    items(rows.size - 1) { index ->
                        TableRow(header, rows[index + 1], cellWidth, index % 2 == 1, expanded == index, enabled) {
                            expanded = if (expanded == index) -1 else index
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TableRow(
    headers: List<String>, row: List<String>, width: Dp, shaded: Boolean, expanded: Boolean, enabled: Boolean,
    toggle: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val action = stringResource(if (expanded) R.string.display_collapse else R.string.display_expand)
    Row(
        Modifier.background(if (shaded) colors.surfaceContainerHigh else colors.surfaceContainerLow)
            .clickable(enabled = enabled, onClickLabel = action, onClick = toggle).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        row.forEachIndexed { index, value ->
            val cell = value.ifBlank { "—" }
            Text(cell, Modifier.width(width).padding(10.dp).clearAndSetSemantics {
                contentDescription = "${headers[index]}: $cell"
            }, style = MaterialTheme.typography.bodyMedium,
                maxLines = if (expanded) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun DisplayCarousel(text: String, enabled: Boolean) {
    val cards = remember(text) { widgetItems(text) }
    if (cards.isEmpty()) return Text(stringResource(R.string.widget_empty))
    key(text) {
        val pager = rememberPagerState { cards.size }
        val scope = rememberCoroutineScope()
        val page = pager.currentPage
        val colors = MaterialTheme.colorScheme
        HorizontalPager(state = pager, userScrollEnabled = enabled, pageSpacing = 12.dp, modifier = Modifier.fillMaxWidth()) { index ->
            Surface(
                Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
                color = if (index % 2 == 0) colors.primaryContainer else colors.tertiaryContainer
            ) {
                Box(Modifier.heightIn(min = 112.dp, max = 240.dp).padding(18.dp), contentAlignment = Alignment.Center) {
                    Text(cards[index], Modifier.verticalScroll(rememberScrollState()),
                        style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                }
            }
        }
        Row(
            Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(enabled = enabled && page > 0, onClick = { scope.launch { pager.animateScrollToPage(page - 1) } }) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.display_previous))
            }
            Text(stringResource(R.string.display_position, page + 1, cards.size),
                Modifier.padding(horizontal = 10.dp).semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.labelLarge)
            IconButton(enabled = enabled && page < cards.lastIndex, onClick = { scope.launch { pager.animateScrollToPage(page + 1) } }) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.display_next))
            }
        }
    }
}
