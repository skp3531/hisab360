package com.hisab360.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.hisab360.app.core.database.HisabDatabase
import com.hisab360.app.core.database.SyncOpType
import com.hisab360.app.core.database.entity.SyncOperationEntity
import com.hisab360.app.core.security.KeystoreCryptoManager
import com.hisab360.app.core.security.SecurityPreferences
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
}
