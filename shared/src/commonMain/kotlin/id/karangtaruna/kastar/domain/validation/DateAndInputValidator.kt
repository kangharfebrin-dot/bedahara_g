package id.karangtaruna.kastar.domain.validation

import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

object DateAndInputValidator {

    private val ISO_DATE_REGEX = Regex("""^\d{4}-(0[1-9]|1[0-2])-(0[1-9]|[12]\d|3[01])$""")
    private val PERIOD_KEY_REGEX = Regex("""^(\d{4}-(0[1-9]|1[0-2])|\d{4}-Q[1-4]|\d{4}|\d{4}-W(0[1-9]|[1-4]\d|5[0-3])|[A-Za-z0-9_-]{4,24})$""")
    private val PIN_REGEX = Regex("""^\d{4,6}$""")

    val JAKARTA_TIMEZONE: TimeZone = TimeZone.of("Asia/Jakarta")

    fun isLeapYear(year: Int): Boolean =
        (year % 4 == 0 && year % 100 != 0) || (year % 400 == 0)

    fun isValidIsoDate(dateStr: String): Boolean {
        if (!ISO_DATE_REGEX.matches(dateStr)) return false
        val year = dateStr.substring(0, 4).toIntOrNull() ?: return false
        val month = dateStr.substring(5, 7).toIntOrNull() ?: return false
        val day = dateStr.substring(8, 10).toIntOrNull() ?: return false
        if (year !in 1990..2100) return false
        val maxDay = when (month) {
            1, 3, 5, 7, 8, 10, 12 -> 31
            4, 6, 9, 11 -> 30
            2 -> if (isLeapYear(year)) 29 else 28
            else -> return false
        }
        return day in 1..maxDay
    }

    fun isValidPeriodKey(periodKey: String): Boolean =
        PERIOD_KEY_REGEX.matches(periodKey.trim())

    fun isValidOptionalPin(pin: String?): Boolean {
        if (pin.isNullOrBlank()) return true
        return PIN_REGEX.matches(pin.trim())
    }

    @OptIn(ExperimentalTime::class)
    fun todayJakarta(): String {
        val now = Clock.System.now().toLocalDateTime(JAKARTA_TIMEZONE).date
        return now.toString()
    }

    fun yesterdayFrom(todayIso: String): String {
        val parsed = LocalDate.parse(todayIso)
        return parsed.minus(DatePeriod(days = 1)).toString()
    }

    fun nextDayFrom(dateIso: String): String {
        val parsed = LocalDate.parse(dateIso)
        return parsed.plus(DatePeriod(days = 1)).toString()
    }

    fun daysBetween(fromIso: String, toIso: String): Int {
        return try {
            val from = LocalDate.parse(fromIso.take(10))
            val to = LocalDate.parse(toIso.take(10))
            from.daysUntil(to)
        } catch (_: Exception) {
            0
        }
    }

    fun monthBounds(yearMonth: String): Pair<String, String> {
        val year = yearMonth.substring(0, 4).toInt()
        val month = yearMonth.substring(5, 7).toInt()
        val maxDay = when (month) {
            1, 3, 5, 7, 8, 10, 12 -> 31
            4, 6, 9, 11 -> 30
            2 -> if (isLeapYear(year)) 29 else 28
            else -> 30
        }
        val mm = month.toString().padStart(2, '0')
        val dd = maxDay.toString().padStart(2, '0')
        return "$year-$mm-01" to "$year-$mm-$dd"
    }
}
