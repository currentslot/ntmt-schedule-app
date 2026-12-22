package ntmt.schedule.data

import java.time.LocalDate
import java.time.MonthDay

internal object NewYear {
    private val seasonStart = MonthDay.of(12, 25)
    private val seasonEnd = MonthDay.of(1, 5)

    fun active(manual: Boolean, date: LocalDate = NtmtApi.today()): Boolean {
        val day = MonthDay.from(date)
        return manual || day >= seasonStart || day <= seasonEnd
    }
}
