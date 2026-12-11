package ru.govsalary.app.ui.screens.calculator

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarViewWeek
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CheckCircleOutline
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MilitaryTech
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import ru.govsalary.app.di.rememberAppContainer
import ru.govsalary.app.domain.CalculatorUseCases
import ru.govsalary.app.domain.PeriodCalculationSummary
import ru.govsalary.app.domain.PeriodCalculatorInput
import ru.govsalary.app.domain.SettingsUseCases
import ru.govsalary.app.domain.WorkCalendarPresets
import ru.govsalary.app.ui.components.AnimatedMoneyValue
import ru.govsalary.app.ui.components.SectionCard
import ru.govsalary.app.ui.components.formatMoney
import ru.govsalary.app.ui.navigation.LocalWindowWidthSizeClass
import ru.govsalary.app.ui.theme.AppThemeMode
import ru.govsalary.app.ui.theme.GovSalaryTheme
import ru.govsalary.calculation.model.CalculationPeriod
import ru.govsalary.calculation.model.PaymentType
import java.math.BigDecimal
import java.time.LocalDate

private val MONTH_NAMES = listOf(
    "Январь", "Февраль", "Март", "Апрель", "Май", "Июнь",
    "Июль", "Август", "Сентябрь", "Октябрь", "Ноябрь", "Декабрь",
)

data class CalculatorUiState(
    val startYear: Int,
    val startMonth: Int,
    val endYear: Int,
    val endMonth: Int,
    // Постоянные показатели должности (не зависят от периода и отработанных дней)
    val baseSalary: String = "28283",
    val rankSalary: String = "15831",
    val monthlyBonusCoeff: String = "1.2",
    val stateSecretCoeff: String = "0.5",
    val specialConditionsCoeff: String = "1.5",
    val seniorityCoeff: String = "0.2",
    // Параметры периода / месяца
    val monthlyPremium: String = "0",
    val totalWorkingDays: String = "22",
    val workingDaysUpTo15: String = "11",
    val actualWorkedDaysUpTo15: String = "",
    val actualWorkedDaysAfter15: String = "",
    val summary: PeriodCalculationSummary? = null,
    val savedMessage: String? = null,
    val error: String? = null,
) {
    val isSingleMonth: Boolean get() = startYear == endYear && startMonth == endMonth
}

