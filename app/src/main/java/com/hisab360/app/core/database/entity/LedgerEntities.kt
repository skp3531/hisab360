package com.hisab360.app.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.hisab360.app.core.database.CaptureSource
import com.hisab360.app.core.database.LedgerAccountType
import com.hisab360.app.core.database.PaymentMethod
import com.hisab360.app.core.database.SyncState
import com.hisab360.app.core.database.TransactionType
import com.hisab360.app.core.database.VerificationStatus

@Entity(
    tableName = "transactions",
    foreignKeys = [
        ForeignKey(
            entity = UserEntity::class,
            parentColumns = ["id"],
            childColumns = ["userId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index("userId"),
        Index("effectiveAt"),
        Index("sourceAccountId"),
        Index("destinationAccountId"),
        Index("creditCardId"),
        Index("loanId"),
        Index("type"),
        Index("verificationStatus"),
        Index("referenceNumber")
    ]
)
data class TransactionEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val sourceAccountId: String? = null,
    val destinationAccountId: String? = null,
    val creditCardId: String? = null,
    val loanId: String? = null,
    val amountPaise: Long,
    val type: TransactionType,
    val categoryId: String? = null,
    val categoryName: String,
    val merchant: String = "",
    val description: String = "",
    val effectiveAt: Long,
    val effectiveTimezone: String = "Asia/Kolkata",
    val paymentMethod: PaymentMethod = PaymentMethod.BANK_TRANSFER,
    val upiAppId: String? = null,
    val referenceNumber: String = "",
    val captureSource: CaptureSource = CaptureSource.MANUAL,
    val verificationStatus: VerificationStatus = VerificationStatus.VERIFIED,
    val reversedTransactionId: String? = null,
    val isRecurringInstance: Boolean = false,
    val isDemoData: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
    val syncState: SyncState = SyncState.PENDING,
    val version: Long = 1L
)

@Entity(
    tableName = "transaction_sources",
    foreignKeys = [
        ForeignKey(
            entity = TransactionEntity::class,
            parentColumns = ["id"],
            childColumns = ["transactionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index("transactionId"),
        Index(value = ["userId", "sourceFingerprint"], unique = true)
    ]
)
data class TransactionSourceEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val transactionId: String,
    val captureSource: CaptureSource,
    val sourceFingerprint: String,
    val importBatchId: String? = null,
    val rawSnippetRedacted: String = "",
    val matchConfidence: Int = 100,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
    val syncState: SyncState = SyncState.PENDING
)

@Entity(
    tableName = "ledger_accounts",
    foreignKeys = [
        ForeignKey(
            entity = UserEntity::class,
            parentColumns = ["id"],
            childColumns = ["userId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index("userId"),
        Index(value = ["userId", "code"], unique = true),
        Index("linkedEntityId")
    ]
)
data class LedgerAccountEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val code: String,
    val name: String,
    val type: LedgerAccountType,
    val linkedEntityId: String? = null,
    val linkedEntityKind: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
    val syncState: SyncState = SyncState.PENDING
)

@Entity(
    tableName = "journal_entries",
    foreignKeys = [
        ForeignKey(
            entity = UserEntity::class,
            parentColumns = ["id"],
            childColumns = ["userId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index("userId"),
        Index("transactionId"),
        Index(value = ["userId", "idempotencyKey"], unique = true),
        Index("entryDate")
    ]
)
data class JournalEntryEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val transactionId: String? = null,
    val idempotencyKey: String,
    val entryDate: Long,
    val timezone: String = "Asia/Kolkata",
    val description: String,
    val isReversal: Boolean = false,
    val reversesEntryId: String? = null,
    val totalDebitsPaise: Long,
    val totalCreditsPaise: Long,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
    val syncState: SyncState = SyncState.PENDING
)

@Entity(
    tableName = "journal_lines",
    foreignKeys = [
        ForeignKey(
            entity = JournalEntryEntity::class,
            parentColumns = ["id"],
            childColumns = ["journalEntryId"],
            onDelete = ForeignKey.RESTRICT
        ),
        ForeignKey(
            entity = LedgerAccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["ledgerAccountId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index("journalEntryId"),
        Index("ledgerAccountId"),
        Index("userId")
    ]
)
data class JournalLineEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val journalEntryId: String,
    val ledgerAccountId: String,
    val debitPaise: Long,
    val creditPaise: Long,
    val lineOrder: Int,
    val memo: String = "",
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
    val syncState: SyncState = SyncState.PENDING
)
