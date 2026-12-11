package ru.govsalary.data.local.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * DataStore — для лёгких настроек приложения и постоянных параметров должности
 * (оклад, классный чин, коэффициенты надбавок), которые не зависят от периода.
 */
enum class AppTheme { SYSTEM, LIGHT, DARK }

data class AppSettings(
    val theme: AppTheme = AppTheme.SYSTEM,
    val selectedYear: Int,
    val selectedMonth: Int,
    val showActualAndCalculatedSideBySide: Boolean = true,
    val displayDecimalPlaces: Int = 2,
    // Постоянные параметры должности (по умолчанию — Расчет ЗП (2026).xlsx)
    val baseSalary: String = "28283",
    val rankSalary: String = "15831",
    val monthlyBonusCoeff: String = "1.2",
    val stateSecretCoeff: String = "0.5",
    val specialConditionsCoeff: String = "1.5",
    val seniorityCoeff: String = "0.2",
)

class AppSettingsDataStore(private val dataStore: DataStore<Preferences>) {

    private object Keys {
        val THEME = stringPreferencesKey("theme")
        val SELECTED_YEAR = intPreferencesKey("selected_year")
        val SELECTED_MONTH = intPreferencesKey("selected_month")
        val SHOW_ACTUAL_AND_CALCULATED = booleanPreferencesKey("show_actual_and_calculated")
        val DISPLAY_DECIMAL_PLACES = intPreferencesKey("display_decimal_places")

        val BASE_SALARY = stringPreferencesKey("salary_profile_base")
        val RANK_SALARY = stringPreferencesKey("salary_profile_rank")
        val MONTHLY_BONUS_COEFF = stringPreferencesKey("salary_profile_edp_coeff")
        val STATE_SECRET_COEFF = stringPreferencesKey("salary_profile_secret_coeff")
        val SPECIAL_CONDITIONS_COEFF = stringPreferencesKey("salary_profile_special_coeff")
        val SENIORITY_COEFF = stringPreferencesKey("salary_profile_seniority_coeff")
    }

    fun observe(defaultYear: Int, defaultMonth: Int): Flow<AppSettings> =
        dataStore.data.map { prefs ->
            AppSettings(
                theme = prefs[Keys.THEME]?.let { runCatching { AppTheme.valueOf(it) }.getOrNull() } ?: AppTheme.SYSTEM,
                selectedYear = prefs[Keys.SELECTED_YEAR] ?: defaultYear,
                selectedMonth = prefs[Keys.SELECTED_MONTH] ?: defaultMonth,
                showActualAndCalculatedSideBySide = prefs[Keys.SHOW_ACTUAL_AND_CALCULATED] ?: true,
                displayDecimalPlaces = prefs[Keys.DISPLAY_DECIMAL_PLACES] ?: 2,
                baseSalary = prefs[Keys.BASE_SALARY] ?: "28283",
                rankSalary = prefs[Keys.RANK_SALARY] ?: "15831",
                monthlyBonusCoeff = prefs[Keys.MONTHLY_BONUS_COEFF] ?: "1.2",
                stateSecretCoeff = prefs[Keys.STATE_SECRET_COEFF] ?: "0.5",
                specialConditionsCoeff = prefs[Keys.SPECIAL_CONDITIONS_COEFF] ?: "1.5",
                seniorityCoeff = prefs[Keys.SENIORITY_COEFF] ?: "0.2",
            )
        }

    suspend fun setTheme(theme: AppTheme) {
        dataStore.edit { it[Keys.THEME] = theme.name }
    }

    suspend fun setSelectedPeriod(year: Int, month: Int) {
        require(month in 1..12) { "Месяц должен быть в диапазоне 1..12" }
        dataStore.edit {
            it[Keys.SELECTED_YEAR] = year
            it[Keys.SELECTED_MONTH] = month
        }
    }

    suspend fun setShowActualAndCalculatedSideBySide(value: Boolean) {
        dataStore.edit { it[Keys.SHOW_ACTUAL_AND_CALCULATED] = value }
    }

    suspend fun setDisplayDecimalPlaces(value: Int) {
        require(value in 0..4) { "Некорректное число знаков после запятой: $value" }
        dataStore.edit { it[Keys.DISPLAY_DECIMAL_PLACES] = value }
    }

    suspend fun saveSalaryProfile(
        baseSalary: String,
        rankSalary: String,
        monthlyBonusCoeff: String,
        stateSecretCoeff: String,
        specialConditionsCoeff: String,
        seniorityCoeff: String,
    ) {
        dataStore.edit {
            it[Keys.BASE_SALARY] = baseSalary
            it[Keys.RANK_SALARY] = rankSalary
            it[Keys.MONTHLY_BONUS_COEFF] = monthlyBonusCoeff
            it[Keys.STATE_SECRET_COEFF] = stateSecretCoeff
            it[Keys.SPECIAL_CONDITIONS_COEFF] = specialConditionsCoeff
            it[Keys.SENIORITY_COEFF] = seniorityCoeff
        }
    }
}
