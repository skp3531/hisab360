package com.hisab360.app

import com.hisab360.app.core.utilities.DateTimeUtils
import com.hisab360.app.core.utilities.MoneyFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class MoneyFormatterAndDateUtilsTest {

    @Test
    fun formatsIndianNumberingAccurately() {
        assertEquals("₹0.00", MoneyFormatter.formatInr(0L))
        assertEquals("₹1,25,000.50", MoneyFormatter.formatInr(12_500_050L))
        assertEquals("₹1,00,00,000.00", MoneyFormatter.formatInr(1_000_000_000L))
        assertEquals("-₹2,499.00", MoneyFormatter.formatInr(-249_900L))
        assertEquals("+₹500.00", MoneyFormatter.formatInr(50_000L, showPlusSign = true))
    }

    @Test
    fun parsesExactPaiseWithoutFloatingPointErrors() {
        assertEquals(12_500_050L, MoneyFormatter.parseToPaise("₹1,25,000.50"))
        assertEquals(-50_000L, MoneyFormatter.parseToPaise("(500.00)"))
        assertEquals(1999L, MoneyFormatter.parseToPaise("Rs. 19.99"))
        assertNull(MoneyFormatter.parseToPaise("invalid"))
        assertNull(MoneyFormatter.parseToPaise(""))
    }

    @Test
    fun parsesMultipleIndianStatementDateFormats() {
        assertEquals(LocalDate.of(2026, 12, 17), DateTimeUtils.parseFlexibleStatementDate("17/12/2026"))
        assertEquals(LocalDate.of(2026, 12, 17), DateTimeUtils.parseFlexibleStatementDate("17-Dec-2026"))
        assertEquals(LocalDate.of(2026, 12, 17), DateTimeUtils.parseFlexibleStatementDate("2026-12-17"))
        assertEquals("17/12/2026", DateTimeUtils.formatDate(LocalDate.of(2026, 12, 17)))
        assertEquals("•••• 4821", DateTimeUtils.maskAccountNumber("50100012344821"))
    }
}
