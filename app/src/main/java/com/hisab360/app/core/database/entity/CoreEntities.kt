package com.hisab360.app.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.hisab360.app.core.database.AccountStatus
import com.hisab360.app.core.database.AccountType
import com.hisab360.app.core.database.CategoryKind
import com.hisab360.app.core.database.SyncState
import com.hisab360.app.core.database.UpiProviderType

@Entity(tableName = "users")
data class UserEntity(
    @PrimaryKey val id: String,
    val email: String,
    val displayName: String,
    val defaultCurrency: String = "INR",
    val dateFormat: String = "dd/MM/yyyy",
    val timezone: String = "Asia/Kolkata",
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
    val syncState: SyncState = SyncState.LOCAL_ONLY,
    val version: Long = 1L
)

@Entity(
    tableName = "devices",
    foreignKeys = [
        ForeignKey(
            entity = UserEntity::class,
            parentColumns = ["id"],
            childColumns = ["userId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("userId")]
)
data class DeviceEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val deviceName: String,
    val platform: String = "ANDROID",
    val appVersion: String,
    val lastActiveAt: Long,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
    val syncState: SyncState = SyncState.PENDING
)

@Entity(
    tableName = "accounts",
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
data class AccountEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val name: String,
    val bankName: String,
    val type: AccountType,
    val maskedNumber: String,
    val openingBalancePaise: Long,
    val openingDateEpochMillis: Long,
    val currentBalancePaise: Long,
    val reconciledBalancePaise: Long,
    val lastReconciledAt: Long? = null,
    val currency: String = "INR",
    val status: AccountStatus = AccountStatus.ACTIVE,
    val includeInTotalBalance: Boolean = true,
    val timezone: String = "Asia/Kolkata",
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
    val syncState: SyncState = SyncState.PENDING,
    val version: Long = 1L
) {
    val includeInNetWorth: Boolean
        get() = includeInTotalBalance
}

@Entity(
    tableName = "payment_apps",
    foreignKeys = [
        ForeignKey(
            entity = UserEntity::class,
            parentColumns = ["id"],
            childColumns = ["userId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("userId")]
)
data class PaymentAppEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val provider: UpiProviderType,
    val displayName: String,
    val upiHandle: String,
    val isActive: Boolean = true,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
    val syncState: SyncState = SyncState.PENDING,
    val version: Long = 1L
)

@Entity(
    tableName = "account_payment_apps",
    foreignKeys = [
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["accountId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = PaymentAppEntity::class,
            parentColumns = ["id"],
            childColumns = ["paymentAppId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index("accountId"),
        Index("paymentAppId"),
        Index(value = ["accountId", "paymentAppId"], unique = true)
    ]
)
data class AccountPaymentAppEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val accountId: String,
    val paymentAppId: String,
    val isDefaultForApp: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
    val syncState: SyncState = SyncState.PENDING
)

@Entity(
    tableName = "categories",
    foreignKeys = [
        ForeignKey(
            entity = UserEntity::class,
            parentColumns = ["id"],
            childColumns = ["userId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("userId"), Index(value = ["userId", "name", "kind"], unique = true)]
)
data class CategoryEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val name: String,
    val kind: CategoryKind,
    val iconKey: String,
    val colorHex: Long,
    val isDefault: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
    val syncState: SyncState = SyncState.PENDING,
    val version: Long = 1L
)
