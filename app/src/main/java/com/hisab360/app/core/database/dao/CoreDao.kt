package com.hisab360.app.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.hisab360.app.core.database.AccountStatus
import com.hisab360.app.core.database.CategoryKind
import com.hisab360.app.core.database.entity.AccountEntity
import com.hisab360.app.core.database.entity.AccountPaymentAppEntity
import com.hisab360.app.core.database.entity.CategoryEntity
import com.hisab360.app.core.database.entity.DeviceEntity
import com.hisab360.app.core.database.entity.PaymentAppEntity
import com.hisab360.app.core.database.entity.UserEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface UserDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(user: UserEntity)

    @Query("SELECT * FROM users WHERE id = :userId AND deletedAt IS NULL LIMIT 1")
    suspend fun getById(userId: String): UserEntity?

    @Query("SELECT * FROM users WHERE id = :userId AND deletedAt IS NULL LIMIT 1")
    fun observeById(userId: String): Flow<UserEntity?>
}

@Dao
interface DeviceDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(device: DeviceEntity)

    @Query("SELECT * FROM devices WHERE userId = :userId AND deletedAt IS NULL ORDER BY lastActiveAt DESC")
    fun observeDevices(userId: String): Flow<List<DeviceEntity>>
}

@Dao
interface AccountDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(account: AccountEntity)

    @Update
    suspend fun update(account: AccountEntity)

    @Query("SELECT * FROM accounts WHERE userId = :userId AND deletedAt IS NULL ORDER BY status ASC, name ASC")
    fun observeAll(userId: String): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts WHERE userId = :userId AND status = :status AND deletedAt IS NULL ORDER BY name ASC")
    fun observeByStatus(userId: String, status: AccountStatus = AccountStatus.ACTIVE): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts WHERE id = :accountId AND deletedAt IS NULL LIMIT 1")
    suspend fun getById(accountId: String): AccountEntity?

    @Query("SELECT * FROM accounts WHERE userId = :userId AND deletedAt IS NULL")
    suspend fun getAllOnce(userId: String): List<AccountEntity>

    @Query(
        "UPDATE accounts SET currentBalancePaise = currentBalancePaise + :deltaPaise, " +
            "reconciledBalancePaise = reconciledBalancePaise + :reconciledDeltaPaise, " +
            "updatedAt = :updatedAt, version = version + 1, syncState = 'PENDING' " +
            "WHERE id = :accountId"
    )
    suspend fun applyBalanceDelta(
        accountId: String,
        deltaPaise: Long,
        reconciledDeltaPaise: Long,
        updatedAt: Long
    )

    @Query(
        "UPDATE accounts SET reconciledBalancePaise = currentBalancePaise, " +
            "lastReconciledAt = :reconciledAt, updatedAt = :reconciledAt, " +
            "version = version + 1, syncState = 'PENDING' WHERE id = :accountId"
    )
    suspend fun markReconciled(accountId: String, reconciledAt: Long)

    @Query("DELETE FROM accounts WHERE userId = :userId")
    suspend fun deleteAllForUser(userId: String)
}

@Dao
interface PaymentAppDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertApp(app: PaymentAppEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLink(link: AccountPaymentAppEntity)

    @Query("SELECT * FROM payment_apps WHERE userId = :userId AND deletedAt IS NULL ORDER BY displayName ASC")
    fun observeApps(userId: String): Flow<List<PaymentAppEntity>>

    @Query("SELECT * FROM payment_apps WHERE userId = :userId AND deletedAt IS NULL")
    suspend fun getAppsOnce(userId: String): List<PaymentAppEntity>

    @Query("SELECT * FROM account_payment_apps WHERE userId = :userId AND deletedAt IS NULL")
    fun observeLinks(userId: String): Flow<List<AccountPaymentAppEntity>>

    @Query("SELECT * FROM account_payment_apps WHERE userId = :userId AND deletedAt IS NULL")
    suspend fun getLinksOnce(userId: String): List<AccountPaymentAppEntity>

    @Query("UPDATE account_payment_apps SET deletedAt = :deletedAt, updatedAt = :deletedAt, syncState = 'PENDING' WHERE paymentAppId = :paymentAppId AND accountId = :accountId")
    suspend fun unlink(paymentAppId: String, accountId: String, deletedAt: Long)
}

@Dao
interface CategoryDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(categories: List<CategoryEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(category: CategoryEntity)

    @Query("SELECT * FROM categories WHERE userId = :userId AND deletedAt IS NULL ORDER BY isDefault DESC, name ASC")
    fun observeAll(userId: String): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories WHERE userId = :userId AND kind = :kind AND deletedAt IS NULL ORDER BY name ASC")
    fun observeByKind(userId: String, kind: CategoryKind): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories WHERE userId = :userId AND deletedAt IS NULL")
    suspend fun getAllOnce(userId: String): List<CategoryEntity>
}
