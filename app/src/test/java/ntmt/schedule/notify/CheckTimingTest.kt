package ntmt.schedule.notify

import java.time.LocalTime
import org.junit.Assert.*
import org.junit.Test

class CheckTimingTest {
    @Test fun delayedMorningStaysOnSameDay() {
        assertFalse(CheckTiming.morning(LocalTime.of(7, 29), "07:30"))
        assertTrue(CheckTiming.morning(LocalTime.of(7, 30), "07:30"))
        assertTrue(CheckTiming.morning(LocalTime.of(11, 29), "07:30"))
        assertFalse(CheckTiming.morning(LocalTime.of(11, 30), "07:30"))
        assertFalse(CheckTiming.morning(LocalTime.of(0, 10), "23:55"))
        assertFalse(CheckTiming.morning(LocalTime.NOON, "bad"))
    }

    @Test fun fallbackIntervalsAndClockReset() {
        val minute = 60_000L
        assertTrue(CheckTiming.due(minute, 0, true))
        assertFalse(CheckTiming.due(30 * minute, minute, false))
        assertTrue(CheckTiming.due(31 * minute, minute, false))
        assertFalse(CheckTiming.due(31 * minute, minute, true))
        assertTrue(CheckTiming.due(121 * minute, minute, true))
        assertTrue(CheckTiming.due(minute, 2 * minute, true))
    }
}
