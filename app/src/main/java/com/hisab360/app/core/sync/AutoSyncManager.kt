package com.hisab360.app.core.sync

import android.content.Context
import androidx.room.InvalidationTracker
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.hisab360.app.core.database.HisabDatabase
import com.hisab360.app.core.network.NetworkMonitor
import com.hisab360.app.core.network.SupabaseClient
import com.hisab360.app.core.security.SecurityPreferences
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Automatically synchronizes local changes to Supabase whenever any financial record is
 * created, modified, or deleted. Falls back to constrained WorkManager retry when offline.
 */
@Singleton
class AutoSyncManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: HisabDatabase,
    private val syncEngine: Lazy<SyncEngine>,
    private val supabase: SupabaseClient,
    private val networkMonitor: NetworkMonitor,
    private val prefs: SecurityPreferences
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var debounceJob: Job? = null
    private var observerRegistered = false

    fun startObserving() {
        if (observerRegistered) return
        observerRegistered = true

        db.invalidationTracker.addObserver(
            object : InvalidationTracker.Observer(
                "accounts",
                "payment_apps",
                "account_payment_apps",
                "categories",
                "transactions",
                "journal_entries",
                "journal_lines",
                "credit_cards",
                "card_statements",
                "card_transactions",
                "card_payments",
                "loans",
                "loan_installments",
                "loan_payments",
                "budgets",
                "budget_categories",
                "recurring_transactions",
                "sync_operations"
            ) {
                override fun onInvalidated(tables: Set<String>) {
                    scheduleDebouncedSync()
                }
            }
        )

        scope.launch {
            networkMonitor.isOnline
                .filter { it }
                .collect {
                    if (supabase.hasActiveSession() && hasPendingLocalChanges(prefs.getActiveUserId())) {
                        scheduleDebouncedSync(delayMs = 250L)
                    }
                }
        }
    }

    fun scheduleDebouncedSync(delayMs: Long = 700L) {
        if (!supabase.hasActiveSession()) return
        debounceJob?.cancel()
        debounceJob = scope.launch {
            delay(delayMs)
            val userId = prefs.getActiveUserId()
            if (!hasPendingLocalChanges(userId)) return@launch

            if (!networkMonitor.isOnline.value) {
                enqueueDeferredOnlineSync()
                return@launch
            }

            when (syncEngine.get().syncNow()) {
                is SyncRunStatus.Error -> enqueueDeferredOnlineSync()
                else -> Unit
            }
        }
    }

    fun triggerImmediateSyncIfSignedIn() {
        if (!supabase.hasActiveSession()) return
        scope.launch {
            if (networkMonitor.isOnline.value) {
                val res = syncEngine.get().syncNow()
                if (res is SyncRunStatus.Error) {
                    enqueueDeferredOnlineSync()
                }
            } else if (hasPendingLocalChanges(prefs.getActiveUserId())) {
                enqueueDeferredOnlineSync()
            }
        }
    }

    private fun hasPendingLocalChanges(userId: String): Boolean {
        val tables = listOf(
            "accounts", "payment_apps", "account_payment_apps", "categories",
            "transactions", "journal_entries", "credit_cards", "loans", "budgets"
        )
        val sqlDb = db.openHelper.readableDatabase
        val queued = sqlDb.query(
            "SELECT EXISTS(SELECT 1 FROM sync_operations WHERE userId = ? AND isConflict = 0)",
            arrayOf(userId)
        ).use { c -> c.moveToFirst() && c.getInt(0) == 1 }
        if (queued) return true

        for (table in tables) {
            val dirty = sqlDb.query(
                "SELECT EXISTS(SELECT 1 FROM $table WHERE userId = ? AND syncState != 'SYNCED')",
                arrayOf(userId)
            ).use { c -> c.moveToFirst() && c.getInt(0) == 1 }
            if (dirty) return true
        }
        return false
    }

    private fun enqueueDeferredOnlineSync() {
        runCatching {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = OneTimeWorkRequestBuilder<SyncWorker>()
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                DEFERRED_SYNC_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                req
            )
        }
    }

    companion object {
        private const val DEFERRED_SYNC_WORK_NAME = "hisab360_auto_sync_pending"
    }
}
