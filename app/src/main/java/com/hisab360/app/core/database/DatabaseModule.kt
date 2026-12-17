package com.hisab360.app.core.database

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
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
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): HisabDatabase {
        return Room.databaseBuilder(
            context,
            HisabDatabase::class.java,
            HisabDatabase.DB_NAME
        )
            .addMigrations(*HisabDatabase.ALL_MIGRATIONS)
            .addCallback(object : RoomDatabase.Callback() {
                override fun onOpen(db: SupportSQLiteDatabase) {
                    super.onOpen(db)
                    HisabDatabase.enforceForeignKeys(db)
                }
            })
            .build()
    }

    @Provides fun provideUserDao(db: HisabDatabase): UserDao = db.userDao()
    @Provides fun provideDeviceDao(db: HisabDatabase): DeviceDao = db.deviceDao()
    @Provides fun provideAccountDao(db: HisabDatabase): AccountDao = db.accountDao()
    @Provides fun providePaymentAppDao(db: HisabDatabase): PaymentAppDao = db.paymentAppDao()
    @Provides fun provideCategoryDao(db: HisabDatabase): CategoryDao = db.categoryDao()
    @Provides fun provideTransactionDao(db: HisabDatabase): TransactionDao = db.transactionDao()
    @Provides fun provideLedgerDao(db: HisabDatabase): LedgerDao = db.ledgerDao()
    @Provides fun provideAuditDao(db: HisabDatabase): AuditDao = db.auditDao()
    @Provides fun provideLoanDao(db: HisabDatabase): LoanDao = db.loanDao()
    @Provides fun provideCreditCardDao(db: HisabDatabase): CreditCardDao = db.creditCardDao()
    @Provides fun provideBudgetDao(db: HisabDatabase): BudgetDao = db.budgetDao()
    @Provides fun provideRecurringDao(db: HisabDatabase): RecurringDao = db.recurringDao()
    @Provides fun provideReminderDao(db: HisabDatabase): ReminderDao = db.reminderDao()
    @Provides fun provideImportDao(db: HisabDatabase): ImportDao = db.importDao()
    @Provides fun provideSyncOperationDao(db: HisabDatabase): SyncOperationDao = db.syncOperationDao()
}
