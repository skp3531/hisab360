package com.hisab360.app.domain.accounting

import com.hisab360.app.core.database.InstallmentStatus
import com.hisab360.app.core.database.InterestRateType
import com.hisab360.app.core.database.SyncState
import com.hisab360.app.core.database.entity.LoanInstallmentEntity
import com.hisab360.app.core.utilities.DateTimeUtils
import com.hisab360.app.core.utilities.UuidProvider
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.LocalDate
import kotlin.math.min

/**
 * Exact BigDecimal EMI and amortization schedule calculator using integer paise outputs.
 * Supports reducing-balance, fixed-flat, and zero-interest loans cleanly.
 */
object LoanEmiCalculator {

    private val MC = MathContext(16, RoundingMode.HALF_UP)

    /**
     * Calculates EMI in exact paise using:
     *   EMI = P * r * (1+r)^n / ((1+r)^n - 1)
     * where r = annualRateBps / 10000 / 12.
     */
    fun calculateMonthlyEmiPaise(
        principalPaise: Long,
        annualRateBps: Int,
        tenureMonths: Int,
        rateType: InterestRateType = InterestRateType.REDUCING_BALANCE
    ): Long {
        require(principalPaise > 0L) { "Principal must be positive" }
        require(tenureMonths > 0) { "Tenure must be at least 1 month" }
        require(annualRateBps >= 0) { "Interest rate cannot be negative" }

        if (annualRateBps == 0 || rateType == InterestRateType.ZERO_INTEREST) {
            return BigDecimal(principalPaise)
                .divide(BigDecimal(tenureMonths), 0, RoundingMode.HALF_UP)
                .longValueExact()
        }

        val p = BigDecimal(principalPaise)
        if (rateType == InterestRateType.FIXED_FLAT) {
            val totalInterest = p
                .multiply(BigDecimal(annualRateBps), MC)
                .divide(BigDecimal(10000), MC)
                .multiply(BigDecimal(tenureMonths), MC)
                .divide(BigDecimal(12), MC)
            return p.add(totalInterest)
                .divide(BigDecimal(tenureMonths), 0, RoundingMode.HALF_UP)
                .longValueExact()
        }

        val monthlyRate = BigDecimal(annualRateBps)
            .divide(BigDecimal(120_000), MC) // bps / 10000 / 12
        val onePlusR = BigDecimal.ONE.add(monthlyRate, MC)
        val pow = onePlusR.pow(tenureMonths, MC)
        val numerator = p.multiply(monthlyRate, MC).multiply(pow, MC)
        val denominator = pow.subtract(BigDecimal.ONE, MC)
        return numerator.divide(denominator, 0, RoundingMode.HALF_UP).longValueExact()
    }

    fun generateSchedule(
        userId: String,
        loanId: String,
        principalPaise: Long,
        annualRateBps: Int,
        tenureMonths: Int,
        rateType: InterestRateType,
        startDate: LocalDate,
        dueDayOfMonth: Int,
        overrideEmiPaise: Long? = null,
        startingInstallmentNumber: Int = 1,
        nowMillis: Long = DateTimeUtils.nowEpochMillis()
    ): List<LoanInstallmentEntity> {
        val emiPaise = overrideEmiPaise?.takeIf { it > 0L }
            ?: calculateMonthlyEmiPaise(principalPaise, annualRateBps, tenureMonths, rateType)

        val monthlyRate = BigDecimal(annualRateBps).divide(BigDecimal(120_000), MC)
        val schedule = mutableListOf<LoanInstallmentEntity>()
        var remaining = principalPaise

        for (idx in 0 until tenureMonths) {
            if (remaining <= 0L) break
            val installmentNo = startingInstallmentNumber + idx
            val targetMonth = startDate.plusMonths(idx.toLong())
            val clampedDay = min(dueDayOfMonth.coerceIn(1, 31), targetMonth.lengthOfMonth())
            val dueDate = targetMonth.withDayOfMonth(clampedDay)
            val dueEpoch = DateTimeUtils.toStartOfDayEpochMillis(dueDate)

            val interestPaise = when {
                annualRateBps == 0 || rateType == InterestRateType.ZERO_INTEREST -> 0L
                rateType == InterestRateType.FIXED_FLAT -> {
                    BigDecimal(principalPaise)
                        .multiply(BigDecimal(annualRateBps), MC)
                        .divide(BigDecimal(120_000), 0, RoundingMode.HALF_UP)
                        .longValueExact()
                }
                else -> {
                    BigDecimal(remaining)
                        .multiply(monthlyRate)
                        .setScale(0, RoundingMode.HALF_UP)
                        .longValueExact()
                }
            }

            val isLast = idx == tenureMonths - 1
            val principalComponent = if (isLast) {
                remaining
            } else {
                (emiPaise - interestPaise).coerceIn(0L, remaining)
            }
            val totalDue = principalComponent + interestPaise
            val closing = (remaining - principalComponent).coerceAtLeast(0L)

            schedule += LoanInstallmentEntity(
                id = UuidProvider.newUuid(),
                userId = userId,
                loanId = loanId,
                installmentNumber = installmentNo,
                dueDateEpochMillis = dueEpoch,
                openingPrincipalPaise = remaining,
                principalComponentPaise = principalComponent,
                interestComponentPaise = interestPaise,
                feeComponentPaise = 0L,
                totalDuePaise = totalDue,
                paidAmountPaise = 0L,
                closingPrincipalPaise = closing,
                status = InstallmentStatus.PENDING,
                createdAt = nowMillis,
                updatedAt = nowMillis,
                syncState = SyncState.PENDING
            )
            remaining = closing
        }
        return schedule
    }
}
