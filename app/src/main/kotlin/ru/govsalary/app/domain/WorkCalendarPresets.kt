package ru.govsalary.app.domain

import ru.govsalary.calculation.model.CalculationPeriod
import ru.govsalary.calculation.model.WorkCalendar
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

/**
 * Производственный календарь на 2026 год из таблицы «Расчет ЗП (2026).xlsx» (строки 4–5).
 * Для других годов используется расчёт пятидневной рабочей недели (Пн–Пт) в качестве
 * базового ориентира с возможностью ручной корректировки пользователем.
 */
object WorkCalendarPresets {

    private data class MonthDays(val total: Int, val upTo15: Int)

    private val calendar2026: Map<Int, MonthDays> = mapOf(
        1 to MonthDays(total = 15, upTo15 = 4),
        2 to MonthDays(total = 19, upTo15 = 10),
        3 to MonthDays(total = 21, upTo15 = 9),
        4 to MonthDays(total = 22, upTo15 = 11),
        5 to MonthDays(total = 19, upTo15 = 9),
        6 to MonthDays(total = 21, upTo15 = 10),
        7 to MonthDays(total = 23, upTo15 = 11),
        8 to MonthDays(total = 21, upTo15 = 10),
        9 to MonthDays(total = 22, upTo15 = 11),
        10 to MonthDays(total = 22, upTo15 = 11),
        11 to MonthDays(total = 20, upTo15 = 9),
        12 to MonthDays(total = 22, upTo15 = 11),
    )

    fun forPeriod(period: CalculationPeriod): WorkCalendar {
        if (period.year == 2026) {
            val preset = calendar2026.getValue(period.month)
            return WorkCalendar(
                period = period,
                totalWorkingDays = preset.total,
                workingDaysUpTo15 = preset.upTo15,
            )
        }
        val ym = YearMonth.of(period.year, period.month)
        var total = 0
        var upTo15 = 0
        for (day in 1..ym.lengthOfMonth()) {
            val dow = LocalDate.of(period.year, period.month, day).dayOfWeek
            if (dow != DayOfWeek.SATURDAY && dow != DayOfWeek.SUNDAY) {
                total++
                if (day <= 15) upTo15++
            }
        }
        return WorkCalendar(
            period = period,
            totalWorkingDays = total,
            workingDaysUpTo15 = upTo15,
        )
    }

    fun periodsInRange(start: CalculationPeriod, end: CalculationPeriod): List<CalculationPeriod> {
        if (start > end) return emptyList()
        val result = mutableListOf<CalculationPeriod>()
        var current = start
        while (current <= end) {
            result += current
            current = if (current.month == 12) {
                CalculationPeriod(current.year + 1, 1)
            } else {
                CalculationPeriod(current.year, current.month + 1)
            }
        }
        return result
    }
}