class CalculatorViewModel(
    private val useCases: CalculatorUseCases,
    private val settingsUseCases: SettingsUseCases? = null,
) : ViewModel() {

    private val today = LocalDate.now()
    private val initialCalendar = WorkCalendarPresets.forPeriod(CalculationPeriod(today.year, today.monthValue))

    private val _state = MutableStateFlow(
        CalculatorUiState(
            startYear = today.year,
            startMonth = today.monthValue,
            endYear = today.year,
            endMonth = today.monthValue,
            totalWorkingDays = initialCalendar.totalWorkingDays.toString(),
            workingDaysUpTo15 = initialCalendar.workingDaysUpTo15.toString(),
        )
    )
    val state: StateFlow<CalculatorUiState> = _state.asStateFlow()

    init {
        recalculate()
        settingsUseCases?.let { settings ->
            viewModelScope.launch {
                val saved = settings.observe().first()
                _state.value = _state.value.copy(
                    baseSalary = saved.baseSalary,
                    rankSalary = saved.rankSalary,
                    monthlyBonusCoeff = saved.monthlyBonusCoeff,
                    stateSecretCoeff = saved.stateSecretCoeff,
                    specialConditionsCoeff = saved.specialConditionsCoeff,
                    seniorityCoeff = saved.seniorityCoeff,
                )
                recalculate()
            }
        }
    }

    fun update(transform: (CalculatorUiState) -> CalculatorUiState) {
        val updated = transform(_state.value).copy(savedMessage = null)
        _state.value = updated
        recalculate()
        saveProfileIfValid(updated)
    }

    fun shiftStartMonth(delta: Int) {
        val current = _state.value
        val shifted = shiftPeriod(current.startYear, current.startMonth, delta)
        val end = CalculationPeriod(current.endYear, current.endMonth)
        val newEnd = if (shifted > end) shifted else end
        applyPeriodRange(shifted, newEnd)
    }

    fun shiftEndMonth(delta: Int) {
        val current = _state.value
        val shifted = shiftPeriod(current.endYear, current.endMonth, delta)
        val start = CalculationPeriod(current.startYear, current.startMonth)
        val newStart = if (shifted < start) shifted else start
        applyPeriodRange(newStart, shifted)
    }

    fun selectFullYear2026() {
        applyPeriodRange(CalculationPeriod(2026, 1), CalculationPeriod(2026, 12))
    }

    fun selectCurrentMonth() {
        val current = CalculationPeriod(today.year, today.monthValue)
        applyPeriodRange(current, current)
    }

    private fun applyPeriodRange(start: CalculationPeriod, end: CalculationPeriod) {
        val cal = WorkCalendarPresets.forPeriod(start)
        _state.value = _state.value.copy(
            startYear = start.year,
            startMonth = start.month,
            endYear = end.year,
            endMonth = end.month,
            totalWorkingDays = cal.totalWorkingDays.toString(),
            workingDaysUpTo15 = cal.workingDaysUpTo15.toString(),
            actualWorkedDaysUpTo15 = "",
            actualWorkedDaysAfter15 = "",
            savedMessage = null,
        )
        recalculate()
    }

    private fun shiftPeriod(year: Int, month: Int, delta: Int): CalculationPeriod {
        val date = LocalDate.of(year, month, 1).plusMonths(delta.toLong())
        return CalculationPeriod(date.year, date.monthValue)
    }

    private fun recalculate() {
        val s = _state.value
        val input = s.toPeriodInputOrNull()
        if (input == null) {
            _state.value = s.copy(summary = null, error = "Проверьте введённые значения")
            return
        }
        try {
            val summary = useCases.calculatePeriod(input)
            _state.value = _state.value.copy(summary = summary, error = null)
        } catch (e: IllegalArgumentException) {
            _state.value = _state.value.copy(summary = null, error = e.message)
        }
    }

    private fun saveProfileIfValid(s: CalculatorUiState) {
        val settings = settingsUseCases ?: return
        if (s.baseSalary.toDecimalOrNull() == null ||
            s.rankSalary.toDecimalOrNull() == null ||
            s.monthlyBonusCoeff.toDecimalOrNull() == null ||
            s.stateSecretCoeff.toDecimalOrNull() == null ||
            s.specialConditionsCoeff.toDecimalOrNull() == null ||
            s.seniorityCoeff.toDecimalOrNull() == null
        ) return

        viewModelScope.launch {
            settings.saveSalaryProfile(
                baseSalary = s.baseSalary.trim(),
                rankSalary = s.rankSalary.trim(),
                monthlyBonusCoeff = s.monthlyBonusCoeff.trim(),
                stateSecretCoeff = s.stateSecretCoeff.trim(),
                specialConditionsCoeff = s.specialConditionsCoeff.trim(),
                seniorityCoeff = s.seniorityCoeff.trim(),
            )
        }
    }

    fun saveAsCalculated() {
        val s = _state.value
        val input = s.toPeriodInputOrNull() ?: return
        val summary = s.summary ?: return
        viewModelScope.launch {
            useCases.savePeriodAsCalculated(input, summary)
            _state.value = _state.value.copy(
                savedMessage = "Сохранено месяцев: ${summary.months.size}"
            )
        }
    }
}

