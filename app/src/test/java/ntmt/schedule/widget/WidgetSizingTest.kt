package ntmt.schedule.widget

import org.junit.Assert.*
import org.junit.Test

class WidgetSizingTest {
    @Test fun smallWidgetLeavesRoomForLessons() {
        val small = WidgetSizing(110, 80, 1f)
        assertTrue(small.compact)
        assertFalse(small.headerFits)
        assertFalse(small.treeFits)
        assertFalse(WidgetSizing(300, 48, 1f).headerFits)
    }

    @Test fun largeFontChangesThresholds() {
        assertTrue(WidgetSizing(220, 120, 1f).headerFits)
        assertFalse(WidgetSizing(220, 120, 1.6f).headerFits)
        assertTrue(WidgetSizing(280, 190, 1.6f).headerFits)
    }

    @Test fun wrappedTitlePreservesWords() {
        val title = "Высшая математика"
        val (head, tail) = WidgetWrap.split(title, 1f, 24f) { it.length.toFloat() }
        assertEquals("", head)
        assertEquals(title, tail)
        assertEquals(title to "", WidgetWrap.split(title, 200f, 24f) { it.length.toFloat() })
    }
}
