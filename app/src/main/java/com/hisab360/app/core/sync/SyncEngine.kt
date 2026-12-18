package com.hisab360.app.core.sync

import android.util.Log
import com.hisab360.app.core.database.AccountStatus
import com.hisab360.app.core.database.AccountType
import com.hisab360.app.core.database.CaptureSource
import com.hisab360.app.core.database.CardStatus
import com.hisab360.app.core.database.CategoryKind
import com.hisab360.app.core.database.HisabDatabase
import com.hisab360.app.core.database.InterestRateType
import com.hisab360.app.core.database.LoanStatus
import com.hisab360.app.core.database.LoanType
import com.hisab360.app.core.database.PaymentMethod
import com.hisab360.app.core.database.SyncState
import com.hisab360.app.core.database.TransactionType
import com.hisab360.app.core.database.UpiProviderType
import com.hisab360.app.core.database.VerificationStatus
import com.hisab360.app.core.database.entity.AccountEntity
import com.hisab360.app.core.database.entity.AccountPaymentAppEntity
import com.hisab360.app.core.database.entity.AuditEventEntity
import com.hisab360.app.core.database.entity.BudgetEntity
import com.hisab360.app.core.database.entity.CategoryEntity
import com.hisab360.app.core.database.entity.CreditCardEntity
import com.hisab360.app.core.database.entity.LoanEntity
import com.hisab360.app.core.database.entity.PaymentAppEntity
import com.hisab360.app.core.database.entity.SyncOperationEntity
import com.hisab360.app.core.database.entity.TransactionEntity
import com.hisab360.app.core.network.NetworkMonitor
import com.hisab360.app.core.network.SupabaseClient
import com.hisab360.app.core.security.SecurityPreferences
import com.hisab360.app.core.utilities.AppResult
import com.hisab360.app.core.utilities.DateTimeUtils
import com.hisab360.app.core.utilities.UuidProvider
import com.hisab360.app.data.repository.LedgerRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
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

private data class PushBatchOutcome(
    val pushed: Int = 0,
    val firstError: String? = null
)

