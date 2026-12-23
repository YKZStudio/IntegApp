package io.integapp.android

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Locale

class DisplayWidgetsTest {
    private fun widget(kind: String) = JSONObject().put("type", kind).put("label", "Label")

    private fun parse(vararg widgets: JSONObject): DisplayWidget {
        val builder = NativeLayout.Builder(emptySet(), Locale.CHINA)
        widgets.forEach { builder.add(it) }
        return builder.build(File(".")).widgets.first() as DisplayWidget
    }

    @Test fun allDisplayTypesSupportFieldReferencesAndOnlySomeRequireContent() {
        val required = setOf("table", "barChart", "lineChart", "pieChart", "carousel", "circularProgress",
            "toast", "snackbar", "tooltip", "selectableText", "marquee")
        val actions = setOf("banner", "listItem", "assistChip", "topAppBar")
        val optional = setOf("badge", "avatar", "icon", "loading", "skeleton", "analogClock", "digitalClock", "chronometer")
        assertEquals(required, displayContentRequired)
        assertEquals(actions, displayActions)
        assertEquals(required + actions + optional, displayKinds)
        val input = widget("input").put("id", "data")
        for (kind in displayKinds) {
            val field = parse(widget(kind).put("source", "data"), input)
            assertEquals(DisplayWidget(kind, "Label", null, "data", 0..100, null), field)
            assertEquals(field.copy(label = "New"), field.withModuleLabel("New"))
            assertThrows(PackageError::class.java) { parse(widget(kind).put("source", "data").put("text", "x"), input) }
            if (kind in required) assertThrows(PackageError::class.java) { parse(widget(kind)) }
            else assertNull(parse(widget(kind)).text)
            if (kind !in actions) {
                assertThrows(PackageError::class.java) {
                    NativeLayout.Builder(emptySet(), Locale.US).add(widget(kind).put("text", "x").put("script", "run"))
                }
            } else {
                val builder = NativeLayout.Builder(emptySet(), Locale.US)
                builder.add(widget(kind).put("script", "missing"))
                assertThrows(PackageError::class.java) { builder.build(File(".")) }
            }
        }
    }

    @Test fun validatesAllLocalesAndLinksAndLimitsRangesToRings() {
        val label = JSONObject().put("default", "Water").put("zh", "用水量")
        val text = JSONObject().put("default", "Mon:3\nTue:4").put("zh", "周一:3\n周二:4")
        val chart = parse(widget("lineChart").put("label", label).put("text", text))
        assertEquals("用水量", chart.label)
        assertEquals("周一:3\n周二:4", chart.text)
        val range = parse(widget("circularProgress").put("text", "0").put("min", -3).put("max", 5))
        assertEquals(-3..5, range.range)
        for (bad in listOf(
            widget("badge").put("source", "missing"), widget("loading").put("min", 0),
            widget("avatar").put("max", 100), widget("toast").put("text", "a".repeat(8193)),
            widget("table").put("text", "a").put("label", "a".repeat(241)),
            widget("badge").put("text", text.put("fr", "bad\u202e")),
            widget("circularProgress").put("text", "0").put("min", 100),
            widget("circularProgress").put("text", "0").put("max", 1_000_001)
        )) assertThrows(PackageError::class.java) { parse(bad) }
    }

    @Test fun progressClampsAndRejectsNonFiniteNumbers() {
        assertEquals(.5f, displayProgress(" -2.5 ", -10..5), 0f)
        assertEquals(1f, displayProgress("200", 0..100), 0f)
        for (bad in listOf("", "-200", "NaN", "Infinity", "1e309", "20%")) {
            assertEquals(0f, displayProgress(bad, -10..10), 0f)
        }
    }

    @Test fun tableBoundsWorkAndShortRowsDoNotShiftCells() {
        val rows = displayRows(" Month | Low | High \r\n\r\nJan||5\nFeb|3\nMar|1|4|ignored")
        assertEquals(listOf(listOf("Month", "Low", "High"), listOf("Jan", "", "5"),
            listOf("Feb", "3", ""), listOf("Mar", "1", "4")), rows)
        assertEquals(listOf("", "B"), displayRows("1\t2\n\tB").last())
        assertTrue(displayRows("   \n").isEmpty())
        val bounded = displayRows("a|b|c|d|e|f|g|h|i\n".repeat(130))
        assertEquals(101, bounded.size)
        assertTrue(bounded.all { it.size == 8 })
    }

    @Test fun signedSeriesAlwaysIncludesZeroAndKeepsOriginalValues() {
        val series = checkNotNull(displaySeries("08:30:-10\nbad\n:4\n12:00：0\nDay:10.00\nNext:NaN", false))
        assertEquals(.5f, series.zero, 0f)
        assertEquals(listOf("08:30", "12:00", "Day"), series.points.map { it.name })
        assertEquals(listOf(0f, .5f, 1f), series.points.map { it.fraction })
        assertEquals("10.00", series.points.last().value)
        assertEquals(24, displaySeries("A:5\n".repeat(100), false)?.points?.size)
        assertEquals(0f, displaySeries("Zero:0", false)!!.points.single().fraction, 0f)
        assertNull(displaySeries("A:Infinity\nB:1e309\nC:--", false))
    }

    @Test fun chartNormalizationAvoidsOverflowAndImpossiblePieTotals() {
        assertNull(displaySeries("A:-1\nB:0", true))
        val pie = checkNotNull(displaySeries("A:1e308\nB:1e308\nC:-9", true))
        assertEquals(listOf(.5f, .5f), pie.points.map { it.fraction })
        val line = checkNotNull(displaySeries("A:-1.7e308\nB:1.7e308", false))
        assertEquals(listOf(0f, 1f), line.points.map { it.fraction })
        assertEquals(.5f, line.zero, 0f)
    }
}
