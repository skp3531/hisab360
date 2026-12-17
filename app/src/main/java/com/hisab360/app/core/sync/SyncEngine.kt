package com.hisab360.app.core.sync

import com.hisab360.app.core.database.HisabDatabase
import com.hisab360.app.core.database.SyncState
import com.hisab360.app.core.database.entity.SyncOperationEntity
import com.hisab360.app.core.network.NetworkMonitor
import com.hisab360.app.core.network.SupabaseClient
import com.hisab360.app.core.security.SecurityPreferences
import com.hisab360.app.core.utilities.AppResult
import com.hisab360.app.core.utilities.DateTimeUtils
import com.hisab360.app.data.repository.LedgerRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.min

sealed class SyncRunStatus {
    data object Idle : SyncRunStatus()
    data object Syncing : SyncRunStatus()
    data class Completed(val pushedCount: Int, val conflictCount: Int) : SyncRunStatus()
    data class Disabled(val reason: String) : SyncRunStatus()
    data class Error(val message: String) : SyncRunStatus()
}

@Singleton
class SyncEngine @Inject constructor(
    private val db: HisabDatabase,
    private val supabase: SupabaseClient,
    private val networkMonitor: NetworkMonitor,
    private val prefs: SecurityPreferences,
    private val ledgerRepository: LedgerRepository
) {
    private val syncDao = db.syncOperationDao()

    private val _status = MutableStateFlow<SyncRunStatus>(SyncRunStatus.Idle)
    val status: StateFlow<SyncRunStatus> = _status.asStateFlow()

    fun observePendingCount(): Flow<Int> = syncDao.observePendingCount(ledgerRepository.activeUserId())
    fun observeConflictCount(): Flow<Int> = syncDao.observeConflictCount(ledgerRepository.activeUserId())
    fun observeConflicts(): Flow<List<SyncOperationEntity>> = syncDao.observeConflicts(ledgerRepository.activeUserId())

    suspend fun syncNow(): SyncRunStatus {
        if (!supabase.isConfigured()) {
            val disabled = SyncRunStatus.Disabled(
                "Cloud sync disabled: add SUPABASE_URL and SUPABASE_ANON_KEY to supabase.properties."
            )
            _status.value = disabled
            return disabled
        }
        if (!supabase.hasActiveSession()) {
            val disabled = SyncRunStatus.Disabled("Sign in to your Hisab 360 cloud account to sync.")
            _status.value = disabled
            return disabled
        }
        if (!networkMonitor.isOnline.value) {
            val err = SyncRunStatus.Error("Offline: changes queued locally and will retry automatically.")
            _status.value = err
            return err
        }

        _status.value = SyncRunStatus.Syncing
        val userId = ledgerRepository.activeUserId()
        val now = DateTimeUtils.nowEpochMillis()
        val queue = syncDao.getReadyOperations(userId, now)

        var pushed = 0
        var conflicts = 0

        for (op in queue) {
            val result = supabase.upsertRecord(
                table = op.entityType,
                payloadJson = op.payloadJson,
                expectedBaseVersion = op.baseVersion
            )
            when (result) {
                is AppResult.Success -> {
                    syncDao.deleteById(op.id)
                    pushed++
                }
                is AppResult.Error -> {
                    if (result.message.startsWith("CONFLICT:")) {
                        conflicts++
                        val snapshot = result.message.removePrefix("CONFLICT:")
                        syncDao.upsert(
                            op.copy(
                                isConflict = true,
                                serverSnapshotJson = snapshot,
                                lastError = "Version conflict detected on server",
                                updatedAt = DateTimeUtils.nowEpochMillis()
                            )
                        )
                    } else {
                        val nextAttempts = op.attemptCount + 1
                        val backoffMs = (1L shl min(nextAttempts, 6)) * 30_000L
                        syncDao.upsert(
                            op.copy(
                                attemptCount = nextAttempts,
                                lastError = result.message,
                                nextRetryAtEpochMillis = DateTimeUtils.nowEpochMillis() + backoffMs,
                                updatedAt = DateTimeUtils.nowEpochMillis()
                            )
                        )
                    }
                }
            }
        }

        prefs.setLastSyncTimestamp(DateTimeUtils.nowEpochMillis())
        val completed = SyncRunStatus.Completed(pushed, conflicts)
        _status.value = completed
        return completed
    }

    suspend fun resolveConflictKeepLocal(operation: SyncOperationEntity) {
        if (!supabase.isConfigured() || !supabase.hasActiveSession()) return
        val result = supabase.upsertRecord(
            table = operation.entityType,
            payloadJson = operation.payloadJson,
            expectedBaseVersion = null // Force user-confirmed local resolution
        )
        if (result is AppResult.Success) {
            syncDao.deleteById(operation.id)
        }
    }

    suspend fun resolveConflictAcceptServer(operation: SyncOperationEntity) {
        // Discard local pending mutation; if transaction, mark local synced or keep server snapshot
        syncDao.deleteById(operation.id)
        if (operation.entityType == "transactions") {
            db.transactionDao().getById(operation.entityId)?.let { txn ->
                db.transactionDao().upsert(txn.copy(syncState = SyncState.SYNCED))
            }
        }
    }
}
