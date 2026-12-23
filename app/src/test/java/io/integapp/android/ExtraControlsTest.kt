package io.integapp.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class ExtraControlsTest {
    private val choices = listOf(WidgetOption("b", "乙"), WidgetOption("a", "甲"))

    private fun control(
        kind: ControlKind, range: IntRange = kind.defaultRange(),
        options: List<WidgetOption> = if (kind.usesOptions()) choices else emptyList(),
        initial: String = kind.defaultValue(options, range)
    ) = NativeWidget.Control("field", "Label", "saved", initial, kind, options, range, "changed")

    @Test fun classificationsAndDefaultsCoverExistingAndNewControls() {
        val kinds = ControlKind.entries
        assertEquals(kinds.size, kinds.map { it.wire }.distinct().size)
        assertEquals(setOf("radio", "dropdown", "chips", "segmented", "tabs", "multiChoice", "autoComplete",
            "spinner", "popupMenu"), kinds.filter { it.usesOptions() }.map { it.wire }.toSet())
        assertEquals(setOf("slider", "rating", "stepper", "numberPicker", "rangeSlider", "seekBar"),
            kinds.filter { it.usesRange() }.map { it.wire }.toSet())
        for (kind in kinds) {
            val field = control(kind)
            assertTrue(kind.wire, kind.validConfig(field.options, field.range))
            assertEquals(kind.wire, field.initial, field.fieldValue(null))
            assertEquals(kind.wire, field.initial, field.fieldValue(field.initial))
            if (kind.usesOptions()) {
                assertFalse(kind.validConfig(emptyList(), field.range))
                assertFalse(kind.validConfig(choices + choices, field.range))
                assertFalse(kind.validConfig(List(33) { WidgetOption("$it", "Label") }, field.range))
            }
        }
    }

    @Test fun optionFieldsUseValuesRatherThanTranslatedLabels() {
        for (kind in ControlKind.entries.filter { it.usesOptions() && it != ControlKind.MultiChoice && it != ControlKind.AutoComplete }) {
            val field = control(kind)
            assertEquals("b", field.initial)
            assertEquals("a", field.fieldValue("a"))
            assertEquals("b", field.fieldValue("甲"))
        }
        val toggle = control(ControlKind.ToggleButton)
        assertEquals("false", toggle.initial)
        assertEquals("true", toggle.fieldValue("true"))
        assertEquals("false", toggle.fieldValue("1"))
    }

    @Test fun multiChoiceUsesBoundedJsonAndCanonicalOptionOrder() {
        val field = control(ControlKind.MultiChoice, initial = "[\"a\"]")
        assertEquals("[]", field.fieldValue("[]"))
        assertEquals("[\"b\",\"a\"]", field.fieldValue("[ \"a\", \"b\", \"a\" ]"))
        for (bad in listOf("[\"bad\"]", "a,b", "['a']", "[1]", "[null]", "[{}]", "[\"b\"]!", "[\"b\",]",
            "[".repeat(4000) + "]".repeat(4000), " ".repeat(INPUT_LIMIT) + "[]")) {
            assertEquals(field.initial, field.fieldValue(bad))
        }
        val special = WidgetOption("甲/,\"\\", "Label")
        val encoded = choiceValue(listOf(special), setOf(special.value))
        assertEquals("[\"甲/,\\\"\\\\\"]", encoded)
        assertEquals(encoded, control(ControlKind.MultiChoice, options = listOf(special)).fieldValue(encoded))
        val maximum = List(32) { WidgetOption("$it" + "\\".repeat(78), "Item $it") }
        val all = choiceValue(maximum, maximum.map { it.value }.toSet())
        assertTrue(all.length in 81..INPUT_LIMIT)
        assertEquals(all, control(ControlKind.MultiChoice, options = maximum).fieldValue(all))
    }

    @Test fun rangesBoundPlatformWidgetsAndNormalizeIntegerStrings() {
        for (kind in ControlKind.entries.filter { it.usesRange() }) {
            assertFalse(kind.validConfig(emptyList(), 5..5))
            assertFalse(kind.validConfig(emptyList(), -1_000_001..10))
            assertFalse(kind.validConfig(emptyList(), 0..1_000_001))
            if (kind == ControlKind.Rating || kind == ControlKind.RangeSlider) continue
            val field = control(kind, -4..9)
            assertEquals("-4", field.initial)
            assertEquals("9", field.fieldValue("10"))
            assertEquals("-4", field.fieldValue("-5"))
            assertEquals("3", field.fieldValue("+003"))
            assertEquals("-4", field.fieldValue("1.5"))
        }
        assertTrue(ControlKind.NumberPicker.validConfig(emptyList(), -5000..5000))
        assertFalse(ControlKind.NumberPicker.validConfig(emptyList(), -5000..5001))
        assertEquals(0..5, ControlKind.Rating.defaultRange())
        assertTrue(ControlKind.Rating.validConfig(emptyList(), 0..10))
        assertFalse(ControlKind.Rating.validConfig(emptyList(), 1..5))
        assertFalse(ControlKind.Rating.validConfig(emptyList(), 0..11))
        assertEquals("5", control(ControlKind.Rating).fieldValue("7"))
    }

    @Test fun rangeSliderOrdersTwoHandlesAndPreservesEqualEndpoints() {
        val slider = control(ControlKind.RangeSlider, -10..10)
        assertEquals("-10,10", slider.initial)
        assertEquals("-10,8", slider.fieldValue("-12,8"))
        assertEquals("0,0", slider.fieldValue("0,0"))
        for (bad in listOf("4,1", "1", "0,", "1,2,3", "x,2", "", "[1,2]")) {
            assertEquals(slider.initial, slider.fieldValue(bad))
        }
    }

    @Test fun embeddedPickersNeverRestoreAnEmptyOrInvalidValue() {
        for (kind in listOf(ControlKind.Calendar, ControlKind.DatePicker)) {
            assertTrue(LocalDate.parse(control(kind).initial).year in 1900..2100)
            val date = control(kind, initial = "2028-02-29")
            for (bad in listOf("2025-02-29", "1899-12-31", "2101-01-01", "")) assertEquals(date.initial, date.fieldValue(bad))
            assertEquals("2100-12-31", date.fieldValue("2100-12-31"))
        }
        assertEquals(0, LocalTime.parse(control(ControlKind.TimePicker).initial).second)
        val time = control(ControlKind.TimePicker, initial = "09:30")
        for (bad in listOf("", "9:30", "24:00", "23:59:00")) assertEquals(time.initial, time.fieldValue(bad))
        assertEquals("23:59", time.fieldValue("23:59"))
        assertEquals("", control(ControlKind.Date, initial = "2028-02-29").fieldValue(""))
        assertEquals("", control(ControlKind.Time, initial = "09:30").fieldValue(""))
    }

    @Test fun colorsAndFreeTextRoundTripAsStrings() {
        val color = control(ControlKind.ColorPicker)
        assertEquals("#ABC012", color.fieldValue("#abc012"))
        for (bad in listOf("#FFF", "#FFFFFF00", "red", "123456", "#gggggg")) assertEquals("#000000", color.fieldValue(bad))
        for (kind in listOf(ControlKind.AutoComplete, ControlKind.Search)) {
            val field = control(kind)
            assertEquals("", field.initial)
            assertEquals("自由 输入", field.fieldValue("自由\n输入"))
            assertEquals(8191, field.fieldValue("a".repeat(8191) + "😀").length)
        }
    }
}
