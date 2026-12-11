package ru.govsalary.app.domain

import ru.govsalary.calculation.config.CalculationConfiguration
import ru.govsalary.calculation.config.TaxParameters
import ru.govsalary.calculation.engine.SalaryCalculationEngine
import ru.govsalary.calculation.model.Allowance
import ru.govsalary.calculation.model.AllowanceType
import ru.govsalary.calculation.model.CalculationPeriod
import ru.govsalary.calculation.model.PaymentType
import ru.govsalary.calculation.model.Premium
import ru.govsalary.calculation.model.SalaryCalculationResult
import ru.govsalary.calculation.model.SalaryParameters
import ru.govsalary.calculation.model.WorkCalendar
import ru.govsalary.data.local.db.entity.SalaryHistoryEntity
import ru.govsalary.data.local.db.entity.ValueSource
import ru.govsalary.data.repository.SalaryHistoryRepository
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate

/**
 * Параметры расчёта одного месяца (сохранено для совместимости с существующими тестами).
 */
data class CalculatorInput(
    val year: Int,
    val month: Int,
    val baseSalary: BigDecimal,
    val rankSalary: BigDecimal,
    val monthlyBonusRate: BigDecimal,
    val seniorityRate: BigDecimal,
    val specialConditionsRate: BigDecimal,
    val stateSecretRate: BigDecimal,
    val premium: BigDecimal,
    val totalWorkingDays: Int,
    val workingDaysUpTo15: Int,
    val actualWorkedDaysUpTo15: Int,
    val actualWorkedDaysAfter15: Int,
    val previousMonthTotalWorkingDays: Int?,
    val previousMonthWorkingDaysUpTo15: Int?,
    val previousMonthActualWorkedDaysAfter15: Int?,
)

/**
 * Параметры расчёта за выбранный период «С ... по ...».
 * Должностной оклад, оклад за классный чин и коэффициенты надбавок — постоянные для всего периода.
 */
data class PeriodCalculatorInput(
    val startYear: Int,
    val startMonth: Int,
    val endYear: Int,
    val endMonth: Int,
    val baseSalary: BigDecimal,
    val rankSalary: BigDecimal,
    val monthlyBonusCoeff: BigDecimal,
    val stateSecretCoeff: BigDecimal,
    val specialConditionsCoeff: BigDecimal,
    val seniorityCoeff: BigDecimal,
    val monthlyPremium: BigDecimal,
    /** Необязательное переопределение рабочих дней — применяется, если выбран ровно 1 месяц. */
    val singleMonthTotalWorkingDays: Int? = null,
    val singleMonthWorkingDaysUpTo15: Int? = null,
    val singleMonthActualWorkedDaysUpTo15: Int? = null,
    val singleMonthActualWorkedDaysAfter15: Int? = null,
)

data class PeriodCalculationSummary(
    val startPeriod: CalculationPeriod,
    val endPeriod: CalculationPeriod,
    val monthlyAccrued: BigDecimal,
    val monthlyNdfl: BigDecimal,
    val monthlyNetBase: BigDecimal,
    val totalAccrued: BigDecimal,
    val totalNdfl: BigDecimal,
    val totalPayout: BigDecimal,
    val totalAdvance: BigDecimal,
    val totalFinalPay: BigDecimal,
    val totalPremium: BigDecimal,
    val months: List<SalaryCalculationResult>,
)

