package com.hisab360.app.data.repository

import com.hisab360.app.core.database.CardEmiStatus
import com.hisab360.app.core.database.CardStatus
import com.hisab360.app.core.database.HisabDatabase
import com.hisab360.app.core.database.InstallmentStatus
import com.hisab360.app.core.database.InterestRateType
import com.hisab360.app.core.database.PaymentMethod
import com.hisab360.app.core.database.SyncState
import com.hisab360.app.core.database.TransactionType
import com.hisab360.app.core.database.entity.CardEmiInstallmentEntity
import com.hisab360.app.core.database.entity.CardEmiPlanEntity
import com.hisab360.app.core.database.entity.CardPaymentEntity
import com.hisab360.app.core.database.entity.CardStatementEntity
import com.hisab360.app.core.database.entity.CardTransactionEntity
import com.hisab360.app.core.database.entity.CreditCardEntity
import com.hisab360.app.core.utilities.DateTimeUtils
import com.hisab360.app.core.utilities.UuidProvider
import com.hisab360.app.domain.accounting.DoubleEntryAccountingEngine
import com.hisab360.app.domain.accounting.LoanEmiCalculator
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CreditCardRepository @Inject constructor(
    private val db: HisabDatabase,
    private val ledgerRepository: LedgerRepository,
    private val accountingEngine: DoubleEntryAccountingEngine
) {
    private val cardDao = db.creditCardDao()

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeCards(): Flow<List<CreditCardEntity>> =
        ledgerRepository.observeActiveUserId().flatMapLatest { cardDao.observeCards(it) }
    fun observeStatements(cardId: String): Flow<List<CardStatementEntity>> = cardDao.observeStatements(cardId)
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeAllStatements(): Flow<List<CardStatementEntity>> =
        ledgerRepository.observeActiveUserId().flatMapLatest { cardDao.observeAllStatements(it) }
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeUnpaidStatements(): Flow<List<CardStatementEntity>> =
        ledgerRepository.observeActiveUserId().flatMapLatest { cardDao.observeUnpaidStatements(it) }
    fun observeCardTransactions(cardId: String): Flow<List<CardTransactionEntity>> =
        cardDao.observeCardTransactions(cardId)
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeCardEmiPlans(): Flow<List<CardEmiPlanEntity>> =
        ledgerRepository.observeActiveUserId().flatMapLatest { cardDao.observeCardEmiPlans(it) }
    fun observeCardEmiInstallments(planId: String): Flow<List<CardEmiInstallmentEntity>> =
        cardDao.observeCardEmiInstallments(planId)

    suspend fun addCard(
        bankName: String,
        nickname: String,
        maskedNumber: String,
        creditLimitPaise: Long,
        billingCycleDay: Int,
        dueDayOfMonth: Int,
        initialOutstandingPaise: Long = 0L
    ): CreditCardEntity {
        val now = DateTimeUtils.nowEpochMillis()
        val card = CreditCardEntity(
            id = UuidProvider.newUuid(),
            userId = ledgerRepository.activeUserId(),
            bankName = bankName.trim(),
            nickname = nickname.trim(),
            maskedNumber = DateTimeUtils.maskAccountNumber(maskedNumber),
            creditLimitPaise = creditLimitPaise,
            outstandingPaise = initialOutstandingPaise,
            billingCycleDay = billingCycleDay.coerceIn(1, 28),
            dueDayOfMonth = dueDayOfMonth.coerceIn(1, 31),
            status = CardStatus.ACTIVE,
            createdAt = now,
            updatedAt = now
        )
        cardDao.upsertCard(card)
        return card
    }

    suspend fun updateCardDetails(
        cardId: String,
        bankName: String,
        nickname: String,
        maskedNumber: String,
        creditLimitPaise: Long,
        billingCycleDay: Int,
        dueDayOfMonth: Int
    ) {
        val existing = cardDao.getCardById(cardId) ?: error("Credit card not found")
        val now = DateTimeUtils.nowEpochMillis()
        cardDao.upsertCard(
            existing.copy(
                bankName = bankName.trim().ifBlank { existing.bankName },
                nickname = nickname.trim().ifBlank { existing.nickname },
                maskedNumber = if (maskedNumber.isBlank()) existing.maskedNumber else DateTimeUtils.maskAccountNumber(maskedNumber),
                creditLimitPaise = creditLimitPaise.coerceAtLeast(100L),
                billingCycleDay = billingCycleDay.coerceIn(1, 28),
                dueDayOfMonth = dueDayOfMonth.coerceIn(1, 31),
                updatedAt = now,
                version = existing.version + 1,
                syncState = SyncState.PENDING
            )
        )
    }

    suspend fun recordCardPurchase(
        creditCardId: String,
        amountPaise: Long,
        categoryName: String,
        merchant: String,
        description: String = "",
        effectiveAtMillis: Long = DateTimeUtils.nowEpochMillis(),
        sourceFingerprint: String? = null,
        isRecurringInstance: Boolean = false
    ): CardTransactionEntity {
        val card = cardDao.getCardById(creditCardId) ?: error("Credit card not found")
        val now = DateTimeUtils.nowEpochMillis()
        val txn = ledgerRepository.recordTransaction(
            type = TransactionType.CREDIT_CARD_PURCHASE,
            amountPaise = amountPaise,
            creditCardId = creditCardId,
            categoryName = categoryName,
            merchant = merchant,
            description = description.ifBlank { "Card spend on ${card.nickname}" },
            effectiveAtMillis = effectiveAtMillis,
            paymentMethod = PaymentMethod.CREDIT_CARD,
            sourceFingerprint = sourceFingerprint,
            isRecurringInstance = isRecurringInstance
        )
        val cardTxn = CardTransactionEntity(
            id = UuidProvider.newUuid(),
            userId = ledgerRepository.activeUserId(),
            creditCardId = creditCardId,
            transactionId = txn.id,
            amountPaise = amountPaise,
            isRefund = false,
            merchant = merchant,
            transactionDateEpochMillis = effectiveAtMillis,
            createdAt = now,
            updatedAt = now
        )
        cardDao.insertCardTransaction(cardTxn)
        return cardTxn
    }

    suspend fun recordCardPayment(
        creditCardId: String,
        sourceAccountId: String,
        amountPaise: Long,
        statementId: String? = null,
        paymentDateMillis: Long = DateTimeUtils.nowEpochMillis()
    ) {
        val card = cardDao.getCardById(creditCardId) ?: error("Credit card not found")
        val now = DateTimeUtils.nowEpochMillis()
        val txn = ledgerRepository.recordTransaction(
            type = TransactionType.CREDIT_CARD_PAYMENT,
            amountPaise = amountPaise,
            sourceAccountId = sourceAccountId,
            creditCardId = creditCardId,
            categoryName = "Credit Card Bill",
            merchant = card.bankName,
            description = "Bill payment for ${card.nickname}",
            effectiveAtMillis = paymentDateMillis,
            paymentMethod = PaymentMethod.BANK_TRANSFER
        )

        cardDao.insertCardPayment(
            CardPaymentEntity(
                id = UuidProvider.newUuid(),
                userId = ledgerRepository.activeUserId(),
                creditCardId = creditCardId,
                statementId = statementId,
                transactionId = txn.id,
                sourceAccountId = sourceAccountId,
                amountPaise = amountPaise,
                paymentDateEpochMillis = paymentDateMillis,
                createdAt = now,
                updatedAt = now
            )
        )

        if (statementId != null) {
            val statements = cardDao.getUnpaidStatementsOnce(ledgerRepository.activeUserId())
            statements.firstOrNull { it.id == statementId }?.let { stmt ->
                val updatedPaid = stmt.paidAmountPaise + amountPaise
                cardDao.upsertStatement(
                    stmt.copy(
                        paidAmountPaise = updatedPaid,
                        isReconciled = updatedPaid >= stmt.totalDuePaise,
                        updatedAt = now,
                        syncState = SyncState.PENDING
                    )
                )
            }
        }
    }

    suspend fun createOrReconcileStatement(
        creditCardId: String,
        totalDuePaise: Long,
        minimumDuePaise: Long,
        statementDate: LocalDate,
        dueDate: LocalDate
    ): CardStatementEntity {
        val now = DateTimeUtils.nowEpochMillis()
        val cycleStart = statementDate.minusMonths(1).plusDays(1)
        val statement = CardStatementEntity(
            id = UuidProvider.newUuid(),
            userId = ledgerRepository.activeUserId(),
            creditCardId = creditCardId,
            cycleStartEpochMillis = DateTimeUtils.toStartOfDayEpochMillis(cycleStart),
            cycleEndEpochMillis = DateTimeUtils.toEndOfDayEpochMillis(statementDate),
            statementDateEpochMillis = DateTimeUtils.toStartOfDayEpochMillis(statementDate),
            dueDateEpochMillis = DateTimeUtils.toStartOfDayEpochMillis(dueDate),
            totalDuePaise = totalDuePaise,
            minimumDuePaise = minimumDuePaise,
            paidAmountPaise = 0L,
            isReconciled = false,
            createdAt = now,
            updatedAt = now
        )
        cardDao.upsertStatement(statement)
        return statement
    }

    suspend fun deleteCard(cardId: String) {
        val now = DateTimeUtils.nowEpochMillis()
        val userId = ledgerRepository.activeUserId()
        // Delete transactions attached to this card first so trial balance stays balanced
        db.transactionDao().getAllOnce(userId)
            .filter { it.creditCardId == cardId }
            .forEach { txn -> runCatching { ledgerRepository.deleteTransaction(txn.id, "Credit card deleted") } }
        cardDao.softDeleteStatementsForCard(cardId, now)
        cardDao.softDeleteCardTransactionsForCard(cardId, now)
        cardDao.softDeleteCard(cardId, now)
    }

    /**
     * Converts a card purchase into an EMI plan without double-counting the original purchase expense.
     */
    suspend fun convertPurchaseToCardEmi(
        creditCardId: String,
        originalCardTransactionId: String?,
        title: String,
        principalPaise: Long,
        interestRateBps: Int,
        processingFeePaise: Long,
        tenureMonths: Int,
        conversionDate: LocalDate
    ): CardEmiPlanEntity {
        val card = cardDao.getCardById(creditCardId) ?: error("Credit card not found")
        val userId = ledgerRepository.activeUserId()
        val now = DateTimeUtils.nowEpochMillis()
        val planId = UuidProvider.newUuid()
        val emiPaise = LoanEmiCalculator.calculateMonthlyEmiPaise(
            principalPaise = principalPaise,
            annualRateBps = interestRateBps,
            tenureMonths = tenureMonths,
            rateType = if (interestRateBps == 0) InterestRateType.ZERO_INTEREST else InterestRateType.REDUCING_BALANCE
        )

        val plan = CardEmiPlanEntity(
            id = planId,
            userId = userId,
            creditCardId = creditCardId,
            originalCardTransactionId = originalCardTransactionId,
            title = title.trim(),
            conversionDateEpochMillis = DateTimeUtils.toStartOfDayEpochMillis(conversionDate),
            principalPaise = principalPaise,
            interestRateBps = interestRateBps,
            processingFeePaise = processingFeePaise,
            tenureMonths = tenureMonths,
            monthlyEmiPaise = emiPaise,
            remainingInstallments = tenureMonths,
            outstandingLiabilityPaise = principalPaise,
            status = CardEmiStatus.ACTIVE,
            createdAt = now,
            updatedAt = now
        )

        val mc = MathContext(16, RoundingMode.HALF_UP)
        val monthlyRate = BigDecimal(interestRateBps).divide(BigDecimal(120_000), mc)
        var remaining = principalPaise
        val installments = (1..tenureMonths).map { number ->
            val dueDate = conversionDate.plusMonths(number.toLong()).withDayOfMonth(
                card.dueDayOfMonth.coerceAtMost(conversionDate.plusMonths(number.toLong()).lengthOfMonth())
            )
            val interest = if (interestRateBps == 0) 0L else {
                BigDecimal(remaining).multiply(monthlyRate).setScale(0, RoundingMode.HALF_UP).longValueExact()
            }
            val principal = if (number == tenureMonths) remaining else (emiPaise - interest).coerceIn(0L, remaining)
            remaining = (remaining - principal).coerceAtLeast(0L)
            CardEmiInstallmentEntity(
                id = UuidProvider.newUuid(),
                userId = userId,
                planId = planId,
                installmentNumber = number,
                dueDateEpochMillis = DateTimeUtils.toStartOfDayEpochMillis(dueDate),
                principalComponentPaise = principal,
                interestComponentPaise = interest,
                totalDuePaise = principal + interest,
                status = InstallmentStatus.PENDING,
                createdAt = now,
                updatedAt = now
            )
        }

        cardDao.upsertCardEmiPlan(plan)
        cardDao.upsertCardEmiInstallments(installments)
        if (originalCardTransactionId != null) {
            cardDao.markCardTransactionConvertedToEmi(originalCardTransactionId, now)
        }

        accountingEngine.postCardEmiConversion(
            userId = userId,
            deviceId = ledgerRepository.deviceId(),
            creditCardId = creditCardId,
            cardName = card.nickname,
            planId = planId,
            principalPaise = principalPaise,
            processingFeePaise = processingFeePaise,
            conversionDateMillis = plan.conversionDateEpochMillis
        )
        return plan
    }
}
