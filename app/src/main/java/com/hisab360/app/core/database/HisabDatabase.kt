package com.hisab360.app.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.hisab360.app.core.database.dao.AccountDao
import com.hisab360.app.core.database.dao.AuditDao
import com.hisab360.app.core.database.dao.BudgetDao
import com.hisab360.app.core.database.dao.CategoryDao
import com.hisab360.app.core.database.dao.CreditCardDao
import com.hisab360.app.core.database.dao.DeviceDao
import com.hisab360.app.core.database.dao.ImportDao
import com.hisab360.app.core.database.dao.LedgerDao
import com.hisab360.app.core.database.dao.LoanDao
import com.hisab360.app.core.database.dao.PaymentAppDao
import com.hisab360.app.core.database.dao.RecurringDao
import com.hisab360.app.core.database.dao.ReminderDao
import com.hisab360.app.core.database.dao.SyncOperationDao
import com.hisab360.app.core.database.dao.TransactionDao
import com.hisab360.app.core.database.dao.UserDao
import com.hisab360.app.core.database.entity.AccountEntity
import com.hisab360.app.core.database.entity.AccountPaymentAppEntity
import com.hisab360.app.core.database.entity.AuditEventEntity
import com.hisab360.app.core.database.entity.BudgetCategoryEntity
import com.hisab360.app.core.database.entity.BudgetEntity
import com.hisab360.app.core.database.entity.CardEmiInstallmentEntity
import com.hisab360.app.core.database.entity.CardEmiPlanEntity
import com.hisab360.app.core.database.entity.CardPaymentEntity
import com.hisab360.app.core.database.entity.CardStatementEntity
import com.hisab360.app.core.database.entity.CardTransactionEntity
import com.hisab360.app.core.database.entity.CategoryEntity
import com.hisab360.app.core.database.entity.CreditCardEntity
import com.hisab360.app.core.database.entity.DeviceEntity
import com.hisab360.app.core.database.entity.ImportBatchEntity
import com.hisab360.app.core.database.entity.ImportRowEntity
import com.hisab360.app.core.database.entity.JournalEntryEntity
import com.hisab360.app.core.database.entity.JournalLineEntity
import com.hisab360.app.core.database.entity.LedgerAccountEntity
import com.hisab360.app.core.database.entity.LoanEntity
import com.hisab360.app.core.database.entity.LoanInstallmentEntity
import com.hisab360.app.core.database.entity.LoanPaymentEntity
import com.hisab360.app.core.database.entity.PaymentAppEntity
import com.hisab360.app.core.database.entity.RecurringTransactionEntity
import com.hisab360.app.core.database.entity.ReminderEntity
import com.hisab360.app.core.database.entity.SyncOperationEntity
import com.hisab360.app.core.database.entity.TransactionEntity
import com.hisab360.app.core.database.entity.TransactionSourceEntity
import com.hisab360.app.core.database.entity.UserEntity

@Database(
    entities = [
        UserEntity::class,
        DeviceEntity::class,
        AccountEntity::class,
        PaymentAppEntity::class,
        AccountPaymentAppEntity::class,
        CategoryEntity::class,
        TransactionEntity::class,
        TransactionSourceEntity::class,
        LedgerAccountEntity::class,
        JournalEntryEntity::class,
        JournalLineEntity::class,
        LoanEntity::class,
        LoanInstallmentEntity::class,
        LoanPaymentEntity::class,
        CreditCardEntity::class,
        CardStatementEntity::class,
        CardTransactionEntity::class,
        CardPaymentEntity::class,
        CardEmiPlanEntity::class,
        CardEmiInstallmentEntity::class,
        BudgetEntity::class,
        BudgetCategoryEntity::class,
        RecurringTransactionEntity::class,
        ReminderEntity::class,
        ImportBatchEntity::class,
        ImportRowEntity::class,
        SyncOperationEntity::class,
        AuditEventEntity::class
    ],
    version = 1,
    exportSchema = true
)
@TypeConverters(DatabaseConverters::class)
abstract class HisabDatabase : RoomDatabase() {
    abstract fun userDao(): UserDao
    abstract fun deviceDao(): DeviceDao
    abstract fun accountDao(): AccountDao
    abstract fun paymentAppDao(): PaymentAppDao
    abstract fun categoryDao(): CategoryDao
    abstract fun transactionDao(): TransactionDao
    abstract fun ledgerDao(): LedgerDao
    abstract fun auditDao(): AuditDao
    abstract fun loanDao(): LoanDao
    abstract fun creditCardDao(): CreditCardDao
    abstract fun budgetDao(): BudgetDao
    abstract fun recurringDao(): RecurringDao
    abstract fun reminderDao(): ReminderDao
    abstract fun importDao(): ImportDao
    abstract fun syncOperationDao(): SyncOperationDao

    companion object {
        const val DB_NAME = "hisab360_ledger.db"

        /**
         * Explicit migration registry; destructive migrations are strictly forbidden
         * to safeguard real user financial ledgers.
         */
        val ALL_MIGRATIONS: Array<Migration> = arrayOf(
            // Future additive migrations go here, e.g. MIGRATION_1_2
        )

        fun enforceForeignKeys(db: SupportSQLiteDatabase) {
            db.execSQL("PRAGMA foreign_keys=ON;")
        }
    }
}
