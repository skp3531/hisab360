package com.hisab360.app.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.hisab360.app.core.database.entity.BudgetCategoryEntity
import com.hisab360.app.core.database.entity.BudgetEntity
import com.hisab360.app.core.database.entity.ImportBatchEntity
import com.hisab360.app.core.database.entity.ImportRowEntity
import com.hisab360.app.core.database.entity.RecurringTransactionEntity
import com.hisab360.app.core.database.entity.ReminderEntity
import com.hisab360.app.core.database.entity.SyncOperationEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BudgetDao {
    @Upsert
    suspend fun upsertBudget(budget: BudgetEntity)

    @Upsert
    suspend fun upsertBudgetCategory(category: BudgetCategoryEntity)

    @Query("SELECT * FROM budgets WHERE userId = :userId AND yearMonth = :yearMonth AND deletedAt IS NULL LIMIT 1")
    fun observeBudgetForMonth(userId: String, yearMonth: String): Flow<BudgetEntity?>

    @Query("SELECT * FROM budgets WHERE userId = :userId AND yearMonth = :yearMonth AND deletedAt IS NULL LIMIT 1")
    suspend fun getBudgetForMonthOnce(userId: String, yearMonth: String): BudgetEntity?

    @Query("SELECT * FROM budgets WHERE userId = :userId AND deletedAt IS NULL ORDER BY yearMonth DESC")
    fun observeAllBudgets(userId: String): Flow<List<BudgetEntity>>

    @Query("SELECT * FROM budget_categories WHERE budgetId = :budgetId AND deletedAt IS NULL ORDER BY categoryName ASC")
    fun observeBudgetCategories(budgetId: String): Flow<List<BudgetCategoryEntity>>

    @Query("SELECT * FROM budget_categories WHERE budgetId = :budgetId AND deletedAt IS NULL")
    suspend fun getBudgetCategoriesOnce(budgetId: String): List<BudgetCategoryEntity>
}

@Dao
interface RecurringDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(recurring: RecurringTransactionEntity)

    @Query("SELECT * FROM recurring_transactions WHERE userId = :userId AND deletedAt IS NULL ORDER BY nextDueDateEpochMillis ASC")
    fun observeAll(userId: String): Flow<List<RecurringTransactionEntity>>

    @Query("SELECT * FROM recurring_transactions WHERE userId = :userId AND isActive = 1 AND deletedAt IS NULL AND nextDueDateEpochMillis <= :upToMillis")
    suspend fun getDueRecurring(userId: String, upToMillis: Long): List<RecurringTransactionEntity>

    @Query("SELECT * FROM recurring_transactions WHERE userId = :userId AND deletedAt IS NULL ORDER BY nextDueDateEpochMillis ASC")
    suspend fun getAllOnce(userId: String): List<RecurringTransactionEntity>

    @Query("SELECT * FROM recurring_transactions WHERE id = :id AND deletedAt IS NULL LIMIT 1")
    suspend fun getById(id: String): RecurringTransactionEntity?
}

@Dao
interface ReminderDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(reminder: ReminderEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(reminder: ReminderEntity)

    @Query("SELECT * FROM reminders WHERE userId = :userId AND isDismissed = 0 AND deletedAt IS NULL ORDER BY triggerAtEpochMillis ASC")
    fun observeActive(userId: String): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM reminders WHERE userId = :userId AND isTriggered = 0 AND isDismissed = 0 AND deletedAt IS NULL AND triggerAtEpochMillis <= :nowMillis")
    suspend fun getPendingToNotify(userId: String, nowMillis: Long): List<ReminderEntity>

    @Query("UPDATE reminders SET isTriggered = 1, updatedAt = :updatedAt WHERE id = :id")
    suspend fun markTriggered(id: String, updatedAt: Long)

    @Query("UPDATE reminders SET isDismissed = 1, updatedAt = :updatedAt WHERE id = :id")
    suspend fun dismiss(id: String, updatedAt: Long)
}

@Dao
interface ImportDao {
    @Upsert
    suspend fun upsertBatch(batch: ImportBatchEntity)

    @Upsert
    suspend fun insertRows(rows: List<ImportRowEntity>)

    @Query("SELECT * FROM import_batches WHERE userId = :userId AND deletedAt IS NULL ORDER BY createdAt DESC")
    fun observeBatches(userId: String): Flow<List<ImportBatchEntity>>

    @Query("SELECT * FROM import_rows WHERE batchId = :batchId AND deletedAt IS NULL ORDER BY rowIndex ASC")
    suspend fun getRowsForBatch(batchId: String): List<ImportRowEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM import_rows WHERE userId = :userId AND rowHash = :rowHash AND status = 'IMPORTED' AND deletedAt IS NULL)")
    suspend fun isRowHashImported(userId: String, rowHash: String): Boolean
}

@Dao
interface SyncOperationDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(op: SyncOperationEntity)

    @Query("SELECT * FROM sync_operations WHERE userId = :userId AND isConflict = 0 AND nextRetryAtEpochMillis <= :nowMillis ORDER BY createdAt ASC")
    suspend fun getReadyOperations(userId: String, nowMillis: Long): List<SyncOperationEntity>

    @Query("SELECT * FROM sync_operations WHERE userId = :userId AND isConflict = 1 ORDER BY updatedAt DESC")
    fun observeConflicts(userId: String): Flow<List<SyncOperationEntity>>

    @Query("SELECT * FROM sync_operations WHERE userId = :userId AND isConflict = 1 ORDER BY updatedAt DESC")
    suspend fun getConflictsOnce(userId: String): List<SyncOperationEntity>

    @Query("SELECT COUNT(*) FROM sync_operations WHERE userId = :userId AND isConflict = 0")
    fun observePendingCount(userId: String): Flow<Int>

    @Query("SELECT COUNT(*) FROM sync_operations WHERE userId = :userId AND isConflict = 1")
    fun observeConflictCount(userId: String): Flow<Int>

    @Query("DELETE FROM sync_operations WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM sync_operations WHERE userId = :userId")
    suspend fun clearAllForUser(userId: String)
}
