package com.hisab360.app

import com.hisab360.app.core.database.InterestRateType
import com.hisab360.app.domain.accounting.LoanEmiCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class LoanEmiCalculatorTest {

    @Test
    fun calculatesStandardReducingBalanceEmiAndSchedule() {
        // ₹10,00,000 at 10% p.a. for 12 months => EMI ~ ₹87,915.89
        val principalPaise = 100_000_000L
        val emiPaise = LoanEmiCalculator.calculateMonthlyEmiPaise(
            principalPaise = principalPaise,
            annualRateBps = 1000,
            tenureMonths = 12,
            rateType = InterestRateType.REDUCING_BALANCE
        )
        assertEquals(8_791_589L, emiPaise)

        val schedule = LoanEmiCalculator.generateSchedule(
            userId = "u1",
            loanId = "l1",
            principalPaise = principalPaise,
            annualRateBps = 1000,
            tenureMonths = 12,
            rateType = InterestRateType.REDUCING_BALANCE,
            startDate = LocalDate.of(2026, 1, 5),
            dueDayOfMonth = 5
        )
        assertEquals(12, schedule.size)
        assertEquals(principalPaise, schedule.sumOf { it.principalComponentPaise })
        assertEquals(0L, schedule.last().closingPrincipalPaise)
        assertTrue(schedule.first().interestComponentPaise > schedule.last().interestComponentPaise)
    }

    @Test
    fun handlesZeroInterestLoansWithoutNaNOrDivisionError() {
        val principalPaise = 1_200_000L // ₹12,000
        val emi = LoanEmiCalculator.calculateMonthlyEmiPaise(
            principalPaise = principalPaise,
            annualRateBps = 0,
            tenureMonths = 6,
            rateType = InterestRateType.ZERO_INTEREST
        )
        assertEquals(200_000L, emi)

        val schedule = LoanEmiCalculator.generateSchedule(
            userId = "u1",
            loanId = "l2",
            principalPaise = principalPaise,
            annualRateBps = 0,
            tenureMonths = 6,
            rateType = InterestRateType.ZERO_INTEREST,
            startDate = LocalDate.of(2026, 3, 10),
            dueDayOfMonth = 10
        )
        assertEquals(6, schedule.size)
        assertTrue(schedule.all { it.interestComponentPaise == 0L })
        assertEquals(principalPaise, schedule.sumOf { it.principalComponentPaise })
    }
}