private fun CalculatorUiState.toPeriodInputOrNull(): PeriodCalculatorInput? {
    val base = baseSalary.toDecimalOrNull() ?: return null
    val rank = rankSalary.toDecimalOrNull() ?: return null
    val edp = monthlyBonusCoeff.toDecimalOrNull() ?: return null
    val secret = stateSecretCoeff.toDecimalOrNull() ?: return null
    val special = specialConditionsCoeff.toDecimalOrNull() ?: return null
    val seniority = seniorityCoeff.toDecimalOrNull() ?: return null
    val premiumValue = monthlyPremium.toDecimalOrNull() ?: return null

    var singleTotal: Int? = null
    var singleUpTo15: Int? = null
    var singleActualUpTo15: Int? = null
    var singleActualAfter15: Int? = null

    if (isSingleMonth) {
        val total = totalWorkingDays.toIntOrNull() ?: return null
        val upTo15 = workingDaysUpTo15.toIntOrNull() ?: return null
        if (total <= 0 || upTo15 !in 0..total) return null
        val actUpTo15 = if (actualWorkedDaysUpTo15.isBlank()) upTo15 else actualWorkedDaysUpTo15.toIntOrNull() ?: return null
        val actAfter15 = if (actualWorkedDaysAfter15.isBlank()) (total - upTo15) else actualWorkedDaysAfter15.toIntOrNull() ?: return null
        singleTotal = total
        singleUpTo15 = upTo15
        singleActualUpTo15 = actUpTo15
        singleActualAfter15 = actAfter15
    }

    return PeriodCalculatorInput(
        startYear = startYear,
        startMonth = startMonth,
        endYear = endYear,
        endMonth = endMonth,
        baseSalary = base,
        rankSalary = rank,
        monthlyBonusCoeff = edp,
        stateSecretCoeff = secret,
        specialConditionsCoeff = special,
        seniorityCoeff = seniority,
        monthlyPremium = premiumValue,
        singleMonthTotalWorkingDays = singleTotal,
        singleMonthWorkingDaysUpTo15 = singleUpTo15,
        singleMonthActualWorkedDaysUpTo15 = singleActualUpTo15,
        singleMonthActualWorkedDaysAfter15 = singleActualAfter15,
    )
}

private fun String.toDecimalOrNull(): BigDecimal? = this.trim().replace(',', '.').toBigDecimalOrNull()

@Composable
fun CalculatorRoute() {
    val container = rememberAppContainer()
    val viewModel = remember { CalculatorViewModel(container.calculatorUseCases, container.settingsUseCases) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val windowWidthSizeClass = LocalWindowWidthSizeClass.current
    CalculatorScreen(
        state = state,
        isTablet = windowWidthSizeClass != WindowWidthSizeClass.Compact,
        onUpdate = viewModel::update,
        onShiftStartMonth = viewModel::shiftStartMonth,
        onShiftEndMonth = viewModel::shiftEndMonth,
        onSelectFullYear2026 = viewModel::selectFullYear2026,
        onSelectCurrentMonth = viewModel::selectCurrentMonth,
        onSave = viewModel::saveAsCalculated,
    )
}

@Composable
fun CalculatorScreen(
    state: CalculatorUiState,
    isTablet: Boolean,
    onUpdate: ((CalculatorUiState) -> CalculatorUiState) -> Unit,
    onShiftStartMonth: (Int) -> Unit = {},
    onShiftEndMonth: (Int) -> Unit = {},
    onSelectFullYear2026: () -> Unit = {},
    onSelectCurrentMonth: () -> Unit = {},
    onSave: () -> Unit,
) {
    if (isTablet) {
        Row(Modifier.fillMaxSize().padding(16.dp)) {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    PeriodSelectorCard(
                        state = state,
                        onShiftStartMonth = onShiftStartMonth,
                        onShiftEndMonth = onShiftEndMonth,
                        onSelectFullYear2026 = onSelectFullYear2026,
                        onSelectCurrentMonth = onSelectCurrentMonth,
                    )
                }
                item { ParametersForm(state, onUpdate, onSave) }
            }
            LazyColumn(Modifier.weight(1f).padding(start = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item { ResultSection(state) }
            }
        }
    } else {
        LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                PeriodSelectorCard(
                    state = state,
                    onShiftStartMonth = onShiftStartMonth,
                    onShiftEndMonth = onShiftEndMonth,
                    onSelectFullYear2026 = onSelectFullYear2026,
                    onSelectCurrentMonth = onSelectCurrentMonth,
                )
            }
            item { ParametersForm(state, onUpdate, onSave) }
            item { ResultSection(state) }
        }
    }
}

@Composable
private fun PeriodSelectorCard(
    state: CalculatorUiState,
    onShiftStartMonth: (Int) -> Unit,
    onShiftEndMonth: (Int) -> Unit,
    onSelectFullYear2026: () -> Unit,
    onSelectCurrentMonth: () -> Unit,
) {
    SectionCard(title = "Период расчёта") {
        MonthSwitcherRow(
            prefix = "С:",
            year = state.startYear,
            month = state.startMonth,
            onPrev = { onShiftStartMonth(-1) },
            onNext = { onShiftStartMonth(1) },
        )
        MonthSwitcherRow(
            prefix = "По:",
            year = state.endYear,
            month = state.endMonth,
            onPrev = { onShiftEndMonth(-1) },
            onNext = { onShiftEndMonth(1) },
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onSelectCurrentMonth) { Text("Текущий месяц") }
            OutlinedButton(onClick = onSelectFullYear2026) { Text("Весь 2026 год") }
        }
    }
}

