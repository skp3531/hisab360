package com.hisab360.app.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.hisab360.app.core.database.entity.CardEmiInstallmentEntity
import com.hisab360.app.core.database.entity.CardEmiPlanEntity
import com.hisab360.app.core.database.entity.CardPaymentEntity
import com.hisab360.app.core.database.entity.CardStatementEntity
import com.hisab360.app.core.database.entity.CardTransactionEntity
import com.hisab360.app.core.database.entity.CreditCardEntity
import com.hisab360.app.core.database.entity.LoanEntity
import com.hisab360.app.core.database.entity.LoanInstallmentEntity
import com.hisab360.app.core.database.entity.LoanPaymentEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface LoanDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLoan(loan: LoanEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertInstallments(installments: List<LoanInstallmentEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertInstallment(installment: LoanInstallmentEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPayment(payment: LoanPaymentEntity)

    @Query("SELECT * FROM loans WHERE userId = :userId AND deletedAt IS NULL ORDER BY status ASC, name ASC")
    fun observeLoans(userId: String): Flow<List<LoanEntity>>

    @Query("SELECT * FROM loans WHERE userId = :userId AND deletedAt IS NULL")
    suspend fun getLoansOnce(userId: String): List<LoanEntity>

    @Query("SELECT * FROM loans WHERE id = :loanId AND deletedAt IS NULL LIMIT 1")
    suspend fun getLoanById(loanId: String): LoanEntity?

    @Query("SELECT * FROM loan_installments WHERE loanId = :loanId AND deletedAt IS NULL ORDER BY installmentNumber ASC")
    fun observeInstallments(loanId: String): Flow<List<LoanInstallmentEntity>>

    @Query("SELECT * FROM loan_installments WHERE loanId = :loanId AND deletedAt IS NULL ORDER BY installmentNumber ASC")
    suspend fun getInstallmentsOnce(loanId: String): List<LoanInstallmentEntity>

    @Query("SELECT * FROM loan_installments WHERE userId = :userId AND deletedAt IS NULL AND status IN ('PENDING', 'PARTIALLY_PAID', 'OVERDUE') ORDER BY dueDateEpochMillis ASC")
    fun observeUpcomingInstallments(userId: String): Flow<List<LoanInstallmentEntity>>

    @Query("SELECT * FROM loan_installments WHERE userId = :userId AND deletedAt IS NULL AND status IN ('PENDING', 'PARTIALLY_PAID', 'OVERDUE') ORDER BY dueDateEpochMillis ASC")
    suspend fun getUpcomingInstallmentsOnce(userId: String): List<LoanInstallmentEntity>

    @Query("SELECT * FROM loan_payments WHERE loanId = :loanId AND deletedAt IS NULL ORDER BY paymentDateEpochMillis DESC")
    fun observePayments(loanId: String): Flow<List<LoanPaymentEntity>>

    @Transaction
    suspend fun saveLoanWithSchedule(loan: LoanEntity, installments: List<LoanInstallmentEntity>) {
        upsertLoan(loan)
        upsertInstallments(installments)
    }
}

@Dao
interface CreditCardDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCard(card: CreditCardEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStatement(statement: CardStatementEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCardTransaction(cardTxn: CardTransactionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCardPayment(payment: CardPaymentEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCardEmiPlan(plan: CardEmiPlanEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCardEmiInstallments(installments: List<CardEmiInstallmentEntity>)

    @Query("SELECT * FROM credit_cards WHERE userId = :userId AND deletedAt IS NULL ORDER BY status ASC, nickname ASC")
    fun observeCards(userId: String): Flow<List<CreditCardEntity>>

    @Query("SELECT * FROM credit_cards WHERE userId = :userId AND deletedAt IS NULL")
    suspend fun getCardsOnce(userId: String): List<CreditCardEntity>

    @Query("SELECT * FROM credit_cards WHERE id = :cardId AND deletedAt IS NULL LIMIT 1")
    suspend fun getCardById(cardId: String): CreditCardEntity?

    @Query("UPDATE credit_cards SET outstandingPaise = outstandingPaise + :deltaPaise, updatedAt = :updatedAt, version = version + 1, syncState = 'PENDING' WHERE id = :cardId")
    suspend fun applyOutstandingDelta(cardId: String, deltaPaise: Long, updatedAt: Long)

    @Query("SELECT * FROM card_statements WHERE creditCardId = :cardId AND deletedAt IS NULL ORDER BY dueDateEpochMillis DESC")
    fun observeStatements(cardId: String): Flow<List<CardStatementEntity>>

    @Query("SELECT * FROM card_statements WHERE userId = :userId AND deletedAt IS NULL AND paidAmountPaise < totalDuePaise ORDER BY dueDateEpochMillis ASC")
    fun observeUnpaidStatements(userId: String): Flow<List<CardStatementEntity>>

    @Query("SELECT * FROM card_statements WHERE userId = :userId AND deletedAt IS NULL AND paidAmountPaise < totalDuePaise ORDER BY dueDateEpochMillis ASC")
    suspend fun getUnpaidStatementsOnce(userId: String): List<CardStatementEntity>

    @Query("SELECT * FROM card_transactions WHERE creditCardId = :cardId AND deletedAt IS NULL ORDER BY transactionDateEpochMillis DESC")
    fun observeCardTransactions(cardId: String): Flow<List<CardTransactionEntity>>

    @Query("SELECT * FROM card_transactions WHERE id = :id AND deletedAt IS NULL LIMIT 1")
    suspend fun getCardTransactionById(id: String): CardTransactionEntity?

    @Query("UPDATE card_transactions SET isConvertedToEmi = 1, updatedAt = :updatedAt, syncState = 'PENDING' WHERE id = :cardTransactionId")
    suspend fun markCardTransactionConvertedToEmi(cardTransactionId: String, updatedAt: Long)

    @Query("SELECT * FROM card_emi_plans WHERE userId = :userId AND deletedAt IS NULL ORDER BY status ASC, conversionDateEpochMillis DESC")
    fun observeCardEmiPlans(userId: String): Flow<List<CardEmiPlanEntity>>

    @Query("SELECT * FROM card_emi_installments WHERE planId = :planId AND deletedAt IS NULL ORDER BY installmentNumber ASC")
    fun observeCardEmiInstallments(planId: String): Flow<List<CardEmiInstallmentEntity>>
}
