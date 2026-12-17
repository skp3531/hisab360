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
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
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
        val authUserId = prefs.getSupabaseUserId().ifBlank { ledgerRepository.activeUserId() }
        val userId = ledgerRepository.activeUserId()
        val now = DateTimeUtils.nowEpochMillis()

        // 1. Ensure parent user record exists on Supabase before syncing child tables
        val localUser = db.userDao().getById(userId)
        val userPayload = buildJsonObject {
            put("id", authUserId)
            put("email", prefs.getUserEmail().ifBlank { localUser?.email.orEmpty() })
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
                val err = SyncRunStatus.Error("Failed to sync user profile: ${userPush.message}")
                _status.value = err
                return err
            }
            is AppResult.Success -> Unit
        }

        var pushed = 0
        var conflicts = 0

        // 2. Push parent reference & financial entities in FK-safe order
        pushed += pushAccounts(authUserId)
        pushed += pushPaymentApps(authUserId)
        pushed += pushCategories(authUserId)
        pushed += pushCreditCards(authUserId)
        pushed += pushLoans(authUserId)
        pushed += pushLedgerAccounts(authUserId)
        pushed += pushBudgets(authUserId)

        // 3. Process queued operations (transactions, journal_entries, etc.) with transactions before journals
        val queue = syncDao.getReadyOperations(userId, now).sortedBy { op ->
            when (op.entityType) {
                "transactions" -> 0
                "journal_entries" -> 1
                "journal_lines" -> 2
                else -> 3
            }
        }

        for (op in queue) {
            val normalizedPayload = ensurePayloadUserId(op.payloadJson, authUserId)
            val result = supabase.upsertRecord(
                table = op.entityType,
                payloadJson = normalizedPayload,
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

        // 4. Ensure journal lines for synced entries are also uploaded
        pushed += pushJournalLines(authUserId)

        prefs.setLastSyncTimestamp(DateTimeUtils.nowEpochMillis())
        val completed = SyncRunStatus.Completed(pushed, conflicts)
        _status.value = completed
        return completed
    }

    private suspend fun pushAccounts(userId: String): Int {
        var count = 0
        for (acc in db.accountDao().getAllOnce(userId).filter { it.syncState != SyncState.SYNCED }) {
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
            if (supabase.upsertRecord("accounts", payload) is AppResult.Success) {
                db.accountDao().upsert(acc.copy(syncState = SyncState.SYNCED))
                count++
            }
        }
        return count
    }

    private suspend fun pushPaymentApps(userId: String): Int {
        var count = 0
        for (app in db.paymentAppDao().getAppsOnce(userId).filter { it.syncState != SyncState.SYNCED }) {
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
            if (supabase.upsertRecord("payment_apps", payload) is AppResult.Success) {
                db.paymentAppDao().upsertApp(app.copy(syncState = SyncState.SYNCED))
                count++
            }
        }
        for (link in db.paymentAppDao().getLinksOnce(userId).filter { it.syncState != SyncState.SYNCED }) {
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
            if (supabase.upsertRecord("account_payment_apps", payload) is AppResult.Success) {
                db.paymentAppDao().upsertLink(link.copy(syncState = SyncState.SYNCED))
                count++
            }
        }
        return count
    }

    private suspend fun pushCategories(userId: String): Int {
        var count = 0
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
            if (supabase.upsertRecord("categories", payload) is AppResult.Success) {
                db.categoryDao().upsert(cat.copy(syncState = SyncState.SYNCED))
                count++
            }
        }
        return count
    }

    private suspend fun pushCreditCards(userId: String): Int {
        var count = 0
        for (card in db.creditCardDao().getCardsOnce(userId).filter { it.syncState != SyncState.SYNCED }) {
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
            if (supabase.upsertRecord("credit_cards", payload) is AppResult.Success) {
                db.creditCardDao().upsertCard(card.copy(syncState = SyncState.SYNCED))
                count++
            }
        }
        return count
    }

    private suspend fun pushLoans(userId: String): Int {
        var count = 0
        for (loan in db.loanDao().getLoansOnce(userId).filter { it.syncState != SyncState.SYNCED }) {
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
            if (supabase.upsertRecord("loans", payload) is AppResult.Success) {
                db.loanDao().upsertLoan(loan.copy(syncState = SyncState.SYNCED))
                count++
            }
        }
        return count
    }

    private suspend fun pushLedgerAccounts(userId: String): Int {
        var count = 0
        for (la in db.ledgerDao().getAllLedgerAccounts(userId).filter { it.syncState != SyncState.SYNCED }) {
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
            if (supabase.upsertRecord("ledger_accounts", payload) is AppResult.Success) {
                count++
            }
        }
        return count
    }

    private suspend fun pushBudgets(userId: String): Int {
        var count = 0
        val budgetDao = db.budgetDao()
        val budgets = db.openHelper.readableDatabase.query(
            "SELECT id, yearMonth, overallLimitPaise, alertThresholdPercent, isRecurring, createdAt, updatedAt, version FROM budgets WHERE userId = ? AND syncState != 'SYNCED' AND deletedAt IS NULL",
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
                    put("version", c.getLong(7))
                }.toString()
                if (supabase.upsertRecord("budgets", payload) is AppResult.Success) {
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
                        supabase.upsertRecord("budget_categories", catPayload)
                    }
                }
            }
        }
        return count
    }

    private suspend fun pushJournalLines(userId: String): Int {
        var count = 0
        for (line in db.ledgerDao().getAllLines(userId).filter { it.syncState != SyncState.SYNCED }) {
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
            if (supabase.upsertRecord("journal_lines", payload) is AppResult.Success) {
                count++
            }
        }
        return count
    }

    private fun ensurePayloadUserId(payloadJson: String, authUserId: String): String {
        val obj = runCatching { json.parseToJsonElement(payloadJson).jsonObject }.getOrNull() ?: return payloadJson
        val map = obj.toMutableMap()
        map["user_id"] = JsonPrimitive(authUserId)
        if (!map.containsKey("created_at") && map.containsKey("updated_at")) {
            map["created_at"] = map["updated_at"]!!
        }
        map.remove("device_id") // journal_entries table does not have device_id column
        return JsonObject(map).toString()
    }

    suspend fun resolveConflictKeepLocal(operation: SyncOperationEntity) {
        if (!supabase.isConfigured() || !supabase.hasActiveSession()) return
        val authUserId = prefs.getSupabaseUserId().ifBlank { ledgerRepository.activeUserId() }
        val result = supabase.upsertRecord(
            table = operation.entityType,
            payloadJson = ensurePayloadUserId(operation.payloadJson, authUserId),
            expectedBaseVersion = null
        )
        if (result is AppResult.Success) {
            syncDao.deleteById(operation.id)
        }
    }

    suspend fun resolveConflictAcceptServer(operation: SyncOperationEntity) {
        syncDao.deleteById(operation.id)
        if (operation.entityType == "transactions") {
            db.transactionDao().getById(operation.entityId)?.let { txn ->
                db.transactionDao().upsert(txn.copy(syncState = SyncState.SYNCED))
            }
        }
    }
}