@Composable
private fun MonthSwitcherRow(
    prefix: String,
    year: Int,
    month: Int,
    onPrev: () -> Unit,
    onNext: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(prefix, style = MaterialTheme.typography.titleMedium)
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onPrev) {
                Icon(Icons.Filled.ChevronLeft, contentDescription = "Предыдущий месяц")
            }
            Text("${MONTH_NAMES[month - 1]} $year", style = MaterialTheme.typography.titleMedium)
            IconButton(onClick = onNext) {
                Icon(Icons.Filled.ChevronRight, contentDescription = "Следующий месяц")
            }
        }
    }
}

@Composable
private fun ParametersForm(
    state: CalculatorUiState,
    onUpdate: ((CalculatorUiState) -> CalculatorUiState) -> Unit,
    onSave: () -> Unit,
) {
    val baseAmount = state.baseSalary.toDecimalOrNull() ?: BigDecimal.ZERO

    SectionCard(title = "Постоянные показатели должности") {
        Text(
            "Не зависят от периода и отработанных дней. Коэффициенты считаются от должностного оклада.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        NumberField("Должностной оклад, ₽", state.baseSalary, Icons.Filled.Payments) { v ->
            onUpdate { it.copy(baseSalary = v) }
        }
        NumberField("Оклад за классный чин, ₽", state.rankSalary, Icons.Filled.MilitaryTech) { v ->
            onUpdate { it.copy(rankSalary = v) }
        }
        CoeffField("Ежемесячное денежное поощрение (коэф.)", state.monthlyBonusCoeff, baseAmount, Icons.Filled.CardGiftcard) { v ->
            onUpdate { it.copy(monthlyBonusCoeff = v) }
        }
        CoeffField("За гостайну (коэф.)", state.stateSecretCoeff, baseAmount, Icons.Filled.Lock) { v ->
            onUpdate { it.copy(stateSecretCoeff = v) }
        }
        CoeffField("За особые условия службы (коэф.)", state.specialConditionsCoeff, baseAmount, Icons.Filled.Shield) { v ->
            onUpdate { it.copy(specialConditionsCoeff = v) }
        }
        CoeffField("За выслугу лет (коэф.)", state.seniorityCoeff, baseAmount, Icons.Filled.Schedule) { v ->
            onUpdate { it.copy(seniorityCoeff = v) }
        }

        Spacer(Modifier.height(12.dp))
        HorizontalDivider()
        Spacer(Modifier.height(12.dp))

        NumberField("Премия (в месяц), ₽", state.monthlyPremium, Icons.Filled.EmojiEvents) { v ->
            onUpdate { it.copy(monthlyPremium = v) }
        }

        if (state.isSingleMonth) {
            NumberField("Рабочих дней в месяце", state.totalWorkingDays, Icons.Filled.DateRange) { v ->
                onUpdate { it.copy(totalWorkingDays = v) }
            }
            NumberField("Рабочих дней до 15 числа", state.workingDaysUpTo15, Icons.Filled.CalendarViewWeek) { v ->
                onUpdate { it.copy(workingDaysUpTo15 = v) }
            }
            NumberField("Отработано до 15 (пусто = все)", state.actualWorkedDaysUpTo15, Icons.Filled.CheckCircle) { v ->
                onUpdate { it.copy(actualWorkedDaysUpTo15 = v) }
            }
            NumberField("Отработано после 15 (пусто = все)", state.actualWorkedDaysAfter15, Icons.Filled.CheckCircleOutline) { v ->
                onUpdate { it.copy(actualWorkedDaysAfter15 = v) }
            }
        } else {
            Text(
                "Для диапазона «С … по …» рабочие дни подставляются автоматически по производственному календарю.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
        state.savedMessage?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium) }
        Spacer(Modifier.height(8.dp))
        Button(onClick = onSave, enabled = state.summary != null) {
            Text(if (state.isSingleMonth) "Сохранить как расчётное значение" else "Сохранить весь период в историю")
        }
    }
}

