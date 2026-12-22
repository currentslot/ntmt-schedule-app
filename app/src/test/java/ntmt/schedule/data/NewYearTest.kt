package ntmt.schedule.data

import java.time.LocalDate
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NewYearTest {
    @Test
    fun includesBothEndsOfTheSeasonAcrossYears() {
        assertFalse(NewYear.active(false, LocalDate.of(2026, 12, 24)))
        assertTrue(NewYear.active(false, LocalDate.of(2026, 12, 25)))
        assertTrue(NewYear.active(false, LocalDate.of(2026, 12, 31)))
        assertTrue(NewYear.active(false, LocalDate.of(2027, 1, 1)))
        assertTrue(NewYear.active(false, LocalDate.of(2027, 1, 5)))
        assertFalse(NewYear.active(false, LocalDate.of(2027, 1, 6)))
    }

    @Test
    fun manualSwitchAlsoWorksOutsideTheSeason() {
        assertTrue(NewYear.active(true, LocalDate.of(2026, 12, 16)))
    }
}