class CalculatorUseCases(
    private val engine: SalaryCalculationEngine,
    private val salaryHistoryRepository: SalaryHistoryRepository,
) {

    /** Расчёт одного месяца (чистая функция). */
    fun calculate(input: CalculatorInput): SalaryCalculationResult {
        val config = buildConfiguration(
            year = input.year,
            baseSalary = input.baseSalary,
            rankSalary = input.rankSalary,
            monthlyBonusCoeff = input.monthlyBonusRate,
            stateSecretCoeff = input.stateSecretRate,
            specialConditionsCoeff = input.specialConditionsRate,
            seniorityCoeff = input.seniorityRate,
        )
        val period = CalculationPeriod(input.year, input.month)
        val calendar = WorkCalendar(
            period = period,
            totalWorkingDays = input.totalWorkingDays,
            workingDaysUpTo15 = input.workingDaysUpTo15,
            actualWorkedDaysUpTo15 = input.actualWorkedDaysUpTo15,
            actualWorkedDaysAfter15 = input.actualWorkedDaysAfter15,
        )
        val previousCalendar = if (
            input.previousMonthTotalWorkingDays != null &&
            input.previousMonthWorkingDaysUpTo15 != null
        ) {
            WorkCalendar(
                period = period.previous(),
                totalWorkingDays = input.previousMonthTotalWorkingDays,
                workingDaysUpTo15 = input.previousMonthWorkingDaysUpTo15,
                actualWorkedDaysAfter15 = input.previousMonthActualWorkedDaysAfter15
                    ?: (input.previousMonthTotalWorkingDays - input.previousMonthWorkingDaysUpTo15),
            )
        } else null

        return engine.calculateMonthlyResult(
            config = config,
            calendar = calendar,
            previousMonthCalendar = previousCalendar,
            premium = Premium(period, input.premium),
        )
    }

    /** Расчёт за произвольный период «С ... по ...». */
    fun calculatePeriod(input: PeriodCalculatorInput): PeriodCalculationSummary {
        val start = CalculationPeriod(input.startYear, input.startMonth)
        val end = CalculationPeriod(input.endYear, input.endMonth)
        require(start <= end) { "Дата начала периода не может быть позже даты окончания" }

        val periods = WorkCalendarPresets.periodsInRange(start, end)
        val isSingleMonth = periods.size == 1

        val results = mutableListOf<SalaryCalculationResult>()
        val calendarsByPeriod = mutableMapOf<CalculationPeriod, WorkCalendar>()

        for (period in periods) {
            val baseCalendar = WorkCalendarPresets.forPeriod(period)
            val calendar = if (isSingleMonth &&
                input.singleMonthTotalWorkingDays != null &&
                input.singleMonthWorkingDaysUpTo15 != null
            ) {
                WorkCalendar(
                    period = period,
                    totalWorkingDays = input.singleMonthTotalWorkingDays,
                    workingDaysUpTo15 = input.singleMonthWorkingDaysUpTo15,
                    actualWorkedDaysUpTo15 = input.singleMonthActualWorkedDaysUpTo15
                        ?: input.singleMonthWorkingDaysUpTo15,
                    actualWorkedDaysAfter15 = input.singleMonthActualWorkedDaysAfter15
                        ?: (input.singleMonthTotalWorkingDays - input.singleMonthWorkingDaysUpTo15),
                )
            } else {
                baseCalendar
            }
            calendarsByPeriod[period] = calendar

            val prevPeriod = period.previous()
            // В модели 2026 года (Расчет ЗП (2026).xlsx, ячейка N8) для января 2026 выплата 4 числа
            // за декабрь 2025 отсутствует. Для остальных месяцев берём календарь предыдущего месяца.
            val prevCalendar = if (period.year == 2026 && period.month == 1) {
                null
            } else {
                calendarsByPeriod[prevPeriod] ?: WorkCalendarPresets.forPeriod(prevPeriod)
            }

            val config = buildConfiguration(
                year = period.year,
                baseSalary = input.baseSalary,
                rankSalary = input.rankSalary,
                monthlyBonusCoeff = input.monthlyBonusCoeff,
                stateSecretCoeff = input.stateSecretCoeff,
                specialConditionsCoeff = input.specialConditionsCoeff,
                seniorityCoeff = input.seniorityCoeff,
            )

            results += engine.calculateMonthlyResult(
                config = config,
                calendar = calendar,
                previousMonthCalendar = prevCalendar,
                premium = Premium(period, input.monthlyPremium),
            )
        }

        val first = results.first()
        var totalAccrued = BigDecimal.ZERO
        var totalNdfl = BigDecimal.ZERO
        var totalPayout = BigDecimal.ZERO
        var totalAdvance = BigDecimal.ZERO
        var totalFinalPay = BigDecimal.ZERO
        var totalPremium = BigDecimal.ZERO

        for (r in results) {
            totalAccrued = totalAccrued.add(r.accrued)
            totalNdfl = totalNdfl.add(r.ndfl)
            totalPayout = totalPayout.add(r.totalPayout)
            totalPremium = totalPremium.add(r.premium)
            totalAdvance = totalAdvance.add(
                r.payments.firstOrNull { it.type == PaymentType.MID_MONTH_ADVANCE }?.amount ?: BigDecimal.ZERO
            )
            totalFinalPay = totalFinalPay.add(
                r.payments.firstOrNull { it.type == PaymentType.START_OF_MONTH_FINAL }?.amount ?: BigDecimal.ZERO
            )
        }

        return PeriodCalculationSummary(
            startPeriod = start,
            endPeriod = end,
            monthlyAccrued = first.accrued,
            monthlyNdfl = first.ndfl,
            monthlyNetBase = first.netMonthlyBase,
            totalAccrued = totalAccrued,
            totalNdfl = totalNdfl,
            totalPayout = totalPayout,
            totalAdvance = totalAdvance,
            totalFinalPay = totalFinalPay,
            totalPremium = totalPremium,
            months = results,
        )
    }

    /** Сохраняет один месяц как CALCULATED (совместимость с существующими тестами). */
    suspend fun saveAsCalculated(input: CalculatorInput, result: SalaryCalculationResult) {
        saveMonthResult(
            year = input.year,
            month = input.month,
            baseSalary = input.baseSalary,
            rankSalary = input.rankSalary,
            monthlyBonusCoeff = input.monthlyBonusRate,
            stateSecretCoeff = input.stateSecretRate,
            specialConditionsCoeff = input.specialConditionsRate,
            seniorityCoeff = input.seniorityRate,
            result = result,
        )
    }

    /** Сохраняет все месяцы выбранного периода как CALCULATED. */
    suspend fun savePeriodAsCalculated(input: PeriodCalculatorInput, summary: PeriodCalculationSummary) {
        for (result in summary.months) {
            saveMonthResult(
                year = result.period.year,
                month = result.period.month,
                baseSalary = input.baseSalary,
                rankSalary = input.rankSalary,
                monthlyBonusCoeff = input.monthlyBonusCoeff,
                stateSecretCoeff = input.stateSecretCoeff,
                specialConditionsCoeff = input.specialConditionsCoeff,
                seniorityCoeff = input.seniorityCoeff,
                result = result,
            )
        }
    }

    private suspend fun saveMonthResult(
        year: Int,
        month: Int,
        baseSalary: BigDecimal,
        rankSalary: BigDecimal,
        monthlyBonusCoeff: BigDecimal,
        stateSecretCoeff: BigDecimal,
        specialConditionsCoeff: BigDecimal,
        seniorityCoeff: BigDecimal,
        result: SalaryCalculationResult,
    ) {
        val allowancesMap = mapOf(
            AllowanceType.MONTHLY_BONUS.name to monthlyBonusCoeff.multiply(baseSalary),
            AllowanceType.STATE_SECRET.name to stateSecretCoeff.multiply(baseSalary),
            AllowanceType.SPECIAL_CONDITIONS.name to specialConditionsCoeff.multiply(baseSalary),
            AllowanceType.SENIORITY.name to seniorityCoeff.multiply(baseSalary),
        )
        val advance = result.payments.firstOrNull { it.type == PaymentType.MID_MONTH_ADVANCE }
        val finalPay = result.payments.firstOrNull { it.type == PaymentType.START_OF_MONTH_FINAL }

        salaryHistoryRepository.saveCalculated(
            SalaryHistoryEntity(
                year = year,
                month = month,
                source = ValueSource.CALCULATED,
                configVersionId = result.configVersionId,
                baseSalary = baseSalary,
                rankSalary = rankSalary,
                allowancesJson = ru.govsalary.data.local.db.AllowancesJson.encode(allowancesMap),
                accrued = result.accrued,
                ndfl = result.ndfl,
                premium = result.premium,
                totalPayout = result.totalPayout,
                midMonthPaymentDate = null,
                midMonthPaymentAmount = advance?.amount,
                startOfMonthPaymentDate = null,
                startOfMonthPaymentAmount = finalPay?.amount,
                note = "Рассчитано в приложении",
                recordedAt = Instant.now(),
            )
        )
    }

    private fun buildConfiguration(
        year: Int,
        baseSalary: BigDecimal,
        rankSalary: BigDecimal,
        monthlyBonusCoeff: BigDecimal,
        stateSecretCoeff: BigDecimal,
        specialConditionsCoeff: BigDecimal,
        seniorityCoeff: BigDecimal,
    ): CalculationConfiguration =
        CalculationConfiguration(
            configVersionId = "$year-manual-input",
            year = year,
            effectiveFrom = LocalDate.of(year, 1, 1),
            salaryParameters = SalaryParameters(baseSalary = baseSalary, rankSalary = rankSalary),
            allowances = listOf(
                Allowance(AllowanceType.MONTHLY_BONUS, monthlyBonusCoeff),
                Allowance(AllowanceType.STATE_SECRET, stateSecretCoeff),
                Allowance(AllowanceType.SPECIAL_CONDITIONS, specialConditionsCoeff),
                Allowance(AllowanceType.SENIORITY, seniorityCoeff),
            ),
            taxParameters = TaxParameters(netMultiplier = BigDecimal("0.87")),
        )
}
