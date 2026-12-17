package com.hisab360.app.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.hisab360.app.core.database.CaptureSource
import com.hisab360.app.core.database.ImportRowStatus
import com.hisab360.app.core.database.ImportStatus
import com.hisab360.app.core.database.PaymentMethod
import com.hisab360.app.core.database.RecurrenceFrequency
import com.hisab360.app.core.database.ReminderType
import com.hisab360.app.core.database.SyncOpType
import com.hisab360.app.core.database.SyncState
import com.hisab360.app.core.database.TransactionType

@Entity(
    tableName = "budgets",
    foreignKeys = [
        ForeignKey(
            entity = UserEntity::class,
            parentColumns = ["id"],
            childColumns = ["userId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("userId"), Index(value = ["userId", "yearMonth"], unique = true)]
)
data class BudgetEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val yearMonth: String, // e.g., "2026-12"
    val overallLimitPaise: Long,
    val alertThresholdPercent: Int = 80,
    val isRecurring: Boolean = true,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
    val syncState: SyncState = SyncState.PENDING,
    val version: Long = 1L
)

@Entity(
    tableName = "budget_categories",
    foreignKeys = [
        ForeignKey(
            entity = BudgetEntity::class,
            parentColumns = ["id"],
            childColumns = ["budgetId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index("budgetId"),
        Index(value = ["budgetId", "categoryName"], unique = true)
    ]
)
data class BudgetCategoryEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val budgetId: String,
    val categoryId: String? = null,
    val categoryName: String,
    val limitPaise: Long,
    val alertThresholdPercent: Int = 80,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
    val syncState: SyncState = SyncState.PENDING
)

@Entity(
    tableName = "recurring_transactions",
    foreignKeys = [
        ForeignKey(
            entity = UserEntity::class,
            parentColumns = ["id"],
            childColumns = ["userId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("userId"), Index("nextDueDateEpochMillis")]
)
data class RecurringTransactionEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val title: String,
    val type: TransactionType,
    val amountPaise: Long,
    val sourceAccountId: String? = null,
    val destinationAccountId: String? = null,
    val creditCardId: String? = null,
    val categoryName: String,
    val paymentMethod: PaymentMethod,
    val frequency: RecurrenceFrequency,
    val nextDueDateEpochMillis: Long,
    val autoPost: Boolean = false,
    val isActive: Boolean = true,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
    val syncState: SyncState = SyncState.PENDING
)

@Entity(
    tableName = "reminders",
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
        Index("triggerAtEpochMillis"),
        Index(value = ["userId", "dedupeKey"], unique = true)
    ]
)
data class ReminderEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val type: ReminderType,
    val dedupeKey: String,
    val title: String,
    val message: String,
    val relatedEntityId: String? = null,
    val triggerAtEpochMillis: Long,
    val isTriggered: Boolean = false,
    val isDismissed: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
    val syncState: SyncState = SyncState.PENDING
)

@Entity(
    tableName = "import_batches",
    foreignKeys = [
        ForeignKey(
            entity = UserEntity::class,
            parentColumns = ["id"],
            childColumns = ["userId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("userId"), Index("targetAccountId")]
)
data class ImportBatchEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val fileName: String,
    val fileFormat: CaptureSource,
    val targetAccountId: String? = null,
    val targetCreditCardId: String? = null,
    val bankParserKey: String = "GENERIC",
    val totalRows: Int,
    val importedRows: Int,
    val duplicateRows: Int,
    val skippedRows: Int,
    val status: ImportStatus,
    val errorSummary: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
    val syncState: SyncState = SyncState.PENDING
)

@Entity(
    tableName = "import_rows",
    foreignKeys = [
        ForeignKey(
            entity = ImportBatchEntity::class,
            parentColumns = ["id"],
            childColumns = ["batchId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("batchId"), Index("matchedTransactionId")]
)
data class ImportRowEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val batchId: String,
    val rowIndex: Int,
    val effectiveDateEpochMillis: Long,
    val amountPaise: Long,
    val isCredit: Boolean,
    val merchantOrNarration: String,
    val referenceNumber: String,
    val suggestedCategory: String,
    val runningBalancePaise: Long? = null,
    val rowHash: String,
    val status: ImportRowStatus,
    val matchedTransactionId: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
    val syncState: SyncState = SyncState.PENDING
)

@Entity(
    tableName = "sync_operations",
    indices = [
        Index("entityType"),
        Index("entityId"),
        Index("nextRetryAtEpochMillis"),
        Index(value = ["entityType", "entityId"], unique = true)
    ]
)
data class SyncOperationEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val entityType: String,
    val entityId: String,
    val opType: SyncOpType,
    val payloadJson: String,
    val baseVersion: Long,
    val attemptCount: Int = 0,
    val lastError: String? = null,
    val nextRetryAtEpochMillis: Long = 0L,
    val isConflict: Boolean = false,
    val serverSnapshotJson: String? = null,
    val createdAt: Long,
    val updatedAt: Long
)

@Entity(
    tableName = "audit_events",
    indices = [Index("userId"), Index("entityId"), Index("createdAt")]
)
data class AuditEventEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val entityType: String,
    val entityId: String,
    val action: String,
    val summary: String,
    val deviceId: String,
    val createdAt: Long,
    val syncState: SyncState = SyncState.PENDING
)
