package com.hisab360.app.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.hisab360.app.core.database.CardEmiStatus
import com.hisab360.app.core.database.CardStatus
import com.hisab360.app.core.database.InstallmentStatus
import com.hisab360.app.core.database.InterestRateType
import com.hisab360.app.core.database.LoanStatus
import com.hisab360.app.core.database.LoanType
import com.hisab360.app.core.database.SyncState

@Entity(
    tableName = "loans",
    foreignKeys = [
        ForeignKey(
            entity = UserEntity::class,
            parentColumns = ["id"],
            childColumns = ["userId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("userId"), Index("status")]
)
data class LoanEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val name: String,
    val lenderName: String,
    val referenceNumber: String,
    val loanType: LoanType,
    val linkedBankAccountId: String? = null,
    val originalPrincipalPaise: Long,
    val outstandingPrincipalPaise: Long,
    val interestRateBps: Int, // e.g., 850 = 8.50% p.a.
    val rateType: InterestRateType,
    val startDateEpochMillis: Long,
    val tenureMonths: Int,
    val emiAmountPaise: Long,
    val dueDayOfMonth: Int,
    val status: LoanStatus = LoanStatus.ACTIVE,
    val processingFeePaise: Long = 0L,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
    val syncState: SyncState = SyncState.PENDING,
    val version: Long = 1L
)

@Entity(
    tableName = "loan_installments",
    foreignKeys = [
        ForeignKey(
            entity = LoanEntity::class,
            parentColumns = ["id"],
            childColumns = ["loanId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index("loanId"),
        Index("dueDateEpochMillis"),
        Index(value = ["loanId", "installmentNumber"], unique = true)
    ]
)
data class LoanInstallmentEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val loanId: String,
    val installmentNumber: Int,
    val dueDateEpochMillis: Long,
    val openingPrincipalPaise: Long,
    val principalComponentPaise: Long,
    val interestComponentPaise: Long,
    val feeComponentPaise: Long = 0L,
    val totalDuePaise: Long,
    val paidAmountPaise: Long = 0L,
    val closingPrincipalPaise: Long,
    val status: InstallmentStatus = InstallmentStatus.PENDING,
    val paidAtEpochMillis: Long? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
    val syncState: SyncState = SyncState.PENDING
)

@Entity(
    tableName = "loan_payments",
    foreignKeys = [
        ForeignKey(
            entity = LoanEntity::class,
            parentColumns = ["id"],
            childColumns = ["loanId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("loanId"), Index("transactionId"), Index("installmentId")]
)
data class LoanPaymentEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val loanId: String,
    val installmentId: String? = null,
    val transactionId: String,
    val paymentDateEpochMillis: Long,
    val principalPaidPaise: Long,
    val interestPaidPaise: Long,
    val feesPaidPaise: Long,
    val totalPaidPaise: Long,
    val isPrepayment: Boolean = false,
    val isForeclosure: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
    val syncState: SyncState = SyncState.PENDING
)

@Entity(
    tableName = "credit_cards",
    foreignKeys = [
        ForeignKey(
            entity = UserEntity::class,
            parentColumns = ["id"],
            childColumns = ["userId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("userId"), Index("status")]
)
data class CreditCardEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val bankName: String,
    val nickname: String,
    val maskedNumber: String,
    val creditLimitPaise: Long,
    val outstandingPaise: Long = 0L,
    val unbilledPaise: Long = 0L,
    val billingCycleDay: Int,
    val dueDayOfMonth: Int,
    val status: CardStatus = CardStatus.ACTIVE,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
    val syncState: SyncState = SyncState.PENDING,
    val version: Long = 1L
)

@Entity(
    tableName = "card_statements",
    foreignKeys = [
        ForeignKey(
            entity = CreditCardEntity::class,
            parentColumns = ["id"],
            childColumns = ["creditCardId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("creditCardId"), Index("dueDateEpochMillis")]
)
data class CardStatementEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val creditCardId: String,
    val cycleStartEpochMillis: Long,
    val cycleEndEpochMillis: Long,
    val statementDateEpochMillis: Long,
    val dueDateEpochMillis: Long,
    val totalDuePaise: Long,
    val minimumDuePaise: Long,
    val paidAmountPaise: Long = 0L,
    val isReconciled: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
    val syncState: SyncState = SyncState.PENDING
)

@Entity(
    tableName = "card_transactions",
    foreignKeys = [
        ForeignKey(
            entity = CreditCardEntity::class,
            parentColumns = ["id"],
            childColumns = ["creditCardId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("creditCardId"), Index("transactionId"), Index("statementId")]
)
data class CardTransactionEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val creditCardId: String,
    val transactionId: String,
    val statementId: String? = null,
    val amountPaise: Long,
    val isRefund: Boolean = false,
    val isConvertedToEmi: Boolean = false,
    val merchant: String,
    val transactionDateEpochMillis: Long,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
    val syncState: SyncState = SyncState.PENDING
)

@Entity(
    tableName = "card_payments",
    foreignKeys = [
        ForeignKey(
            entity = CreditCardEntity::class,
            parentColumns = ["id"],
            childColumns = ["creditCardId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("creditCardId"), Index("transactionId"), Index("statementId")]
)
data class CardPaymentEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val creditCardId: String,
    val statementId: String? = null,
    val transactionId: String,
    val sourceAccountId: String,
    val amountPaise: Long,
    val paymentDateEpochMillis: Long,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
    val syncState: SyncState = SyncState.PENDING
)

@Entity(
    tableName = "card_emi_plans",
    foreignKeys = [
        ForeignKey(
            entity = CreditCardEntity::class,
            parentColumns = ["id"],
            childColumns = ["creditCardId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("creditCardId"), Index("originalCardTransactionId")]
)
data class CardEmiPlanEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val creditCardId: String,
    val originalCardTransactionId: String? = null,
    val title: String,
    val conversionDateEpochMillis: Long,
    val principalPaise: Long,
    val interestRateBps: Int,
    val processingFeePaise: Long,
    val tenureMonths: Int,
    val monthlyEmiPaise: Long,
    val remainingInstallments: Int,
    val outstandingLiabilityPaise: Long,
    val status: CardEmiStatus = CardEmiStatus.ACTIVE,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
    val syncState: SyncState = SyncState.PENDING,
    val version: Long = 1L
)

@Entity(
    tableName = "card_emi_installments",
    foreignKeys = [
        ForeignKey(
            entity = CardEmiPlanEntity::class,
            parentColumns = ["id"],
            childColumns = ["planId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("planId"), Index(value = ["planId", "installmentNumber"], unique = true)]
)
data class CardEmiInstallmentEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val planId: String,
    val installmentNumber: Int,
    val dueDateEpochMillis: Long,
    val principalComponentPaise: Long,
    val interestComponentPaise: Long,
    val totalDuePaise: Long,
    val status: InstallmentStatus = InstallmentStatus.PENDING,
    val billedInStatementId: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
    val syncState: SyncState = SyncState.PENDING
)
