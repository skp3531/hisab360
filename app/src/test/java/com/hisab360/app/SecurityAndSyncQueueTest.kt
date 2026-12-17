package com.hisab360.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.hisab360.app.core.database.AccountStatus
import com.hisab360.app.core.database.AccountType
import com.hisab360.app.core.database.HisabDatabase
import com.hisab360.app.core.database.SyncOpType
import com.hisab360.app.core.database.entity.AccountEntity
import com.hisab360.app.core.database.entity.SyncOperationEntity
import com.hisab360.app.core.network.NetworkMonitor
import com.hisab360.app.core.network.SupabaseClient
import com.hisab360.app.core.security.KeystoreCryptoManager
import com.hisab360.app.core.security.SecurityPreferences
import com.hisab360.app.core.sync.SyncEngine
import com.hisab360.app.core.utilities.AppResult
import com.hisab360.app.data.repository.LedgerRepository
import com.hisab360.app.domain.accounting.DoubleEntryAccountingEngine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SecurityAndSyncQueueTest {

    private lateinit var context: Context
    private lateinit var db: HisabDatabase
    private lateinit var prefs: SecurityPreferences

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, HisabDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        prefs = SecurityPreferences(context, KeystoreCryptoManager())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun hashesAndVerifiesPinSecurely() {
        assertFalse(prefs.setPin("12")) // too short
        assertTrue(prefs.setPin("4829"))
        assertTrue(prefs.verifyPin("4829"))
        assertFalse(prefs.verifyPin("0000"))
        prefs.clearPin()
        assertFalse(prefs.hasPinConfigured())
    }

    @Test
    fun queuesSyncOperationsAndPreservesConflicts() = runBlocking {
        val syncDao = db.syncOperationDao()
        val userId = prefs.getActiveUserId()
        val now = System.currentTimeMillis()

        val op = SyncOperationEntity(
            id = "op-1",
            userId = userId,
            entityType = "transactions",
            entityId = "txn-1",
            opType = SyncOpType.UPSERT,
            payloadJson = """{"id":"txn-1","amount_paise":50000}""",
            baseVersion = 2L,
            createdAt = now,
            updatedAt = now
        )
        syncDao.upsert(op)
        assertEquals(1, syncDao.observePendingCount(userId).first())

        // Simulate version conflict preserving server snapshot
        syncDao.upsert(
            op.copy(
                isConflict = true,
                serverSnapshotJson = """{"id":"txn-1","amount_paise":60000,"version":2}""",
                lastError = "Version conflict"
            )
        )
        assertEquals(0, syncDao.observePendingCount(userId).first())
        assertEquals(1, syncDao.observeConflictCount(userId).first())

        val conflicts = syncDao.observeConflicts(userId).first()
        assertTrue(conflicts.first().serverSnapshotJson!!.contains("60000"))
    }

    @Test
    fun acceptServerConflictAppliesRemoteSnapshotAndArchivesAuditCopy() = runBlocking {
        val engine = DoubleEntryAccountingEngine(db)
        val ledgerRepo = LedgerRepository(db, engine, prefs)
        ledgerRepo.ensureBootstrapped()
        val userId = ledgerRepo.activeUserId()
        val syncEngine = SyncEngine(db, SupabaseClient(prefs), NetworkMonitor(context), prefs, ledgerRepo)

        val now = System.currentTimeMillis()
        val account = AccountEntity(
            id = "acc-conflict-1",
            userId = userId,
            name = "Local HDFC",
            bankName = "HDFC",
            type = AccountType.SAVINGS,
            maskedNumber = "1234",
            openingBalancePaise = 100_000L,
            openingDateEpochMillis = now,
            currentBalancePaise = 100_000L,
            reconciledBalancePaise = 100_000L,
            status = AccountStatus.ACTIVE,
            version = 1L,
            createdAt = now,
            updatedAt = now
        )
        db.accountDao().upsert(account)

        val serverJson = """
            {
              "id": "acc-conflict-1",
              "user_id": "$userId",
              "name": "Server HDFC",
              "bank_name": "HDFC",
              "type": "SAVINGS",
              "masked_number": "1234",
              "currency_code": "INR",
              "opening_balance_paise": 100000,
              "current_balance_paise": 100000,
              "opening_date": $now,
              "status": "ACTIVE",
              "is_demo": false,
              "sync_state": "SYNCED",
              "version": 2,
              "created_at": $now,
              "updated_at": ${now + 5000L},
              "deleted_at": null
            }
        """.trimIndent()
        val conflictOp = SyncOperationEntity(
            id = "op-acc-conflict",
            userId = userId,
            entityType = "accounts",
            entityId = account.id,
            opType = SyncOpType.UPSERT,
            payloadJson = """{"id":"acc-conflict-1","name":"Local HDFC","version":1}""",
            baseVersion = 1L,
            isConflict = true,
            serverSnapshotJson = serverJson,
            lastError = "Version conflict",
            createdAt = now,
            updatedAt = now
        )
        db.syncOperationDao().upsert(conflictOp)

        val result = syncEngine.resolveConflictAcceptServer(conflictOp)
        assertTrue(result is AppResult.Success)
        val updated = db.accountDao().getById(account.id)!!
        assertEquals("Server HDFC", updated.name)
        assertEquals(2L, updated.version)
        assertEquals(0, db.syncOperationDao().observeConflictCount(userId).first())

        val events = db.auditDao().observeRecent(userId).first()
        assertTrue(events.any { it.action.contains("ACCEPT_SERVER") && it.entityId == account.id })
    }
}
