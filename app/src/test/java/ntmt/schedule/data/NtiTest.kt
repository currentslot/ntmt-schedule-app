package ntmt.schedule.data

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class NtiTest {
    @Test fun sessionUsesCalendarDates() {
        val date = LocalDate.of(2026, 12, 22)
        val day = Nti.day("ВТОРНИК  \n22.12.2026г.")
        val slots = mapOf("9.00" to listOf(Lesson("Зачёт", "101", null)))
        val weeks = listOf(mapOf(day to slots))
        assertEquals(slots, NtmtApi.slotsFor(weeks, date))
        assertTrue(NtmtApi.slotsFor(weeks, date.plusWeeks(1)).isEmpty())
    }

    @Test fun timesDoNotMixSchoolsOrInventExamEnds() {
        val group = Nti.PREFIX + "Т-123"
        assertEquals("12:30–13:50", NtmtApi.pairTime(group, "III"))
        assertEquals("12:40–14:00", NtmtApi.pairTime("ТО-123", "III"))
        assertEquals("18:00–19:20", Nti.time("I - В"))
        assertEquals("9:00", Nti.time("9.00"))
        assertTrue(NtmtApi.pairRanges(group, "9.00-1п/гр. 11.00-2п/гр.").isEmpty())
        assertTrue(Nti.start("9.00") < Nti.start("10.30"))
    }

    @Test fun documentLinksAreRestrictedToSchoolFiles() {
        val links = Nti.documents("""<a href="/data/pages/103/file.xlsx"><img src="x">Сессия</a>
          <a href="/data/pages/103/file.xlsx">Копия</a>
          <a href="https://elsewhere.test/other.pdf">Не расписание</a>
          <a href="/data/pages/103/other.apk">Не документ</a>""")
        assertEquals(listOf("Сессия" to "https://nti.urfu.ru/data/pages/103/file.xlsx"), links)
    }
}