@Composable
private fun NumberField(label: String, value: String, leadingIcon: ImageVector, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        leadingIcon = {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
            )
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    )
}

@Composable
private fun CoeffField(
    label: String,
    coeffValue: String,
    baseSalary: BigDecimal,
    leadingIcon: ImageVector,
    onChange: (String) -> Unit,
) {
    val computed = coeffValue.toDecimalOrNull()?.let { baseSalary.multiply(it) }
    OutlinedTextField(
        value = coeffValue,
        onValueChange = onChange,
        label = { Text(label) },
        supportingText = computed?.let { amount ->
            { Text("= ${formatMoney(amount)}") }
        },
        leadingIcon = {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
            )
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    )
}

@Composable
private fun ResultSection(state: CalculatorUiState) {
    val summary = state.summary
    val periodLabel = if (state.isSingleMonth) {
        "${MONTH_NAMES[state.startMonth - 1]} ${state.startYear}"
    } else {
        "${MONTH_NAMES[state.startMonth - 1]} ${state.startYear} — ${MONTH_NAMES[state.endMonth - 1]} ${state.endYear}"
    }

    SectionCard(title = "Результат ($periodLabel)") {
        if (summary == null) {
            Text("Введите корректные параметры для расчёта", style = MaterialTheme.typography.bodyMedium)
            return@SectionCard
        }

        AnimatedMoneyValue(summary.monthlyAccrued, "Начислено в месяц (до НДФЛ)")
        Spacer(Modifier.height(6.dp))
        AnimatedMoneyValue(summary.monthlyNetBase, "Месячная база (после НДФЛ 13%)")
        Spacer(Modifier.height(12.dp))
        HorizontalDivider()
        Spacer(Modifier.height(12.dp))

        AnimatedMoneyValue(summary.totalPayout, if (state.isSingleMonth) "К выплате" else "Итого к выплате за период (${summary.months.size} мес.)")
        Spacer(Modifier.height(8.dp))
        AnimatedMoneyValue(summary.totalAdvance, "Аванс (19 число)")
        Spacer(Modifier.height(8.dp))
        AnimatedMoneyValue(summary.totalFinalPay, "Основная выплата (4 число)")
        Spacer(Modifier.height(8.dp))
        AnimatedMoneyValue(summary.totalPremium, "Премия")
        Spacer(Modifier.height(8.dp))
        AnimatedMoneyValue(summary.totalNdfl, if (state.isSingleMonth) "НДФЛ" else "НДФЛ за период")

        if (summary.months.size > 1) {
            Spacer(Modifier.height(12.dp))
            HorizontalDivider()
            Spacer(Modifier.height(8.dp))
            Text("Помесячная разбивка", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                summary.months.forEach { m ->
                    val adv = m.payments.firstOrNull { it.type == PaymentType.MID_MONTH_ADVANCE }?.amount ?: BigDecimal.ZERO
                    val fin = m.payments.firstOrNull { it.type == PaymentType.START_OF_MONTH_FINAL }?.amount ?: BigDecimal.ZERO
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            "${MONTH_NAMES[m.period.month - 1]} ${m.period.year}",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            "${formatMoney(m.totalPayout)} (4-го: ${formatMoney(fin)}, 19-го: ${formatMoney(adv)})",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
        }
    }
}

private val previewState = CalculatorUiState(
    startYear = 2026,
    startMonth = 2,
    endYear = 2026,
    endMonth = 2,
)

@Preview(name = "Phone Compact Portrait", widthDp = 360, heightDp = 780, showBackground = true)
@Composable
private fun CalculatorPreviewPhonePortrait() {
    GovSalaryTheme { CalculatorScreen(previewState, isTablet = false, onUpdate = {}, onSave = {}) }
}

@Preview(name = "Tablet Expanded Landscape", widthDp = 1200, heightDp = 800, showBackground = true)
@Composable
private fun CalculatorPreviewTabletLandscape() {
    GovSalaryTheme { CalculatorScreen(previewState, isTablet = true, onUpdate = {}, onSave = {}) }
}

@Preview(name = "Dark Theme", widthDp = 360, heightDp = 780, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun CalculatorPreviewDark() {
    GovSalaryTheme(themeMode = AppThemeMode.DARK) {
        CalculatorScreen(previewState, isTablet = false, onUpdate = {}, onSave = {})
    }
}
