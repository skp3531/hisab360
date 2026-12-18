package com.hisab360.app.data.repository

import com.hisab360.app.core.database.CaptureSource
import com.hisab360.app.core.database.HisabDatabase
import com.hisab360.app.core.database.InstallmentStatus
import com.hisab360.app.core.database.InterestRateType
import com.hisab360.app.core.database.LoanStatus
import com.hisab360.app.core.database.LoanType
import com.hisab360.app.core.database.PaymentMethod
import com.hisab360.app.core.database.SyncState
import com.hisab360.app.core.database.TransactionType
import com.hisab360.app.core.database.entity.LoanEntity
import com.hisab360.app.core.database.entity.LoanInstallmentEntity
import com.hisab360.app.core.database.entity.LoanPaymentEntity
import com.hisab360.app.core.utilities.DateTimeUtils
import com.hisab360.app.core.utilities.UuidProvider
import com.hisab360.app.domain.accounting.LoanEmiCalculator
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LoanRepository @Inject constructor(
    private val db: HisabDatabase,
    private val ledgerRepository: LedgerRepository
) {
    private val loanDao = db.loanDao()

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeLoans(): Flow<List<LoanEntity>> =
        ledgerRepository.observeActiveUserId().flatMapLatest { loanDao.observeLoans(it) }

    fun observeInstallments(loanId: String): Flow<List<LoanInstallmentEntity>> =
        loanDao.observeInstallments(loanId)

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeUpcomingInstallments(): Flow<List<LoanInstallmentEntity>> =
        ledgerRepository.observeActiveUserId().flatMapLatest { loanDao.observeUpcomingInstallments(it) }

    fun observePayments(loanId: String): Flow<List<LoanPaymentEntity>> =
        loanDao.observePayments(loanId)

    suspend fun createLoan(
        name: String,
        lenderName: String,
        referenceNumber: String,
        loanType: LoanType,
        linkedBankAccountId: String?,
        principalPaise: Long,
        interestRateBps: Int,
        rateType: InterestRateType,
        startDate: LocalDate,
        tenureMonths: Int,
        dueDayOfMonth: Int,
        recordDisbursementToAccount: Boolean = false,
        overrideEmiPaise: Long? = null
    ): LoanEntity {
        val userId = ledgerRepository.activeUserId()
        val now = DateTimeUtils.nowEpochMillis()
        val loanId = UuidProvider.newUuid()
        val emiPaise = overrideEmiPaise?.takeIf { it > 0L }
            ?: LoanEmiCalculator.calculateMonthlyEmiPaise(principalPaise, interestRateBps, tenureMonths, rateType)

        val loan = LoanEntity(
            id = loanId,
            userId = userId,
            name = name.trim(),
            lenderName = lenderName.trim(),
            referenceNumber = referenceNumber.trim(),
            loanType = loanType,
            linkedBankAccountId = linkedBankAccountId,
            originalPrincipalPaise = principalPaise,
            outstandingPrincipalPaise = principalPaise,
            interestRateBps = interestRateBps,
            rateType = rateType,
            startDateEpochMillis = DateTimeUtils.toStartOfDayEpochMillis(startDate),
            tenureMonths = tenureMonths,
            emiAmountPaise = emiPaise,
            dueDayOfMonth = dueDayOfMonth.coerceIn(1, 31),
            status = LoanStatus.ACTIVE,
            createdAt = now,
            updatedAt = now
        )

        val schedule = LoanEmiCalculator.generateSchedule(
            userId = userId,
            loanId = loanId,
            principalPaise = principalPaise,
            annualRateBps = interestRateBps,
            tenureMonths = tenureMonths,
            rateType = rateType,
            startDate = startDate,
            dueDayOfMonth = dueDayOfMonth,
            overrideEmiPaise = emiPaise,
            nowMillis = now
        )

        loanDao.saveLoanWithSchedule(loan, schedule)

        if (recordDisbursementToAccount && linkedBankAccountId != null) {
            ledgerRepository.recordTransaction(
                type = TransactionType.LOAN_DISBURSEMENT,
                amountPaise = principalPaise,
                destinationAccountId = linkedBankAccountId,
                loanId = loanId,
                categoryName = "Loan Disbursement",
                merchant = lenderName,
                description = "Disbursement of $name",
                effectiveAtMillis = loan.startDateEpochMillis,
                paymentMethod = PaymentMethod.BANK_TRANSFER,
                captureSource = CaptureSource.MANUAL
            )
        }
        return loan
    }

    suspend fun recordEmiPayment(
        loanId: String,
        sourceAccountId: String,
        amountPaise: Long,
        feesPaise: Long = 0L,
        paymentDateMillis: Long = DateTimeUtils.nowEpochMillis(),
        isPrepayment: Boolean = false,
        isForeclosure: Boolean = false
    ) {
        val loan = loanDao.getLoanById(loanId) ?: error("Loan not found")
        val userId = ledgerRepository.activeUserId()
        val now = DateTimeUtils.nowEpochMillis()
        val schedule = loanDao.getInstallmentsOnce(loanId)
        val nextPending = schedule.firstOrNull {
            it.status == InstallmentStatus.PENDING ||
                it.status == InstallmentStatus.PARTIALLY_PAID ||
                it.status == InstallmentStatus.OVERDUE
        }

        val interestPaid: Long
        val principalPaid: Long

        if (isPrepayment || isForeclosure || nextPending == null) {
            interestPaid = 0L
            principalPaid = (amountPaise - feesPaise).coerceAtLeast(0L).coerceAtMost(loan.outstandingPrincipalPaise)
        } else {
            val remainingDueOnInst = (nextPending.totalDuePaise - nextPending.paidAmountPaise).coerceAtLeast(0L)
            val effectivePay = (amountPaise - feesPaise).coerceAtLeast(0L)
            val expectedInterest = nextPending.interestComponentPaise
            interestPaid = effectivePay.coerceAtMost(expectedInterest)
            principalPaid = (effectivePay - interestPaid).coerceAtMost(loan.outstandingPrincipalPaise)

            val newPaid = nextPending.paidAmountPaise + effectivePay
            val newStatus = if (newPaid >= nextPending.totalDuePaise || effectivePay >= remainingDueOnInst) {
                InstallmentStatus.PAID
            } else {
                InstallmentStatus.PARTIALLY_PAID
            }
            loanDao.upsertInstallment(
                nextPending.copy(
                    paidAmountPaise = newPaid,
                    status = newStatus,
                    paidAtEpochMillis = paymentDateMillis,
                    updatedAt = now,
                    syncState = SyncState.PENDING
                )
            )
        }

        val txn = ledgerRepository.recordTransaction(
            type = TransactionType.LOAN_PAYMENT,
            amountPaise = amountPaise,
            sourceAccountId = sourceAccountId,
            loanId = loanId,
            categoryName = "EMI & Loan",
            merchant = loan.lenderName,
            description = when {
                isForeclosure -> "Loan foreclosure: ${loan.name}"
                isPrepayment -> "Loan partial prepayment: ${loan.name}"
                else -> "EMI payment: ${loan.name}"
            },
            effectiveAtMillis = paymentDateMillis,
            paymentMethod = PaymentMethod.AUTO_DEBIT,
            loanPrincipalPaise = principalPaid,
            loanInterestPaise = interestPaid,
            loanFeesPaise = feesPaise
        )

        loanDao.insertPayment(
            LoanPaymentEntity(
                id = UuidProvider.newUuid(),
                userId = userId,
                loanId = loanId,
                installmentId = nextPending?.id,
                transactionId = txn.id,
                paymentDateEpochMillis = paymentDateMillis,
                principalPaidPaise = principalPaid,
                interestPaidPaise = interestPaid,
                feesPaidPaise = feesPaise,
                totalPaidPaise = amountPaise,
                isPrepayment = isPrepayment,
                isForeclosure = isForeclosure,
                createdAt = now,
                updatedAt = now
            )
        )

        val newOutstanding = (loan.outstandingPrincipalPaise - principalPaid).coerceAtLeast(0L)
        val newStatus = when {
            isForeclosure || newOutstanding == 0L -> if (isForeclosure) LoanStatus.FORECLOSED else LoanStatus.CLOSED
            else -> LoanStatus.ACTIVE
        }
        loanDao.upsertLoan(
            loan.copy(
                outstandingPrincipalPaise = newOutstanding,
                status = newStatus,
                updatedAt = now,
                version = loan.version + 1,
                syncState = SyncState.PENDING
            )
        )

        if (isPrepayment && newOutstanding > 0L) {
            recomputeRemainingSchedule(loan, newOutstanding, loan.interestRateBps, now)
        }
    }

    suspend fun updateFloatingInterestRate(loanId: String, newRateBps: Int) {
        val loan = loanDao.getLoanById(loanId) ?: return
        val now = DateTimeUtils.nowEpochMillis()
        val updatedLoan = loan.copy(
            interestRateBps = newRateBps,
            updatedAt = now,
            version = loan.version + 1,
            syncState = SyncState.PENDING
        )
        loanDao.upsertLoan(updatedLoan)
        if (loan.outstandingPrincipalPaise > 0L) {
            recomputeRemainingSchedule(updatedLoan, loan.outstandingPrincipalPaise, newRateBps, now)
        }
    }

    suspend fun deleteLoan(loanId: String) {
        val now = DateTimeUtils.nowEpochMillis()
        loanDao.softDeleteInstallmentsForLoan(loanId, now)
        loanDao.softDeleteLoan(loanId, now)
    }

    private suspend fun recomputeRemainingSchedule(
        loan: LoanEntity,
        remainingPrincipalPaise: Long,
        rateBps: Int,
        nowMillis: Long
    ) {
        val existing = loanDao.getInstallmentsOnce(loan.id)
        val pending = existing.filter { it.status == InstallmentStatus.PENDING || it.status == InstallmentStatus.OVERDUE }
        if (pending.isEmpty()) return
        val firstPending = pending.first()
        val startDate = DateTimeUtils.toLocalDate(firstPending.dueDateEpochMillis)
        val regenerated = LoanEmiCalculator.generateSchedule(
            userId = loan.userId,
            loanId = loan.id,
            principalPaise = remainingPrincipalPaise,
            annualRateBps = rateBps,
            tenureMonths = pending.size,
            rateType = loan.rateType,
            startDate = startDate,
            dueDayOfMonth = loan.dueDayOfMonth,
            startingInstallmentNumber = firstPending.installmentNumber,
            nowMillis = nowMillis
        )
        // Map regenerated items onto existing installment IDs so primary keys stay stable
        val merged = pending.zip(regenerated).map { (oldRow, newRow) ->
            newRow.copy(id = oldRow.id)
        }
        loanDao.upsertInstallments(merged)
    }
}
