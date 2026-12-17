package com.hisab360.app.core.utilities

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale

object DateTimeUtils {
    val IST_ZONE: ZoneId = ZoneId.of("Asia/Kolkata")
    val DISPLAY_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.ENGLISH)
    val DISPLAY_DATE_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy, hh:mm a", Locale.ENGLISH)
    val DISPLAY_MONTH_YEAR: DateTimeFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)
    val ISO_DATE: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE

    private val STATEMENT_DATE_FORMATTERS = listOf(
        DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.ENGLISH),
        DateTimeFormatter.ofPattern("dd-MM-yyyy", Locale.ENGLISH),
        DateTimeFormatter.ofPattern("dd/MM/yy", Locale.ENGLISH),
        DateTimeFormatter.ofPattern("dd-MM-yy", Locale.ENGLISH),
        DateTimeFormatter.ofPattern("d/M/yyyy", Locale.ENGLISH),
        DateTimeFormatter.ofPattern("d-M-yyyy", Locale.ENGLISH),
        DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH),
        DateTimeFormatter.ofPattern("dd-MMM-yyyy", Locale.ENGLISH),
        DateTimeFormatter.ofPattern("dd MMM yy", Locale.ENGLISH),
        DateTimeFormatter.ofPattern("dd-MMM-yy", Locale.ENGLISH),
        DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.ENGLISH),
        DateTimeFormatter.ofPattern("yyyy/MM/dd", Locale.ENGLISH),
        DateTimeFormatter.ofPattern("MM/dd/yyyy", Locale.ENGLISH)
    )

    fun nowEpochMillis(): Long = System.currentTimeMillis()

    fun todayIst(): LocalDate = LocalDate.now(IST_ZONE)

    fun currentYearMonthIst(): YearMonth = YearMonth.now(IST_ZONE)

    fun formatDate(epochMillis: Long, zoneId: ZoneId = IST_ZONE): String =
        Instant.ofEpochMilli(epochMillis).atZone(zoneId).toLocalDate().format(DISPLAY_DATE)

    fun formatDate(date: LocalDate): String = date.format(DISPLAY_DATE)

    fun formatDateTime(epochMillis: Long, zoneId: ZoneId = IST_ZONE): String =
        Instant.ofEpochMilli(epochMillis).atZone(zoneId).toLocalDateTime().format(DISPLAY_DATE_TIME)

    fun formatMonthYear(yearMonth: YearMonth): String = yearMonth.format(DISPLAY_MONTH_YEAR)

    fun toStartOfDayEpochMillis(date: LocalDate, zoneId: ZoneId = IST_ZONE): Long =
        date.atStartOfDay(zoneId).toInstant().toEpochMilli()

    fun toEndOfDayEpochMillis(date: LocalDate, zoneId: ZoneId = IST_ZONE): Long =
        date.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli() - 1L

    fun toEpochMillis(dateTime: LocalDateTime, zoneId: ZoneId = IST_ZONE): Long =
        dateTime.atZone(zoneId).toInstant().toEpochMilli()

    fun toLocalDate(epochMillis: Long, zoneId: ZoneId = IST_ZONE): LocalDate =
        Instant.ofEpochMilli(epochMillis).atZone(zoneId).toLocalDate()

    fun monthBounds(yearMonth: YearMonth, zoneId: ZoneId = IST_ZONE): Pair<Long, Long> {
        val start = toStartOfDayEpochMillis(yearMonth.atDay(1), zoneId)
        val end = toEndOfDayEpochMillis(yearMonth.atEndOfMonth(), zoneId)
        return start to end
    }

    fun parseDisplayDate(raw: String): LocalDate? {
        val trimmed = raw.trim()
        return try {
            LocalDate.parse(trimmed, DISPLAY_DATE)
        } catch (_: DateTimeParseException) {
            null
        }
    }

    fun parseFlexibleStatementDate(raw: String): LocalDate? {
        val cleaned = raw.trim().replace("\\s+".toRegex(), " ")
        if (cleaned.isEmpty()) return null
        // Check ISO timestamp prefix
        if (cleaned.length >= 10 && cleaned[4] == '-' && cleaned[7] == '-') {
            try {
                return LocalDate.parse(cleaned.substring(0, 10), ISO_DATE)
            } catch (_: Exception) {
            }
        }
        for (formatter in STATEMENT_DATE_FORMATTERS) {
            try {
                return LocalDate.parse(cleaned, formatter)
            } catch (_: DateTimeParseException) {
            }
        }
        // Excel serial date fallback (days since 1899-12-30)
        val serial = cleaned.toDoubleOrNull()
        if (serial != null && serial in 30000.0..70000.0) {
            return LocalDate.of(1899, 12, 30).plusDays(serial.toLong())
        }
        return null
    }

    fun maskAccountNumber(raw: String): String {
        val digits = raw.filter { it.isDigit() }
        return if (digits.length >= 4) {
            "•••• ${digits.takeLast(4)}"
        } else if (raw.isNotBlank()) {
            "•••• ${raw.takeLast(4)}"
        } else {
            ""
        }
    }
}
