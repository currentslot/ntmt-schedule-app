package ntmt.schedule.notify

import ntmt.schedule.data.Catalog
import ntmt.schedule.data.GroupWeeks
import ntmt.schedule.data.Lesson
import ntmt.schedule.data.NtmtApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScheduleCheckTest {
    private val group = "НТМТ-123"
    private val other = "НТМТ-124"
    private val lesson = Lesson("Математика", "101", "Иванов")
    private val original = mapOf(group to weeks(lesson), other to weeks(lesson))

    @Test
    fun showsOnlyChangesInSelectedGroup() {
        val before = schedule(original)
        val after = schedule(original + (other to weeks(lesson.copy(a = "222"))), date = "10.12.2026 10:15")
        assertNull(ScheduleCheck.notificationText(group, before, after))
        assertEquals(
            "Обнаружены изменения в парах. Обновлено на сайте 10.12.2026 10:15.",
            ScheduleCheck.notificationText(other, before, after),
        )
    }

    @Test
    fun showsSubgroupChangeWithUnchangedSiteTimestamp() {
        val before = schedule(original)
        val after = schedule(original + (group to weeks(lesson.copy(g = "подгруппа 2"))))
        assertEquals(
            "Появились изменения в расписании у вашей группы",
            ScheduleCheck.notificationText(group, before, after),
        )
        assertNull(ScheduleCheck.notificationText(other, before, after))
        assertNull(ScheduleCheck.notificationText(group, after, after))
        assertNull(ScheduleCheck.notificationText(group, before, schedule(original, date = "10.12.2026 10:15")))
    }

    @Test
    fun comparesAvailableFieldsWhenReadingAnOldCache() {
        val before = schedule(original, legacy = true)
        val withSubgroup = schedule(original + (group to weeks(lesson.copy(g = "подгруппа 2"))))
        assertNull(ScheduleCheck.notificationText(group, before, withSubgroup))

        val withNewLesson = schedule(original + (group to weeks(lesson.copy(p = "Петров"))))
        assertEquals(
            "Появились изменения в расписании у вашей группы",
            ScheduleCheck.notificationText(group, before, withNewLesson),
        )
        assertNull(ScheduleCheck.notificationText(other, before, withNewLesson))
        val withoutGroup = schedule(original - group)
        assertTrue(ScheduleCheck.notificationText(group, before, withoutGroup).orEmpty().startsWith("Расписание группы исчезло"))
        assertTrue(ScheduleCheck.notificationText(group, withoutGroup, before).orEmpty().startsWith("Расписание группы появилось"))
    }

    private fun weeks(value: Lesson): GroupWeeks = listOf(mapOf("ПОНЕДЕЛЬНИК" to mapOf("I" to listOf(value))))

    private fun schedule(
        groups: Map<String, GroupWeeks>,
        date: String = "10.12.2026 10:00",
        legacy: Boolean = false,
    ): Pair<Catalog, Map<String, GroupWeeks>> {
        val hash = NtmtApi.contentHash(groups)
        return Catalog(date, 2, "Семестр", groups.keys.toList(), true, "ЧЕТВЕРГ", "2026-12-10", 50,
            if (legacy) hash.substringAfter(':') else hash) to groups
    }
}
