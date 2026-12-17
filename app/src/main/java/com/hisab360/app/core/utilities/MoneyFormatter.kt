package com.hisab360.app.core.utilities

import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs

/**
 * Exact monetary formatting and parsing using integer paise (1 INR = 100 paise).
 * Never stores or calculates monetary totals with Double or Float.
 */
object MoneyFormatter {

    fun formatInr(paise: Long, showPlusSign: Boolean = false, showPaise: Boolean = true): String {
        val isNegative = paise < 0
        val absPaise = abs(paise)
        val rupees = absPaise / 100L
        val remPaise = (absPaise % 100L).toInt()

        val indianInt = formatIndianInteger(rupees)
        val sign = when {
            isNegative -> "-"
            showPlusSign && paise > 0 -> "+"
            else -> ""
        }
        return if (showPaise || remPaise != 0) {
            "$sign₹$indianInt.${remPaise.toString().padStart(2, '0')}"
        } else {
            "$sign₹$indianInt"
        }
    }

    fun formatCompactInr(paise: Long): String {
        val isNegative = paise < 0
        val absRupees = BigDecimal(abs(paise)).divide(BigDecimal(100), 2, RoundingMode.HALF_UP)
        val sign = if (isNegative) "-" else ""
        return when {
            absRupees >= BigDecimal(10_000_000) -> {
                val cr = absRupees.divide(BigDecimal(10_000_000), 2, RoundingMode.HALF_UP)
                "${sign}₹${cr.stripTrailingZeros().toPlainString()} Cr"
            }
            absRupees >= BigDecimal(100_000) -> {
                val lk = absRupees.divide(BigDecimal(100_000), 2, RoundingMode.HALF_UP)
                "${sign}₹${lk.stripTrailingZeros().toPlainString()} L"
            }
            else -> formatInr(paise, showPaise = false)
        }
    }

    fun formatIndianInteger(value: Long): String {
        val str = value.toString()
        if (str.length <= 3) return str
        val lastThree = str.substring(str.length - 3)
        val rest = str.substring(0, str.length - 3)
        val sb = StringBuilder()
        var count = 0
        for (i in rest.length - 1 downTo 0) {
            sb.append(rest[i])
            count++
            if (count == 2 && i != 0) {
                sb.append(',')
                count = 0
            }
        }
        return sb.reverse().toString() + "," + lastThree
    }

    /**
     * Parses a user-entered or statement-extracted INR string into exact paise.
     * Supports Indian commas (e.g. "1,25,000.50", "₹ 2,499", "(500.00)", "-1200").
     */
    fun parseToPaise(raw: String): Long? {
        val cleaned = raw.trim()
            .replace("₹", "")
            .replace("INR", "", ignoreCase = true)
            .replace("Rs.", "", ignoreCase = true)
            .replace("Rs", "", ignoreCase = true)
            .replace(",", "")
            .replace(" ", "")
        if (cleaned.isEmpty()) return null

        val isParenNegative = cleaned.startsWith("(") && cleaned.endsWith(")")
        val normalized = if (isParenNegative) {
            "-" + cleaned.substring(1, cleaned.length - 1)
        } else {
            cleaned
        }

        return try {
            val bd = BigDecimal(normalized)
            bd.multiply(BigDecimal(100))
                .setScale(0, RoundingMode.HALF_UP)
                .longValueExact()
        } catch (_: Exception) {
            null
        }
    }

    fun paiseToPlainDecimal(paise: Long): String {
        val neg = if (paise < 0) "-" else ""
        val absP = abs(paise)
        val rupees = absP / 100L
        val rem = (absP % 100L).toInt().toString().padStart(2, '0')
        return "$neg$rupees.$rem"
    }
}