@Singleton
class SyncEngine @Inject constructor(
    private val db: HisabDatabase,
    private val supabase: SupabaseClient,
    private val networkMonitor: NetworkMonitor,
    private val prefs: SecurityPreferences,
    private val ledgerRepository: LedgerRepository
) {
    private val syncDao = db.syncOperationDao()
    private val json = Json { ignoreUnknownKeys = true }
    private val syncMutex = Mutex()

    private val _status = MutableStateFlow<SyncRunStatus>(SyncRunStatus.Idle)
    val status: StateFlow<SyncRunStatus> = _status.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observePendingCount(): Flow<Int> =
        ledgerRepository.observeActiveUserId().flatMapLatest { syncDao.observePendingCount(it) }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeConflictCount(): Flow<Int> =
        ledgerRepository.observeActiveUserId().flatMapLatest { syncDao.observeConflictCount(it) }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeConflicts(): Flow<List<SyncOperationEntity>> =
        ledgerRepository.observeActiveUserId().flatMapLatest { syncDao.observeConflicts(it) }

    suspend fun syncNow(): SyncRunStatus = syncMutex.withLock {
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
        val authUserId = prefs.getSupabaseUserId().ifBlank { ledgerRepository.activeUserId() }
        val email = prefs.getUserEmail()

        // Migrate any offline LOCAL_DEFAULT_USER_ID records to authenticated Supabase auth.uid()
        if (ledgerRepository.activeUserId() != authUserId) {
            ledgerRepository.attachAuthenticatedUser(authUserId, email)
        }

        val userId = ledgerRepository.activeUserId()
        val now = DateTimeUtils.nowEpochMillis()

        // 1. Ensure parent user record exists on Supabase before syncing child tables
        val localUser = db.userDao().getById(userId)
        val userPayload = buildJsonObject {
            put("id", authUserId)
            put("email", email.ifBlank { localUser?.email.orEmpty() })
            put("display_name", localUser?.displayName ?: prefs.getUserDisplayName().ifBlank { "Personal Profile" })
            put("default_currency", localUser?.defaultCurrency ?: "INR")
            put("date_format", localUser?.dateFormat ?: "dd/MM/yyyy")
            put("timezone", localUser?.timezone ?: "Asia/Kolkata")
            put("created_at", localUser?.createdAt ?: now)
            put("updated_at", localUser?.updatedAt ?: now)
            put("version", localUser?.version ?: 1L)
        }.toString()

        when (val userPush = supabase.upsertRecord("users", userPayload)) {
            is AppResult.Error -> {
                Log.e("HisabSync", "User upsert failed: ${userPush.message}")
                val err = SyncRunStatus.Error("User profile sync failed: ${userPush.message}")
                _status.value = err
                return err
            }
            is AppResult.Success -> Unit
        }

        var pushed = 0
        var conflicts = 0
        var firstError: String? = null
        fun collect(outcome: PushBatchOutcome) {
            pushed += outcome.pushed
            if (firstError == null && outcome.firstError != null) {
                firstError = outcome.firstError
            }
        }

        // 2. Push parent reference & financial entities in strict FK dependency order
        collect(pushAccounts(authUserId))
        collect(pushPaymentApps(authUserId))
        collect(pushCategories(authUserId))
        collect(pushCreditCards(authUserId))
        collect(pushLoans(authUserId))
        collect(pushLedgerAccounts(authUserId))
        collect(pushBudgets(authUserId))

        // Self-heal legacy false-positive FK (23503) conflicts queued by earlier builds
        for (conflictOp in syncDao.getConflictsOnce(userId)) {
            if (isForeignKeyErrorSnapshot(conflictOp.serverSnapshotJson)) {
                syncDao.upsert(
                    conflictOp.copy(
                        isConflict = false,
                        serverSnapshotJson = null,
                        lastError = null,
                        attemptCount = 0,
                        nextRetryAtEpochMillis = 0L,
                        updatedAt = now
                    )
                )
            }
        }

        // 3. Process queued operations (transactions before journal_entries)
        val queue = syncDao.getReadyOperations(userId, now).sortedBy { op ->
            when (op.entityType) {
                "transactions" -> 0
                "journal_entries" -> 1
                "journal_lines" -> 2
                else -> 3
            }
        }

        for (op in queue) {
            val normalizedPayload = ensurePayloadUserIdAndTimestamps(op.payloadJson, authUserId, now)
            val conflictCols = conflictColumnsForTable(op.entityType)
            var result = supabase.upsertRecord(
                table = op.entityType,
                payloadJson = normalizedPayload,
                expectedBaseVersion = if (op.entityType == "journal_entries") null else op.baseVersion,
                onConflictColumns = conflictCols
            )
            if (result is AppResult.Error && result.message.contains("23503")) {
                pushMissingParentDependencies(op.entityType, normalizedPayload, authUserId)
                result = supabase.upsertRecord(
                    table = op.entityType,
                    payloadJson = normalizedPayload,
                    expectedBaseVersion = if (op.entityType == "journal_entries") null else op.baseVersion,
                    onConflictColumns = conflictCols
                )
            }
            when (result) {
                is AppResult.Success -> {
                    syncDao.deleteById(op.id)
                    markLocalSynced(op.entityType, op.entityId)
                    pushed++
                }
                is AppResult.Error -> {
                    Log.e("HisabSync", "Op ${op.entityType}/${op.entityId} failed: ${result.message}")
                    if (result.message.startsWith("CONFLICT:")) {
                        val snapshot = result.message.removePrefix("CONFLICT:")
                        if (isIdenticalPayload(normalizedPayload, snapshot)) {
                            // False positive conflict from retry: mark synced cleanly
                            syncDao.deleteById(op.id)
                            markLocalSynced(op.entityType, op.entityId)
                            pushed++
                        } else {
                            conflicts++
                            syncDao.upsert(
                                op.copy(
                                    isConflict = true,
                                    serverSnapshotJson = snapshot,
                                    lastError = "Server and local versions differ",
                                    updatedAt = DateTimeUtils.nowEpochMillis()
                                )
                            )
                        }
                    } else {
                        if (firstError == null) firstError = "${op.entityType}: ${result.message}"
                        val nextAttempts = op.attemptCount + 1
                        val backoffMs = (1L shl min(nextAttempts, 4)) * 10_000L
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

        // 4. Push any remaining unsynced transactions, journal entries, and journal lines directly
        collect(pushUnsyncedTransactions(authUserId))
        collect(pushUnsyncedJournalEntries(authUserId))
        collect(pushJournalLines(authUserId))

        // 5. Pull remote updates from Supabase (supports fresh install & multi-device sync)
        val since = prefs.getLastSyncTimestamp()
        pullFromSupabase(authUserId, since)

        if (firstError != null) {
            val errStatus = SyncRunStatus.Error("Synced $pushed records, error: $firstError")
            _status.value = errStatus
            return errStatus
        }

        prefs.setLastSyncTimestamp(DateTimeUtils.nowEpochMillis())
        val completed = SyncRunStatus.Completed(pushed, conflicts)
        _status.value = completed
        return completed
    }

    private fun conflictColumnsForTable(table: String): String = when (table) {
        "journal_entries" -> "user_id,idempotency_key"
        "ledger_accounts" -> "user_id,code"
        "categories" -> "user_id,name,kind"
        "account_payment_apps" -> "account_id,payment_app_id"
        "budgets" -> "user_id,year_month"
        "budget_categories" -> "budget_id,category_name"
        else -> "id"
    }

    private fun isIdenticalPayload(localJson: String, serverJson: String): Boolean {
        val localObj = runCatching { json.parseToJsonElement(localJson).jsonObject }.getOrNull() ?: return false
        val serverObj = runCatching { json.parseToJsonElement(serverJson).jsonObject }.getOrNull() ?: return false
        val amountEqual = localObj["amount_paise"] == serverObj["amount_paise"]
        val debitsEqual = localObj["total_debits_paise"] == serverObj["total_debits_paise"]
        val statusEqual = localObj["verification_status"] == serverObj["verification_status"]
        val merchantEqual = localObj["merchant"] == serverObj["merchant"]
        return amountEqual && debitsEqual && statusEqual && merchantEqual
    }

    private suspend fun markLocalSynced(entityType: String, entityId: String) {
        if (entityType == "transactions") {
            db.openHelper.writableDatabase.execSQL(
                "UPDATE transactions SET syncState = 'SYNCED' WHERE id = ?",
                arrayOf<Any>(entityId)
            )
        } else if (entityType == "journal_entries") {
            db.openHelper.writableDatabase.execSQL(
                "UPDATE journal_entries SET syncState = 'SYNCED' WHERE id = ?",
                arrayOf<Any>(entityId)
            )
        }
    }

    private suspend fun pushAccounts(userId: String): PushBatchOutcome {
        var count = 0
        var err: String? = null
        for (acc in db.accountDao().getUnsyncedIncludingDeleted(userId)) {
            val payload = buildJsonObject {
                put("id", acc.id)
                put("user_id", userId)
                put("name", acc.name)
                put("bank_name", acc.bankName)
                put("type", acc.type.name)
                put("masked_number", acc.maskedNumber)
                put("opening_balance_paise", acc.openingBalancePaise)
                put("opening_date_epoch_millis", acc.openingDateEpochMillis)
                put("current_balance_paise", acc.currentBalancePaise)
                put("reconciled_balance_paise", acc.reconciledBalancePaise)
                put("last_reconciled_at", acc.lastReconciledAt)
                put("currency", acc.currency)
                put("status", acc.status.name)
                put("include_in_total_balance", acc.includeInTotalBalance)
                put("timezone", acc.timezone)
                put("created_at", acc.createdAt)
                put("updated_at", acc.updatedAt)
                put("deleted_at", acc.deletedAt)
                put("version", acc.version)
            }.toString()
            when (val res = supabase.upsertRecord("accounts", payload)) {
                is AppResult.Success -> {
                    db.accountDao().upsert(acc.copy(syncState = SyncState.SYNCED))
                    count++
                }
                is AppResult.Error -> if (err == null) err = "accounts: ${res.message}"
            }
        }
        return PushBatchOutcome(count, err)
    }

    private suspend fun pushPaymentApps(userId: String): PushBatchOutcome {
        var count = 0
        var err: String? = null
        for (app in db.paymentAppDao().getAppsUnsyncedIncludingDeleted(userId)) {
            val payload = buildJsonObject {
                put("id", app.id)
                put("user_id", userId)
                put("provider", app.provider.name)
                put("display_name", app.displayName)
                put("upi_handle", app.upiHandle)
                put("is_active", app.isActive)
                put("created_at", app.createdAt)
                put("updated_at", app.updatedAt)
                put("deleted_at", app.deletedAt)
                put("version", app.version)
            }.toString()
            when (val res = supabase.upsertRecord("payment_apps", payload)) {
                is AppResult.Success -> {
                    db.paymentAppDao().upsertApp(app.copy(syncState = SyncState.SYNCED))
                    count++
                }
                is AppResult.Error -> if (err == null) err = "payment_apps: ${res.message}"
            }
        }
        for (link in db.paymentAppDao().getLinksUnsyncedIncludingDeleted(userId)) {
            val payload = buildJsonObject {
                put("id", link.id)
                put("user_id", userId)
                put("account_id", link.accountId)
                put("payment_app_id", link.paymentAppId)
                put("is_default_for_app", link.isDefaultForApp)
                put("created_at", link.createdAt)
                put("updated_at", link.updatedAt)
                put("deleted_at", link.deletedAt)
            }.toString()
            when (val res = supabase.upsertRecord("account_payment_apps", payload, onConflictColumns = "account_id,payment_app_id")) {
                is AppResult.Success -> {
                    db.paymentAppDao().upsertLink(link.copy(syncState = SyncState.SYNCED))
                    count++
                }
                is AppResult.Error -> if (err == null) err = "account_payment_apps: ${res.message}"
            }
        }
        return PushBatchOutcome(count, err)
    }

    private suspend fun pushCategories(userId: String): PushBatchOutcome {
        var count = 0
        var err: String? = null
        for (cat in db.categoryDao().getAllOnce(userId).filter { it.syncState != SyncState.SYNCED }) {
            val payload = buildJsonObject {
                put("id", cat.id)
                put("user_id", userId)
                put("name", cat.name)
                put("kind", cat.kind.name)
                put("icon_key", cat.iconKey)
                put("color_hex", cat.colorHex)
                put("is_default", cat.isDefault)
                put("created_at", cat.createdAt)
                put("updated_at", cat.updatedAt)
                put("deleted_at", cat.deletedAt)
                put("version", cat.version)
            }.toString()
            when (val res = supabase.upsertRecord("categories", payload, onConflictColumns = "user_id,name,kind")) {
                is AppResult.Success -> {
                    db.categoryDao().upsert(cat.copy(syncState = SyncState.SYNCED))
                    count++
                }
                is AppResult.Error -> if (err == null) err = "categories: ${res.message}"
            }
        }
        return PushBatchOutcome(count, err)
    }

    private suspend fun pushCreditCards(userId: String): PushBatchOutcome {
        var count = 0
        var err: String? = null
        for (card in db.creditCardDao().getCardsUnsyncedIncludingDeleted(userId)) {
            val payload = buildJsonObject {
                put("id", card.id)
                put("user_id", userId)
                put("bank_name", card.bankName)
                put("nickname", card.nickname)
                put("masked_number", card.maskedNumber)
                put("credit_limit_paise", card.creditLimitPaise)
                put("outstanding_paise", card.outstandingPaise)
                put("unbilled_paise", card.unbilledPaise)
                put("billing_cycle_day", card.billingCycleDay)
                put("due_day_of_month", card.dueDayOfMonth)
                put("status", card.status.name)
                put("created_at", card.createdAt)
                put("updated_at", card.updatedAt)
                put("deleted_at", card.deletedAt)
                put("version", card.version)
            }.toString()
            when (val res = supabase.upsertRecord("credit_cards", payload)) {
                is AppResult.Success -> {
                    db.creditCardDao().upsertCard(card.copy(syncState = SyncState.SYNCED))
                    count++
                }
                is AppResult.Error -> if (err == null) err = "credit_cards: ${res.message}"
            }
        }
        return PushBatchOutcome(count, err)
    }

    private suspend fun pushLoans(userId: String): PushBatchOutcome {
        var count = 0
        var err: String? = null
        for (loan in db.loanDao().getLoansUnsyncedIncludingDeleted(userId)) {
            val payload = buildJsonObject {
                put("id", loan.id)
                put("user_id", userId)
                put("name", loan.name)
                put("lender_name", loan.lenderName)
                put("reference_number", loan.referenceNumber)
                put("loan_type", loan.loanType.name)
                put("linked_bank_account_id", loan.linkedBankAccountId)
                put("original_principal_paise", loan.originalPrincipalPaise)
                put("outstanding_principal_paise", loan.outstandingPrincipalPaise)
                put("interest_rate_bps", loan.interestRateBps)
                put("rate_type", loan.rateType.name)
                put("start_date_epoch_millis", loan.startDateEpochMillis)
                put("tenure_months", loan.tenureMonths)
                put("emi_amount_paise", loan.emiAmountPaise)
                put("due_day_of_month", loan.dueDayOfMonth)
                put("status", loan.status.name)
                put("processing_fee_paise", loan.processingFeePaise)
                put("created_at", loan.createdAt)
                put("updated_at", loan.updatedAt)
                put("deleted_at", loan.deletedAt)
                put("version", loan.version)
            }.toString()
            when (val res = supabase.upsertRecord("loans", payload)) {
                is AppResult.Success -> {
                    db.loanDao().upsertLoan(loan.copy(syncState = SyncState.SYNCED))
                    count++
                }
                is AppResult.Error -> if (err == null) err = "loans: ${res.message}"
            }
        }
        return PushBatchOutcome(count, err)
    }

    private suspend fun pushLedgerAccounts(userId: String): PushBatchOutcome {
        var count = 0
        var err: String? = null
        for (la in db.ledgerDao().getAllLedgerAccountsUnsynced(userId)) {
            val payload = buildJsonObject {
                put("id", la.id)
                put("user_id", userId)
                put("code", la.code)
                put("name", la.name)
                put("type", la.type.name)
                put("linked_entity_id", la.linkedEntityId)
                put("linked_entity_kind", la.linkedEntityKind)
                put("created_at", la.createdAt)
                put("updated_at", la.updatedAt)
                put("deleted_at", la.deletedAt)
            }.toString()
            when (val res = supabase.upsertRecord("ledger_accounts", payload, onConflictColumns = "user_id,code")) {
                is AppResult.Success -> {
                    db.openHelper.writableDatabase.execSQL(
                        "UPDATE ledger_accounts SET syncState = 'SYNCED' WHERE id = ?",
                        arrayOf<Any>(la.id)
                    )
                    count++
                }
                is AppResult.Error -> if (err == null) err = "ledger_accounts: ${res.message}"
            }
        }
        return PushBatchOutcome(count, err)
    }

    private suspend fun pushBudgets(userId: String): PushBatchOutcome {
        var count = 0
        var err: String? = null
        val budgetDao = db.budgetDao()
        val budgets = db.openHelper.readableDatabase.query(
            "SELECT id, yearMonth, overallLimitPaise, alertThresholdPercent, isRecurring, createdAt, updatedAt, deletedAt, version FROM budgets WHERE userId = ? AND syncState != 'SYNCED'",
            arrayOf(userId)
        )
        budgets.use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0)
                val payload = buildJsonObject {
                    put("id", id)
                    put("user_id", userId)
                    put("year_month", c.getString(1))
                    put("overall_limit_paise", c.getLong(2))
                    put("alert_threshold_percent", c.getInt(3))
                    put("is_recurring", c.getInt(4) != 0)
                    put("created_at", c.getLong(5))
                    put("updated_at", c.getLong(6))
                    put("deleted_at", if (c.isNull(7)) null else c.getLong(7))
                    put("version", c.getLong(8))
                }.toString()
                when (val res = supabase.upsertRecord("budgets", payload, onConflictColumns = "user_id,year_month")) {
                    is AppResult.Success -> {
                        db.openHelper.writableDatabase.execSQL(
                            "UPDATE budgets SET syncState = 'SYNCED' WHERE id = ?",
                            arrayOf<Any>(id)
                        )
                        count++
                        for (cat in budgetDao.getBudgetCategoriesOnce(id)) {
                            val catPayload = buildJsonObject {
                                put("id", cat.id)
                                put("user_id", userId)
                                put("budget_id", cat.budgetId)
                                put("category_id", cat.categoryId)
                                put("category_name", cat.categoryName)
                                put("limit_paise", cat.limitPaise)
                                put("alert_threshold_percent", cat.alertThresholdPercent)
                                put("created_at", cat.createdAt)
                                put("updated_at", cat.updatedAt)
                            }.toString()
                            supabase.upsertRecord("budget_categories", catPayload, onConflictColumns = "budget_id,category_name")
                        }
                    }
                    is AppResult.Error -> if (err == null) err = "budgets: ${res.message}"
                }
            }
        }
        return PushBatchOutcome(count, err)
    }

    private suspend fun pushUnsyncedTransactions(userId: String): PushBatchOutcome {
        var count = 0
        var err: String? = null
        for (txn in db.transactionDao().getUnsyncedIncludingDeleted(userId)) {
            val payload = buildJsonObject {
                put("id", txn.id)
                put("user_id", userId)
                put("source_account_id", txn.sourceAccountId)
                put("destination_account_id", txn.destinationAccountId)
                put("credit_card_id", txn.creditCardId)
                put("loan_id", txn.loanId)
                put("amount_paise", txn.amountPaise)
                put("type", txn.type.name)
                put("category_name", txn.categoryName)
                put("merchant", txn.merchant)
                put("description", txn.description)
                put("effective_at", txn.effectiveAt)
                put("effective_timezone", txn.effectiveTimezone)
                put("payment_method", txn.paymentMethod.name)
                put("upi_app_id", txn.upiAppId)
                put("reference_number", txn.referenceNumber)
                put("capture_source", txn.captureSource.name)
                put("verification_status", txn.verificationStatus.name)
                put("reversed_transaction_id", txn.reversedTransactionId)
                put("is_recurring_instance", txn.isRecurringInstance)
                put("created_at", txn.createdAt)
                put("updated_at", txn.updatedAt)
                put("deleted_at", txn.deletedAt)
                put("version", txn.version)
            }.toString()
            when (val res = supabase.upsertRecord("transactions", payload)) {
                is AppResult.Success -> {
                    db.transactionDao().upsert(txn.copy(syncState = SyncState.SYNCED))
                    count++
                }
                is AppResult.Error -> if (err == null) err = "transactions: ${res.message}"
            }
        }
        return PushBatchOutcome(count, err)
    }

    private suspend fun pushUnsyncedJournalEntries(userId: String): PushBatchOutcome {
        var count = 0
        var err: String? = null
        val cursor = db.openHelper.readableDatabase.query(
            "SELECT id, transactionId, idempotencyKey, entryDate, timezone, description, isReversal, reversesEntryId, totalDebitsPaise, totalCreditsPaise, createdAt, updatedAt, deletedAt FROM journal_entries WHERE userId = ? AND syncState != 'SYNCED'",
            arrayOf(userId)
        )
        cursor.use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0)
                val payload = buildJsonObject {
                    put("id", id)
                    put("user_id", userId)
                    put("transaction_id", if (c.isNull(1)) null else c.getString(1))
                    put("idempotency_key", c.getString(2))
                    put("entry_date", c.getLong(3))
                    put("timezone", c.getString(4))
                    put("description", c.getString(5))
                    put("is_reversal", c.getInt(6) != 0)
                    put("reverses_entry_id", if (c.isNull(7)) null else c.getString(7))
                    put("total_debits_paise", c.getLong(8))
                    put("total_credits_paise", c.getLong(9))
                    put("created_at", c.getLong(10))
                    put("updated_at", c.getLong(11))
                    put("deleted_at", if (c.isNull(12)) null else c.getLong(12))
                }.toString()
                when (val res = supabase.upsertRecord("journal_entries", payload, onConflictColumns = "user_id,idempotency_key")) {
                    is AppResult.Success -> {
                        db.openHelper.writableDatabase.execSQL(
                            "UPDATE journal_entries SET syncState = 'SYNCED' WHERE id = ?",
                            arrayOf<Any>(id)
                        )
                        count++
                    }
                    is AppResult.Error -> if (err == null) err = "journal_entries: ${res.message}"
                }
            }
        }
        return PushBatchOutcome(count, err)
    }

    private suspend fun pushJournalLines(userId: String): PushBatchOutcome {
        var count = 0
        var err: String? = null
        for (line in db.ledgerDao().getAllLinesUnsyncedIncludingDeleted(userId)) {
            val payload = buildJsonObject {
                put("id", line.id)
                put("user_id", userId)
                put("journal_entry_id", line.journalEntryId)
                put("ledger_account_id", line.ledgerAccountId)
                put("debit_paise", line.debitPaise)
                put("credit_paise", line.creditPaise)
                put("line_order", line.lineOrder)
                put("memo", line.memo)
                put("created_at", line.createdAt)
                put("updated_at", line.updatedAt)
                put("deleted_at", line.deletedAt)
            }.toString()
            when (val res = supabase.upsertRecord("journal_lines", payload)) {
                is AppResult.Success -> {
                    db.openHelper.writableDatabase.execSQL(
                        "UPDATE journal_lines SET syncState = 'SYNCED' WHERE id = ?",
                        arrayOf<Any>(line.id)
                    )
                    count++
                }
                is AppResult.Error -> if (err == null) err = "journal_lines: ${res.message}"
            }
        }
        return PushBatchOutcome(count, err)
    }

    private suspend fun pullFromSupabase(userId: String, sinceMillis: Long) {
        (supabase.fetchUpdatedSince("accounts", sinceMillis) as? AppResult.Success)?.data?.forEach { elem ->
            val o = elem.jsonObject
            val id = o["id"]?.jsonPrimitive?.contentOrNull ?: return@forEach
            val existing = db.accountDao().getByIdIncludingDeleted(id)
            if (existing != null && existing.syncState == SyncState.PENDING) return@forEach
            applyServerEntitySnapshot("accounts", o, userId)
        }

        (supabase.fetchUpdatedSince("payment_apps", sinceMillis) as? AppResult.Success)?.data?.forEach { elem ->
            applyServerEntitySnapshot("payment_apps", elem.jsonObject, userId)
        }

        (supabase.fetchUpdatedSince("account_payment_apps", sinceMillis) as? AppResult.Success)?.data?.forEach { elem ->
            runCatching { applyServerEntitySnapshot("account_payment_apps", elem.jsonObject, userId) }
        }

        (supabase.fetchUpdatedSince("categories", sinceMillis) as? AppResult.Success)?.data?.forEach { elem ->
            runCatching { applyServerEntitySnapshot("categories", elem.jsonObject, userId) }
        }

        (supabase.fetchUpdatedSince("credit_cards", sinceMillis) as? AppResult.Success)?.data?.forEach { elem ->
            val o = elem.jsonObject
            val id = o["id"]?.jsonPrimitive?.contentOrNull ?: return@forEach
            val existing = db.creditCardDao().getCardByIdIncludingDeleted(id)
            if (existing != null && existing.syncState == SyncState.PENDING) return@forEach
            applyServerEntitySnapshot("credit_cards", o, userId)
        }

        (supabase.fetchUpdatedSince("loans", sinceMillis) as? AppResult.Success)?.data?.forEach { elem ->
            val o = elem.jsonObject
            val id = o["id"]?.jsonPrimitive?.contentOrNull ?: return@forEach
            val existing = db.loanDao().getLoanByIdIncludingDeleted(id)
            if (existing != null && existing.syncState == SyncState.PENDING) return@forEach
            applyServerEntitySnapshot("loans", o, userId)
        }

        (supabase.fetchUpdatedSince("budgets", sinceMillis) as? AppResult.Success)?.data?.forEach { elem ->
            applyServerEntitySnapshot("budgets", elem.jsonObject, userId)
        }

        (supabase.fetchUpdatedSince("transactions", sinceMillis) as? AppResult.Success)?.data?.forEach { elem ->
            val o = elem.jsonObject
            val id = o["id"]?.jsonPrimitive?.contentOrNull ?: return@forEach
            val existing = db.transactionDao().getByIdIncludingDeleted(id)
            if (existing != null && existing.syncState == SyncState.PENDING) return@forEach
            applyServerEntitySnapshot("transactions", o, userId)
        }
    }

    private suspend fun applyServerEntitySnapshot(
        table: String,
        o: JsonObject,
        userId: String
    ) {
        val id = o["id"]?.jsonPrimitive?.contentOrNull ?: return
        when (table) {
            "accounts" -> db.accountDao().upsert(
                AccountEntity(
                    id = id,
                    userId = userId,
                    name = o["name"]?.jsonPrimitive?.contentOrNull ?: "Account",
                    bankName = o["bank_name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    type = runCatching { AccountType.valueOf(o["type"]?.jsonPrimitive?.contentOrNull ?: "SAVINGS") }.getOrDefault(AccountType.SAVINGS),
                    maskedNumber = o["masked_number"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    openingBalancePaise = o["opening_balance_paise"]?.jsonPrimitive?.longOrNull ?: 0L,
                    openingDateEpochMillis = o["opening_date_epoch_millis"]?.jsonPrimitive?.longOrNull ?: 0L,
                    currentBalancePaise = o["current_balance_paise"]?.jsonPrimitive?.longOrNull ?: 0L,
                    reconciledBalancePaise = o["reconciled_balance_paise"]?.jsonPrimitive?.longOrNull ?: 0L,
                    lastReconciledAt = o["last_reconciled_at"]?.jsonPrimitive?.longOrNull,
                    currency = o["currency"]?.jsonPrimitive?.contentOrNull ?: "INR",
                    status = runCatching { AccountStatus.valueOf(o["status"]?.jsonPrimitive?.contentOrNull ?: "ACTIVE") }.getOrDefault(AccountStatus.ACTIVE),
                    includeInTotalBalance = o["include_in_total_balance"]?.jsonPrimitive?.booleanOrNull ?: true,
                    timezone = o["timezone"]?.jsonPrimitive?.contentOrNull ?: "Asia/Kolkata",
                    createdAt = o["created_at"]?.jsonPrimitive?.longOrNull ?: 0L,
                    updatedAt = o["updated_at"]?.jsonPrimitive?.longOrNull ?: 0L,
                    deletedAt = o["deleted_at"]?.jsonPrimitive?.longOrNull,
                    syncState = SyncState.SYNCED,
                    version = o["version"]?.jsonPrimitive?.longOrNull ?: 1L
                )
            )
            "payment_apps" -> db.paymentAppDao().upsertApp(
                PaymentAppEntity(
                    id = id,
                    userId = userId,
                    provider = runCatching { UpiProviderType.valueOf(o["provider"]?.jsonPrimitive?.contentOrNull ?: "OTHER") }.getOrDefault(UpiProviderType.OTHER),
                    displayName = o["display_name"]?.jsonPrimitive?.contentOrNull ?: "UPI",
                    upiHandle = o["upi_handle"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    isActive = o["is_active"]?.jsonPrimitive?.booleanOrNull ?: true,
                    createdAt = o["created_at"]?.jsonPrimitive?.longOrNull ?: 0L,
                    updatedAt = o["updated_at"]?.jsonPrimitive?.longOrNull ?: 0L,
                    deletedAt = o["deleted_at"]?.jsonPrimitive?.longOrNull,
                    syncState = SyncState.SYNCED,
                    version = o["version"]?.jsonPrimitive?.longOrNull ?: 1L
                )
            )
            "account_payment_apps" -> {
                val accId = o["account_id"]?.jsonPrimitive?.contentOrNull ?: return
                val appId = o["payment_app_id"]?.jsonPrimitive?.contentOrNull ?: return
                db.paymentAppDao().upsertLink(
                    AccountPaymentAppEntity(
                        id = id,
                        userId = userId,
                        accountId = accId,
                        paymentAppId = appId,
                        isDefaultForApp = o["is_default_for_app"]?.jsonPrimitive?.booleanOrNull ?: false,
                        createdAt = o["created_at"]?.jsonPrimitive?.longOrNull ?: 0L,
                        updatedAt = o["updated_at"]?.jsonPrimitive?.longOrNull ?: 0L,
                        deletedAt = o["deleted_at"]?.jsonPrimitive?.longOrNull,
                        syncState = SyncState.SYNCED
                    )
                )
            }
            "categories" -> {
                val name = o["name"]?.jsonPrimitive?.contentOrNull ?: return
                db.categoryDao().upsert(
                    CategoryEntity(
                        id = id,
                        userId = userId,
                        name = name,
                        kind = runCatching { CategoryKind.valueOf(o["kind"]?.jsonPrimitive?.contentOrNull ?: "EXPENSE") }.getOrDefault(CategoryKind.EXPENSE),
                        iconKey = o["icon_key"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                        colorHex = o["color_hex"]?.jsonPrimitive?.longOrNull ?: 0xFF64748BL,
                        isDefault = o["is_default"]?.jsonPrimitive?.booleanOrNull ?: false,
                        createdAt = o["created_at"]?.jsonPrimitive?.longOrNull ?: 0L,
                        updatedAt = o["updated_at"]?.jsonPrimitive?.longOrNull ?: 0L,
                        deletedAt = o["deleted_at"]?.jsonPrimitive?.longOrNull,
                        syncState = SyncState.SYNCED,
                        version = o["version"]?.jsonPrimitive?.longOrNull ?: 1L
                    )
                )
            }
            "credit_cards" -> db.creditCardDao().upsertCard(
                CreditCardEntity(
                    id = id,
                    userId = userId,
                    bankName = o["bank_name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    nickname = o["nickname"]?.jsonPrimitive?.contentOrNull ?: "Card",
                    maskedNumber = o["masked_number"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    creditLimitPaise = o["credit_limit_paise"]?.jsonPrimitive?.longOrNull ?: 0L,
                    outstandingPaise = o["outstanding_paise"]?.jsonPrimitive?.longOrNull ?: 0L,
                    unbilledPaise = o["unbilled_paise"]?.jsonPrimitive?.longOrNull ?: 0L,
                    billingCycleDay = o["billing_cycle_day"]?.jsonPrimitive?.intOrNull ?: 20,
                    dueDayOfMonth = o["due_day_of_month"]?.jsonPrimitive?.intOrNull ?: 5,
                    status = runCatching { CardStatus.valueOf(o["status"]?.jsonPrimitive?.contentOrNull ?: "ACTIVE") }.getOrDefault(CardStatus.ACTIVE),
                    createdAt = o["created_at"]?.jsonPrimitive?.longOrNull ?: 0L,
                    updatedAt = o["updated_at"]?.jsonPrimitive?.longOrNull ?: 0L,
                    deletedAt = o["deleted_at"]?.jsonPrimitive?.longOrNull,
                    syncState = SyncState.SYNCED,
                    version = o["version"]?.jsonPrimitive?.longOrNull ?: 1L
                )
            )
            "loans" -> db.loanDao().upsertLoan(
                LoanEntity(
                    id = id,
                    userId = userId,
                    name = o["name"]?.jsonPrimitive?.contentOrNull ?: "Loan",
                    lenderName = o["lender_name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    referenceNumber = o["reference_number"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    loanType = runCatching { LoanType.valueOf(o["loan_type"]?.jsonPrimitive?.contentOrNull ?: "OTHER") }.getOrDefault(LoanType.OTHER),
                    linkedBankAccountId = o["linked_bank_account_id"]?.jsonPrimitive?.contentOrNull,
                    originalPrincipalPaise = o["original_principal_paise"]?.jsonPrimitive?.longOrNull ?: 0L,
                    outstandingPrincipalPaise = o["outstanding_principal_paise"]?.jsonPrimitive?.longOrNull ?: 0L,
                    interestRateBps = o["interest_rate_bps"]?.jsonPrimitive?.intOrNull ?: 0,
                    rateType = runCatching { InterestRateType.valueOf(o["rate_type"]?.jsonPrimitive?.contentOrNull ?: "REDUCING_BALANCE") }.getOrDefault(InterestRateType.REDUCING_BALANCE),
                    startDateEpochMillis = o["start_date_epoch_millis"]?.jsonPrimitive?.longOrNull ?: 0L,
                    tenureMonths = o["tenure_months"]?.jsonPrimitive?.intOrNull ?: 12,
                    emiAmountPaise = o["emi_amount_paise"]?.jsonPrimitive?.longOrNull ?: 0L,
                    dueDayOfMonth = o["due_day_of_month"]?.jsonPrimitive?.intOrNull ?: 5,
                    status = runCatching { LoanStatus.valueOf(o["status"]?.jsonPrimitive?.contentOrNull ?: "ACTIVE") }.getOrDefault(LoanStatus.ACTIVE),
                    processingFeePaise = o["processing_fee_paise"]?.jsonPrimitive?.longOrNull ?: 0L,
                    createdAt = o["created_at"]?.jsonPrimitive?.longOrNull ?: 0L,
                    updatedAt = o["updated_at"]?.jsonPrimitive?.longOrNull ?: 0L,
                    deletedAt = o["deleted_at"]?.jsonPrimitive?.longOrNull,
                    syncState = SyncState.SYNCED,
                    version = o["version"]?.jsonPrimitive?.longOrNull ?: 1L
                )
            )
            "budgets" -> {
                val ym = o["year_month"]?.jsonPrimitive?.contentOrNull ?: return
                db.budgetDao().upsertBudget(
                    BudgetEntity(
                        id = id,
                        userId = userId,
                        yearMonth = ym,
                        overallLimitPaise = o["overall_limit_paise"]?.jsonPrimitive?.longOrNull ?: 0L,
                        alertThresholdPercent = o["alert_threshold_percent"]?.jsonPrimitive?.intOrNull ?: 80,
                        isRecurring = o["is_recurring"]?.jsonPrimitive?.booleanOrNull ?: true,
                        createdAt = o["created_at"]?.jsonPrimitive?.longOrNull ?: 0L,
                        updatedAt = o["updated_at"]?.jsonPrimitive?.longOrNull ?: 0L,
                        deletedAt = o["deleted_at"]?.jsonPrimitive?.longOrNull,
                        syncState = SyncState.SYNCED,
                        version = o["version"]?.jsonPrimitive?.longOrNull ?: 1L
                    )
                )
            }
            "transactions" -> db.transactionDao().upsert(transactionFromJson(o, userId, SyncState.SYNCED))
        }
    }

    private fun transactionFromJson(
        o: JsonObject,
        userId: String,
        syncState: SyncState
    ): TransactionEntity {
        val id = o["id"]?.jsonPrimitive?.contentOrNull ?: UuidProvider.newUuid()
        return TransactionEntity(
            id = id,
            userId = userId,
            sourceAccountId = o["source_account_id"]?.jsonPrimitive?.contentOrNull,
            destinationAccountId = o["destination_account_id"]?.jsonPrimitive?.contentOrNull,
            creditCardId = o["credit_card_id"]?.jsonPrimitive?.contentOrNull,
            loanId = o["loan_id"]?.jsonPrimitive?.contentOrNull,
            amountPaise = o["amount_paise"]?.jsonPrimitive?.longOrNull ?: 0L,
            type = runCatching { TransactionType.valueOf(o["type"]?.jsonPrimitive?.contentOrNull ?: "EXPENSE") }.getOrDefault(TransactionType.EXPENSE),
            categoryId = o["category_id"]?.jsonPrimitive?.contentOrNull,
            categoryName = o["category_name"]?.jsonPrimitive?.contentOrNull ?: "Other",
            merchant = o["merchant"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            description = o["description"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            effectiveAt = o["effective_at"]?.jsonPrimitive?.longOrNull ?: 0L,
            effectiveTimezone = o["effective_timezone"]?.jsonPrimitive?.contentOrNull ?: "Asia/Kolkata",
            paymentMethod = runCatching { PaymentMethod.valueOf(o["payment_method"]?.jsonPrimitive?.contentOrNull ?: "BANK_TRANSFER") }.getOrDefault(PaymentMethod.BANK_TRANSFER),
            upiAppId = o["upi_app_id"]?.jsonPrimitive?.contentOrNull,
            referenceNumber = o["reference_number"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            captureSource = runCatching { CaptureSource.valueOf(o["capture_source"]?.jsonPrimitive?.contentOrNull ?: "MANUAL") }.getOrDefault(CaptureSource.MANUAL),
            verificationStatus = runCatching { VerificationStatus.valueOf(o["verification_status"]?.jsonPrimitive?.contentOrNull ?: "VERIFIED") }.getOrDefault(VerificationStatus.VERIFIED),
            reversedTransactionId = o["reversed_transaction_id"]?.jsonPrimitive?.contentOrNull,
            isRecurringInstance = o["is_recurring_instance"]?.jsonPrimitive?.booleanOrNull ?: false,
            createdAt = o["created_at"]?.jsonPrimitive?.longOrNull ?: 0L,
            updatedAt = o["updated_at"]?.jsonPrimitive?.longOrNull ?: 0L,
            deletedAt = o["deleted_at"]?.jsonPrimitive?.longOrNull,
            syncState = syncState,
            version = o["version"]?.jsonPrimitive?.longOrNull ?: 1L
        )
    }

    private fun ensurePayloadUserIdAndTimestamps(
        payloadJson: String,
        authUserId: String,
        fallbackNow: Long
    ): String {
        val obj = runCatching { json.parseToJsonElement(payloadJson).jsonObject }.getOrNull() ?: return payloadJson
        val map = obj.toMutableMap()
        map["user_id"] = JsonPrimitive(authUserId)
        val updatedAt = map["updated_at"] ?: JsonPrimitive(fallbackNow)
        map["updated_at"] = updatedAt
        if (!map.containsKey("created_at")) {
            map["created_at"] = updatedAt
        }
        map.remove("device_id")
        return JsonObject(map).toString()
    }

    suspend fun resolveConflictKeepLocal(operation: SyncOperationEntity): AppResult<Unit> = syncMutex.withLock {
        if (!supabase.isConfigured() || !supabase.hasActiveSession()) {
            return@withLock AppResult.Error("Sign in to resolve cloud sync conflicts.")
        }
        val now = DateTimeUtils.nowEpochMillis()
        val authUserId = prefs.getSupabaseUserId().ifBlank { ledgerRepository.activeUserId() }

        // Preserve recoverable copy of server snapshot in audit_events before overwriting
        db.auditDao().insert(
            AuditEventEntity(
                id = UuidProvider.newUuid(),
                userId = authUserId,
                entityType = operation.entityType,
                entityId = operation.entityId,
                action = "CONFLICT_RESOLVED_KEEP_LOCAL",
                summary = "Backup server snapshot before keep-local: ${operation.serverSnapshotJson.orEmpty().take(300)}",
                deviceId = prefs.getDeviceId(),
                createdAt = now
            )
        )

        val normalizedPayload = ensurePayloadUserIdAndTimestamps(operation.payloadJson, authUserId, now)
        val conflictCols = conflictColumnsForTable(operation.entityType)
        var result = supabase.upsertRecord(
            table = operation.entityType,
            payloadJson = normalizedPayload,
            expectedBaseVersion = null,
            onConflictColumns = conflictCols
        )
        if (result is AppResult.Error && result.message.contains("23503")) {
            pushMissingParentDependencies(operation.entityType, normalizedPayload, authUserId)
            result = supabase.upsertRecord(
                table = operation.entityType,
                payloadJson = normalizedPayload,
                expectedBaseVersion = null,
                onConflictColumns = conflictCols
            )
        }
        if (result is AppResult.Success) {
            syncDao.deleteById(operation.id)
            markLocalSynced(operation.entityType, operation.entityId)
            // Keep dependent journal entries consistent if resolving a transaction
            if (operation.entityType == "transactions") {
                pushUnsyncedJournalEntries(authUserId)
                pushJournalLines(authUserId)
            }
            AppResult.Success(Unit)
        } else {
            val err = result as AppResult.Error
            AppResult.Error(err.message)
        }
    }

    suspend fun resolveConflictAcceptServer(operation: SyncOperationEntity): AppResult<Unit> = syncMutex.withLock {
        val now = DateTimeUtils.nowEpochMillis()
        val authUserId = prefs.getSupabaseUserId().ifBlank { ledgerRepository.activeUserId() }

        // Preserve recoverable copy of local payload in audit_events before accepting server state
        db.auditDao().insert(
            AuditEventEntity(
                id = UuidProvider.newUuid(),
                userId = authUserId,
                entityType = operation.entityType,
                entityId = operation.entityId,
                action = "CONFLICT_RESOLVED_ACCEPT_SERVER",
                summary = "Backup local payload before accept-server: ${operation.payloadJson.take(300)}",
                deviceId = prefs.getDeviceId(),
                createdAt = now
            )
        )

        val serverObj = operation.serverSnapshotJson?.let { raw ->
            runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
        }

        if (serverObj != null) {
            if (operation.entityType == "journal_entries") {
                markLocalSynced(operation.entityType, operation.entityId)
            } else {
                applyServerEntitySnapshot(operation.entityType, serverObj, authUserId)
            }
        } else {
            markLocalSynced(operation.entityType, operation.entityId)
        }
        syncDao.deleteById(operation.id)
        AppResult.Success(Unit)
    }

    private fun isForeignKeyErrorSnapshot(raw: String?): Boolean {
        if (raw.isNullOrBlank()) return false
        return raw.contains("\"23503\"") ||
            (raw.contains("Key is not present in table") && !raw.contains("\"amount_paise\"") && !raw.contains("\"id\""))
    }

    private suspend fun pushMissingParentDependencies(
        entityType: String,
        payloadJson: String,
        authUserId: String
    ) {
        val obj = runCatching { json.parseToJsonElement(payloadJson).jsonObject }.getOrNull() ?: return
        when (entityType) {
            "transactions" -> {
                val accIds = listOfNotNull(
                    obj["source_account_id"]?.jsonPrimitive?.contentOrNull,
                    obj["destination_account_id"]?.jsonPrimitive?.contentOrNull
                ).toSet()
                for (acc in db.accountDao().getAllOnce(authUserId).filter { it.id in accIds }) {
                    val p = buildJsonObject {
                        put("id", acc.id)
                        put("user_id", authUserId)
                        put("name", acc.name)
                        put("bank_name", acc.bankName)
                        put("type", acc.type.name)
                        put("masked_number", acc.maskedNumber)
                        put("opening_balance_paise", acc.openingBalancePaise)
                        put("opening_date_epoch_millis", acc.openingDateEpochMillis)
                        put("current_balance_paise", acc.currentBalancePaise)
                        put("reconciled_balance_paise", acc.reconciledBalancePaise)
                        put("last_reconciled_at", acc.lastReconciledAt)
                        put("currency", acc.currency)
                        put("status", acc.status.name)
                        put("include_in_total_balance", acc.includeInTotalBalance)
                        put("timezone", acc.timezone)
                        put("created_at", acc.createdAt)
                        put("updated_at", acc.updatedAt)
                        put("deleted_at", acc.deletedAt)
                        put("version", acc.version)
                    }.toString()
                    supabase.upsertRecord("accounts", p)
                }
                val appId = obj["upi_app_id"]?.jsonPrimitive?.contentOrNull
                if (appId != null) {
                    db.paymentAppDao().getAppsOnce(authUserId).firstOrNull { it.id == appId }?.let { app ->
                        val p = buildJsonObject {
                            put("id", app.id)
                            put("user_id", authUserId)
                            put("provider", app.provider.name)
                            put("display_name", app.displayName)
                            put("upi_handle", app.upiHandle)
                            put("is_active", app.isActive)
                            put("created_at", app.createdAt)
                            put("updated_at", app.updatedAt)
                            put("deleted_at", app.deletedAt)
                            put("version", app.version)
                        }.toString()
                        supabase.upsertRecord("payment_apps", p)
                    }
                }
                val catId = obj["category_id"]?.jsonPrimitive?.contentOrNull
                if (catId != null) {
                    db.categoryDao().getAllOnce(authUserId).firstOrNull { it.id == catId }?.let { cat ->
                        val p = buildJsonObject {
                            put("id", cat.id)
                            put("user_id", authUserId)
                            put("name", cat.name)
                            put("kind", cat.kind.name)
                            put("icon_key", cat.iconKey)
                            put("color_hex", cat.colorHex)
                            put("is_default", cat.isDefault)
                            put("created_at", cat.createdAt)
                            put("updated_at", cat.updatedAt)
                            put("deleted_at", cat.deletedAt)
                            put("version", cat.version)
                        }.toString()
                        supabase.upsertRecord("categories", p, onConflictColumns = "user_id,name,kind")
                    }
                }
            }
            "journal_entries" -> {
                val txnId = obj["transaction_id"]?.jsonPrimitive?.contentOrNull ?: return
                val txn = db.transactionDao().getByIdIncludingDeleted(txnId) ?: return
                val txnPayload = buildJsonObject {
                    put("id", txn.id)
                    put("user_id", authUserId)
                    put("source_account_id", txn.sourceAccountId)
                    put("destination_account_id", txn.destinationAccountId)
                    put("credit_card_id", txn.creditCardId)
                    put("loan_id", txn.loanId)
                    put("amount_paise", txn.amountPaise)
                    put("type", txn.type.name)
                    put("category_name", txn.categoryName)
                    put("merchant", txn.merchant)
                    put("description", txn.description)
                    put("effective_at", txn.effectiveAt)
                    put("effective_timezone", txn.effectiveTimezone)
                    put("payment_method", txn.paymentMethod.name)
                    put("upi_app_id", txn.upiAppId)
                    put("reference_number", txn.referenceNumber)
                    put("capture_source", txn.captureSource.name)
                    put("verification_status", txn.verificationStatus.name)
                    put("reversed_transaction_id", txn.reversedTransactionId)
                    put("is_recurring_instance", txn.isRecurringInstance)
                    put("created_at", txn.createdAt)
                    put("updated_at", txn.updatedAt)
                    put("deleted_at", txn.deletedAt)
                    put("version", txn.version)
                }.toString()
                pushMissingParentDependencies("transactions", txnPayload, authUserId)
                supabase.upsertRecord("transactions", txnPayload)
            }
        }
    }
}
