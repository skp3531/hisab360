package com.hisab360.app.domain.accounting

import com.hisab360.app.core.database.HisabDatabase
import com.hisab360.app.core.database.LedgerAccountType
import com.hisab360.app.core.database.SyncOpType
import com.hisab360.app.core.database.SyncState
import com.hisab360.app.core.database.TransactionType
import com.hisab360.app.core.database.VerificationStatus
import com.hisab360.app.core.database.entity.AuditEventEntity
import com.hisab360.app.core.database.entity.JournalEntryEntity
import com.hisab360.app.core.database.entity.JournalLineEntity
import com.hisab360.app.core.database.entity.LedgerAccountEntity
import com.hisab360.app.core.database.entity.SyncOperationEntity
import com.hisab360.app.core.database.entity.TransactionEntity
import com.hisab360.app.core.utilities.DateTimeUtils
import com.hisab360.app.core.utilities.UuidProvider
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import javax.inject.Inject
import javax.inject.Singleton
import androidx.room.withTransaction

data class PostingRequest(
    val userId: String,
    val deviceId: String,
    val transaction: TransactionEntity,
    val idempotencyKey: String = "txn:${transaction.id}",
    val loanPrincipalPaise: Long = 0L,
    val loanInterestPaise: Long = 0L,
    val loanFeesPaise: Long = 0L
)

data class JournalLineSpec(
    val ledgerAccountId: String,
    val debitPaise: Long,
    val creditPaise: Long,
    val memo: String
)

/**
 * Enforces strict double-entry accounting across all financial flows.
 * Every posted entry runs inside a Room database transaction and guarantees
 * totalDebitsPaise == totalCreditsPaise > 0.
 */
@Singleton
class DoubleEntryAccountingEngine @Inject constructor(
    private val db: HisabDatabase
) {
    private val ledgerDao = db.ledgerDao()
    private val accountDao = db.accountDao()
    private val cardDao = db.creditCardDao()
    private val transactionDao = db.transactionDao()
    private val auditDao = db.auditDao()
    private val syncDao = db.syncOperationDao()

    suspend fun postOpeningBalance(
        userId: String,
        deviceId: String,
        accountId: String,
        accountName: String,
        openingBalancePaise: Long,
        openingDateEpochMillis: Long
    ) {
        if (openingBalancePaise == 0L) return
        val now = DateTimeUtils.nowEpochMillis()
        val idempotencyKey = "opening:$accountId"

        db.withTransaction {
            val existing = ledgerDao.getEntryByIdempotencyKey(userId, idempotencyKey)
            if (existing != null) return@withTransaction

            val assetLedger = ensureAssetLedger(userId, accountId, accountName, now)
            val equityLedger = ensureSystemLedger(
                userId = userId,
                code = "EQUITY:OPENING_BALANCE",
                name = "Opening Balance Equity",
                type = LedgerAccountType.EQUITY,
                now = now
            )

            val absAmount = kotlin.math.abs(openingBalancePaise)
            val lines = if (openingBalancePaise > 0) {
                listOf(
                    JournalLineSpec(assetLedger.id, absAmount, 0L, "Opening balance asset"),
                    JournalLineSpec(equityLedger.id, 0L, absAmount, "Opening balance equity")
                )
            } else {
                listOf(
                    JournalLineSpec(equityLedger.id, absAmount, 0L, "Opening overdraft equity"),
                    JournalLineSpec(assetLedger.id, 0L, absAmount, "Opening overdraft balance")
                )
            }

            persistBalancedEntry(
                userId = userId,
                deviceId = deviceId,
                transactionId = null,
                idempotencyKey = idempotencyKey,
                entryDate = openingDateEpochMillis,
                description = "Opening balance for $accountName",
                isReversal = false,
                reversesEntryId = null,
                lineSpecs = lines,
                now = now
            )
        }
    }

    suspend fun postTransaction(request: PostingRequest): TransactionEntity {
        val txn = request.transaction
        require(txn.amountPaise > 0L) { "Transaction amount must be positive" }
        val now = DateTimeUtils.nowEpochMillis()

        return db.withTransaction {
            val existingEntry = ledgerDao.getEntryByIdempotencyKey(request.userId, request.idempotencyKey)
            if (existingEntry != null) {
                return@withTransaction transactionDao.getById(txn.id) ?: txn
            }

            transactionDao.upsert(txn)

            val lines = buildJournalLinesForTransaction(
                userId = request.userId,
                txn = txn,
                loanPrincipalPaise = request.loanPrincipalPaise,
                loanInterestPaise = request.loanInterestPaise,
                loanFeesPaise = request.loanFeesPaise,
                now = now
            )

            persistBalancedEntry(
                userId = request.userId,
                deviceId = request.deviceId,
                transactionId = txn.id,
                idempotencyKey = request.idempotencyKey,
                entryDate = txn.effectiveAt,
                description = "${txn.type.name}: ${txn.merchant.ifBlank { txn.categoryName }}",
                isReversal = false,
                reversesEntryId = null,
                lineSpecs = lines,
                now = now
            )

            applyEntityBalanceUpdates(txn, sign = 1L, now = now)
            enqueueTransactionSync(txn, now)
            auditDao.insert(
                AuditEventEntity(
                    id = UuidProvider.newUuid(),
                    userId = request.userId,
                    entityType = "transaction",
                    entityId = txn.id,
                    action = "POSTED_${txn.type.name}",
                    summary = "Posted ${txn.type.name} of ${txn.amountPaise} paise",
                    deviceId = request.deviceId,
                    createdAt = now
                )
            )
            txn
        }
    }

    suspend fun reverseTransaction(
        userId: String,
        deviceId: String,
        transactionId: String,
        reason: String
    ): TransactionEntity {
        val now = DateTimeUtils.nowEpochMillis()
        return db.withTransaction {
            val original = transactionDao.getById(transactionId)
                ?: error("Transaction $transactionId not found")
            require(original.verificationStatus != VerificationStatus.REVERSED) {
                "Transaction $transactionId is already reversed"
            }

            val originalEntries = ledgerDao.getEntriesForTransaction(transactionId)
            var originalEntry = originalEntries.firstOrNull { !it.isReversal }
            val reversedLines: List<JournalLineSpec>
            if (originalEntry != null) {
                val originalLines = ledgerDao.getLinesForEntry(originalEntry.id)
                reversedLines = originalLines.map { line ->
                    JournalLineSpec(
                        ledgerAccountId = line.ledgerAccountId,
                        debitPaise = line.creditPaise,
                        creditPaise = line.debitPaise,
                        memo = "Reversal: ${line.memo}"
                    )
                }
            } else {
                // Reconstruct balanced journal lines when reversing a cloud-synced or migrated
                // transaction whose original journal_entry was not materialized locally.
                val reconstructedLines = buildJournalLinesForTransaction(
                    userId = userId,
                    txn = original,
                    loanPrincipalPaise = 0L,
                    loanInterestPaise = 0L,
                    loanFeesPaise = 0L,
                    now = now
                )
                val existingByIdem = ledgerDao.getEntryByIdempotencyKey(userId, "txn:${original.id}")
                if (existingByIdem == null) {
                    persistBalancedEntry(
                        userId = userId,
                        deviceId = deviceId,
                        transactionId = original.id,
                        idempotencyKey = "txn:${original.id}",
                        entryDate = original.effectiveAt,
                        description = "${original.type.name}: ${original.merchant.ifBlank { original.categoryName }}",
                        isReversal = false,
                        reversesEntryId = null,
                        lineSpecs = reconstructedLines,
                        now = now
                    )
                    originalEntry = ledgerDao.getEntryByIdempotencyKey(userId, "txn:${original.id}")
                } else {
                    originalEntry = existingByIdem
                }
                reversedLines = reconstructedLines.map { spec ->
                    JournalLineSpec(
                        ledgerAccountId = spec.ledgerAccountId,
                        debitPaise = spec.creditPaise,
                        creditPaise = spec.debitPaise,
                        memo = "Reversal: ${spec.memo}"
                    )
                }
            }

            val reversalTxn = original.copy(
                id = UuidProvider.newUuid(),
                type = original.type,
                description = "Reversal of ${original.id.take(8)}: $reason",
                effectiveAt = now,
                reversedTransactionId = original.id,
                verificationStatus = VerificationStatus.VERIFIED,
                createdAt = now,
                updatedAt = now,
                syncState = SyncState.PENDING,
                version = 1L
            )
            transactionDao.upsert(reversalTxn)
            transactionDao.updateVerificationStatus(original.id, VerificationStatus.REVERSED, now)

            if (ledgerDao.getEntryByIdempotencyKey(userId, "reversal:${original.id}") == null) {
                persistBalancedEntry(
                    userId = userId,
                    deviceId = deviceId,
                    transactionId = reversalTxn.id,
                    idempotencyKey = "reversal:${original.id}",
                    entryDate = now,
                    description = "Reversal: $reason",
                    isReversal = true,
                    reversesEntryId = originalEntry?.id,
                    lineSpecs = reversedLines,
                    now = now
                )
            }

            applyEntityBalanceUpdates(original, sign = -1L, now = now)
            enqueueTransactionSync(reversalTxn, now)
            auditDao.insert(
                AuditEventEntity(
                    id = UuidProvider.newUuid(),
                    userId = userId,
                    entityType = "transaction",
                    entityId = original.id,
                    action = "REVERSED",
                    summary = "Reversed transaction ${original.id}: $reason",
                    deviceId = deviceId,
                    createdAt = now
                )
            )
            reversalTxn
        }
    }

    /**
     * Soft-deletes a transaction and its linked journal entries/lines atomically, restoring
     * affected account/card balances while keeping Trial Balance (`Debits = Credits`) exact.
     * Legacy reversed/reversal pairs are removed together with zero extra balance delta.
     */
    suspend fun deleteTransaction(
        userId: String,
        deviceId: String,
        transactionId: String,
        reason: String = "User deleted transaction"
    ) {
        val now = DateTimeUtils.nowEpochMillis()
        db.withTransaction {
            val target = transactionDao.getById(transactionId)
                ?: error("Transaction $transactionId not found")

            val toDelete = mutableListOf(target)
            when {
                target.verificationStatus == VerificationStatus.REVERSED -> {
                    toDelete += transactionDao.getReversalsForTransaction(userId, target.id)
                }
                target.reversedTransactionId != null -> {
                    val original = transactionDao.getById(target.reversedTransactionId)
                    if (original != null && original.verificationStatus == VerificationStatus.REVERSED) {
                        toDelete += original
                    }
                }
                else -> {
                    applyEntityBalanceUpdates(target, sign = -1L, now = now)
                }
            }

            toDelete.distinctBy { it.id }.forEach { txn ->
                softDeleteSingleTransactionAndLedger(userId, txn, now)
            }

            auditDao.insert(
                AuditEventEntity(
                    id = UuidProvider.newUuid(),
                    userId = userId,
                    entityType = "transaction",
                    entityId = target.id,
                    action = "DELETED",
                    summary = "Deleted transaction ${target.id}: $reason",
                    deviceId = deviceId,
                    createdAt = now
                )
            )
        }
    }

    private suspend fun softDeleteSingleTransactionAndLedger(
        userId: String,
        txn: TransactionEntity,
        now: Long
    ) {
        val entries = ledgerDao.getEntriesForTransaction(txn.id)
        entries.forEach { entry ->
            val payload = buildJsonObject {
                put("id", entry.id)
                put("user_id", entry.userId)
                put("transaction_id", entry.transactionId)
                put("idempotency_key", entry.idempotencyKey)
                put("entry_date", entry.entryDate)
                put("timezone", entry.timezone)
                put("description", entry.description)
                put("is_reversal", entry.isReversal)
                put("reverses_entry_id", entry.reversesEntryId)
                put("total_debits_paise", entry.totalDebitsPaise)
                put("total_credits_paise", entry.totalCreditsPaise)
                put("created_at", entry.createdAt)
                put("updated_at", now)
                put("deleted_at", now)
            }.toString()
            syncDao.upsert(
                SyncOperationEntity(
                    id = UuidProvider.newUuid(),
                    userId = userId,
                    entityType = "journal_entries",
                    entityId = entry.id,
                    opType = SyncOpType.SOFT_DELETE,
                    payloadJson = payload,
                    baseVersion = 1L,
                    createdAt = now,
                    updatedAt = now
                )
            )
        }
        ledgerDao.softDeleteLinesForTransaction(txn.id, now)
        ledgerDao.softDeleteEntriesForTransaction(txn.id, now)
        transactionDao.softDeleteSourcesForTransaction(txn.id, now)
        transactionDao.softDelete(txn.id, now)
        enqueueTransactionSync(
            txn.copy(
                deletedAt = now,
                updatedAt = now,
                version = txn.version + 1L,
                syncState = SyncState.PENDING
            ),
            now
        )
    }

    suspend fun deleteAccount(
        userId: String,
        deviceId: String,
        accountId: String,
        reason: String = "User deleted account"
    ) {
        val now = DateTimeUtils.nowEpochMillis()
        db.withTransaction {
            val acc = accountDao.getById(accountId) ?: return@withTransaction

            // Soft-delete all active transactions linked to this account so other accounts/cards and trial balance stay exact
            val linkedTxns = transactionDao.getAllOnce(userId).filter {
                it.sourceAccountId == accountId || it.destinationAccountId == accountId
            }
            for (txn in linkedTxns) {
                val stillActive = transactionDao.getById(txn.id) != null
                if (stillActive) {
                    if (txn.verificationStatus != VerificationStatus.REVERSED && txn.reversedTransactionId == null) {
                        applyEntityBalanceUpdates(txn, sign = -1L, now = now)
                    }
                    softDeleteSingleTransactionAndLedger(userId, txn, now)
                    if (txn.verificationStatus == VerificationStatus.REVERSED) {
                        transactionDao.getReversalsForTransaction(userId, txn.id).forEach { rev ->
                            softDeleteSingleTransactionAndLedger(userId, rev, now)
                        }
                    }
                }
            }

            // Soft-delete balanced opening journal entry for this account
            ledgerDao.getEntryByIdempotencyKey(userId, "opening:$accountId")?.let { entry ->
                if (entry.deletedAt == null) {
                    ledgerDao.softDeleteLinesForEntry(entry.id, now)
                    ledgerDao.softDeleteEntryById(entry.id, now)
                    syncDao.upsert(
                        SyncOperationEntity(
                            id = UuidProvider.newUuid(),
                            userId = userId,
                            entityType = "journal_entries",
                            entityId = entry.id,
                            opType = SyncOpType.SOFT_DELETE,
                            payloadJson = buildJsonObject {
                                put("id", entry.id)
                                put("user_id", entry.userId)
                                put("transaction_id", entry.transactionId)
                                put("idempotency_key", entry.idempotencyKey)
                                put("entry_date", entry.entryDate)
                                put("timezone", entry.timezone)
                                put("description", entry.description)
                                put("is_reversal", entry.isReversal)
                                put("reverses_entry_id", entry.reversesEntryId)
                                put("total_debits_paise", entry.totalDebitsPaise)
                                put("total_credits_paise", entry.totalCreditsPaise)
                                put("created_at", entry.createdAt)
                                put("updated_at", now)
                                put("deleted_at", now)
                            }.toString(),
                            baseVersion = 1L,
                            createdAt = now,
                            updatedAt = now
                        )
                    )
                }
            }

            db.paymentAppDao().softDeleteLinksForAccount(accountId, now)
            accountDao.softDelete(accountId, now)
            auditDao.insert(
                AuditEventEntity(
                    id = UuidProvider.newUuid(),
                    userId = userId,
                    entityType = "account",
                    entityId = acc.id,
                    action = "DELETED",
                    summary = "Deleted account ${acc.name}: $reason",
                    deviceId = deviceId,
                    createdAt = now
                )
            )
        }
    }

    suspend fun postCardEmiConversion(
        userId: String,
        deviceId: String,
        creditCardId: String,
        cardName: String,
        planId: String,
        principalPaise: Long,
        processingFeePaise: Long,
        conversionDateMillis: Long
    ) {
        val now = DateTimeUtils.nowEpochMillis()
        val idempotencyKey = "card_emi_conv:$planId"
        db.withTransaction {
            if (ledgerDao.getEntryByIdempotencyKey(userId, idempotencyKey) != null) return@withTransaction

            val cardLiability = ensureCardLiabilityLedger(userId, creditCardId, cardName, now)
            val cardEmiLiability = ensureSystemLedger(
                userId = userId,
                code = "LIAB:CARD_EMI:$creditCardId",
                name = "$cardName EMI Liability",
                type = LedgerAccountType.LIABILITY,
                now = now,
                linkedEntityId = planId,
                linkedEntityKind = "CARD_EMI"
            )

            val lines = mutableListOf(
                JournalLineSpec(
                    ledgerAccountId = cardLiability.id,
                    debitPaise = principalPaise,
                    creditPaise = 0L,
                    memo = "Reclassify retail card balance to EMI plan"
                ),
                JournalLineSpec(
                    ledgerAccountId = cardEmiLiability.id,
                    debitPaise = 0L,
                    creditPaise = principalPaise,
                    memo = "Card EMI principal liability"
                )
            )

            if (processingFeePaise > 0L) {
                val feeExpense = ensureSystemLedger(
                    userId = userId,
                    code = "EXP:PROCESSING_FEES",
                    name = "EMI & Bank Processing Fees",
                    type = LedgerAccountType.EXPENSE,
                    now = now
                )
                lines += JournalLineSpec(
                    ledgerAccountId = feeExpense.id,
                    debitPaise = processingFeePaise,
                    creditPaise = 0L,
                    memo = "Card EMI conversion processing fee"
                )
                lines += JournalLineSpec(
                    ledgerAccountId = cardLiability.id,
                    debitPaise = 0L,
                    creditPaise = processingFeePaise,
                    memo = "Processing fee charged to card"
                )
                cardDao.applyOutstandingDelta(creditCardId, processingFeePaise, now)
            }

            persistBalancedEntry(
                userId = userId,
                deviceId = deviceId,
                transactionId = null,
                idempotencyKey = idempotencyKey,
                entryDate = conversionDateMillis,
                description = "Credit card EMI conversion ($cardName)",
                isReversal = false,
                reversesEntryId = null,
                lineSpecs = lines,
                now = now
            )
        }
    }

    /**
     * Safely edits a posted transaction without mutating immutable journal entries.
     * Metadata-only edits update the transaction directly with an audit event;
     * financial changes atomically reverse the original entry and post a corrected entry.
     */
    suspend fun editTransaction(
        userId: String,
        deviceId: String,
        originalId: String,
        newAmountPaise: Long,
        newType: TransactionType,
        newSourceAccountId: String?,
        newDestinationAccountId: String?,
        newCreditCardId: String?,
        newCategoryName: String,
        newMerchant: String,
        newDescription: String,
        newReferenceNumber: String,
        newEffectiveAtMillis: Long,
        reason: String
    ): TransactionEntity {
        require(newAmountPaise > 0L) { "Transaction amount must be positive" }
        val now = DateTimeUtils.nowEpochMillis()
        return db.withTransaction {
            val original = transactionDao.getById(originalId)
                ?: error("Transaction $originalId not found")
            require(original.verificationStatus != VerificationStatus.REVERSED) {
                "Cannot edit an already reversed transaction"
            }

            val financialChanged = original.amountPaise != newAmountPaise ||
                original.type != newType ||
                original.sourceAccountId != newSourceAccountId ||
                original.destinationAccountId != newDestinationAccountId ||
                original.creditCardId != newCreditCardId ||
                original.effectiveAt != newEffectiveAtMillis

            if (!financialChanged) {
                val updated = original.copy(
                    categoryName = newCategoryName.trim(),
                    merchant = newMerchant.trim(),
                    description = newDescription.trim(),
                    referenceNumber = newReferenceNumber.trim(),
                    updatedAt = now,
                    version = original.version + 1,
                    syncState = SyncState.PENDING
                )
                transactionDao.upsert(updated)
                enqueueTransactionSync(updated, now)
                auditDao.insert(
                    AuditEventEntity(
                        id = UuidProvider.newUuid(),
                        userId = userId,
                        entityType = "transaction",
                        entityId = updated.id,
                        action = "EDITED_METADATA",
                        summary = "Updated metadata on ${updated.id}: $reason",
                        deviceId = deviceId,
                        createdAt = now
                    )
                )
                return@withTransaction updated
            }

            // Financial change: reverse original atomically and post corrected transaction
            reverseTransaction(
                userId = userId,
                deviceId = deviceId,
                transactionId = originalId,
                reason = "Edit replacement: $reason"
            )

            val corrected = original.copy(
                id = UuidProvider.newUuid(),
                amountPaise = newAmountPaise,
                type = newType,
                sourceAccountId = newSourceAccountId,
                destinationAccountId = newDestinationAccountId,
                creditCardId = newCreditCardId,
                categoryName = newCategoryName.trim(),
                merchant = newMerchant.trim(),
                description = newDescription.trim(),
                referenceNumber = newReferenceNumber.trim(),
                effectiveAt = newEffectiveAtMillis,
                reversedTransactionId = null,
                verificationStatus = VerificationStatus.VERIFIED,
                createdAt = now,
                updatedAt = now,
                syncState = SyncState.PENDING,
                version = 1L
            )
            postTransaction(
                PostingRequest(
                    userId = userId,
                    deviceId = deviceId,
                    transaction = corrected
                )
            )
        }
    }

    suspend fun getTrialBalanceSummary(userId: String): Pair<Long, Long> {
        val lines = ledgerDao.getAllLines(userId)
        val totalDebits = lines.sumOf { it.debitPaise }
        val totalCredits = lines.sumOf { it.creditPaise }
        return totalDebits to totalCredits
    }

    private suspend fun buildJournalLinesForTransaction(
        userId: String,
        txn: TransactionEntity,
        loanPrincipalPaise: Long,
        loanInterestPaise: Long,
        loanFeesPaise: Long,
        now: Long
    ): List<JournalLineSpec> {
        val amount = txn.amountPaise
        return when (txn.type) {
            TransactionType.INCOME -> {
                val destId = requireNotNull(txn.destinationAccountId) { "Income requires destination account" }
                val destAcc = accountDao.getById(destId)
                val assetLedger = ensureAssetLedger(userId, destId, destAcc?.name ?: "Bank Account", now)
                val incomeLedger = ensureSystemLedger(
                    userId,
                    "INC:${txn.categoryName.uppercase().replace(' ', '_')}",
                    "Income - ${txn.categoryName}",
                    LedgerAccountType.INCOME,
                    now
                )
                listOf(
                    JournalLineSpec(assetLedger.id, amount, 0L, "Income received"),
                    JournalLineSpec(incomeLedger.id, 0L, amount, txn.categoryName)
                )
            }

            TransactionType.EXPENSE -> {
                val expenseLedger = ensureSystemLedger(
                    userId,
                    "EXP:${txn.categoryName.uppercase().replace(' ', '_')}",
                    "Expense - ${txn.categoryName}",
                    LedgerAccountType.EXPENSE,
                    now
                )
                val creditLedger = if (txn.creditCardId != null) {
                    val card = cardDao.getCardById(txn.creditCardId)
                    ensureCardLiabilityLedger(userId, txn.creditCardId, card?.nickname ?: "Credit Card", now)
                } else {
                    val srcId = requireNotNull(txn.sourceAccountId) { "Expense requires source account or card" }
                    val srcAcc = accountDao.getById(srcId)
                    ensureAssetLedger(userId, srcId, srcAcc?.name ?: "Account", now)
                }
                listOf(
                    JournalLineSpec(expenseLedger.id, amount, 0L, txn.categoryName),
                    JournalLineSpec(creditLedger.id, 0L, amount, "Payment source")
                )
            }

            TransactionType.TRANSFER -> {
                val srcId = requireNotNull(txn.sourceAccountId) { "Transfer requires source account" }
                val destId = requireNotNull(txn.destinationAccountId) { "Transfer requires destination account" }
                require(srcId != destId) { "Source and destination accounts cannot be identical" }
                val srcAcc = accountDao.getById(srcId)
                val destAcc = accountDao.getById(destId)
                val srcLedger = ensureAssetLedger(userId, srcId, srcAcc?.name ?: "Source Account", now)
                val destLedger = ensureAssetLedger(userId, destId, destAcc?.name ?: "Destination Account", now)
                listOf(
                    JournalLineSpec(destLedger.id, amount, 0L, "Transfer in"),
                    JournalLineSpec(srcLedger.id, 0L, amount, "Transfer out")
                )
            }

            TransactionType.REFUND -> {
                val expenseOffsetLedger = ensureSystemLedger(
                    userId,
                    "EXP:${txn.categoryName.uppercase().replace(' ', '_')}",
                    "Expense - ${txn.categoryName}",
                    LedgerAccountType.EXPENSE,
                    now
                )
                val debitLedger = if (txn.creditCardId != null) {
                    val card = cardDao.getCardById(txn.creditCardId)
                    ensureCardLiabilityLedger(userId, txn.creditCardId, card?.nickname ?: "Credit Card", now)
                } else {
                    val destId = requireNotNull(txn.destinationAccountId ?: txn.sourceAccountId) {
                        "Refund requires destination account or credit card"
                    }
                    val destAcc = accountDao.getById(destId)
                    ensureAssetLedger(userId, destId, destAcc?.name ?: "Account", now)
                }
                listOf(
                    JournalLineSpec(debitLedger.id, amount, 0L, "Refund received"),
                    JournalLineSpec(expenseOffsetLedger.id, 0L, amount, "Expense offset / refund")
                )
            }

            TransactionType.CREDIT_CARD_PURCHASE -> {
                val cardId = requireNotNull(txn.creditCardId) { "Card purchase requires creditCardId" }
                val card = cardDao.getCardById(cardId)
                val cardLedger = ensureCardLiabilityLedger(userId, cardId, card?.nickname ?: "Credit Card", now)
                val expenseLedger = ensureSystemLedger(
                    userId,
                    "EXP:${txn.categoryName.uppercase().replace(' ', '_')}",
                    "Expense - ${txn.categoryName}",
                    LedgerAccountType.EXPENSE,
                    now
                )
                listOf(
                    JournalLineSpec(expenseLedger.id, amount, 0L, "Credit card purchase"),
                    JournalLineSpec(cardLedger.id, 0L, amount, "Card liability increased")
                )
            }

            TransactionType.CREDIT_CARD_PAYMENT -> {
                val srcId = requireNotNull(txn.sourceAccountId) { "Card payment requires bank sourceAccountId" }
                val cardId = requireNotNull(txn.creditCardId) { "Card payment requires creditCardId" }
                val srcAcc = accountDao.getById(srcId)
                val card = cardDao.getCardById(cardId)
                val assetLedger = ensureAssetLedger(userId, srcId, srcAcc?.name ?: "Bank", now)
                val cardLedger = ensureCardLiabilityLedger(userId, cardId, card?.nickname ?: "Credit Card", now)
                listOf(
                    JournalLineSpec(cardLedger.id, amount, 0L, "Card bill settled"),
                    JournalLineSpec(assetLedger.id, 0L, amount, "Bank payment for card bill")
                )
            }

            TransactionType.LOAN_DISBURSEMENT -> {
                val destId = requireNotNull(txn.destinationAccountId) { "Loan disbursement requires destination account" }
                val loanId = requireNotNull(txn.loanId) { "Loan disbursement requires loanId" }
                val destAcc = accountDao.getById(destId)
                val assetLedger = ensureAssetLedger(userId, destId, destAcc?.name ?: "Bank", now)
                val loanLedger = ensureLoanLiabilityLedger(userId, loanId, txn.merchant.ifBlank { "Loan" }, now)
                listOf(
                    JournalLineSpec(assetLedger.id, amount, 0L, "Loan proceeds credited"),
                    JournalLineSpec(loanLedger.id, 0L, amount, "Loan principal liability")
                )
            }

            TransactionType.LOAN_PAYMENT -> {
                val srcId = requireNotNull(txn.sourceAccountId) { "Loan payment requires sourceAccountId" }
                val loanId = requireNotNull(txn.loanId) { "Loan payment requires loanId" }
                val srcAcc = accountDao.getById(srcId)
                val assetLedger = ensureAssetLedger(userId, srcId, srcAcc?.name ?: "Bank", now)
                val loanLedger = ensureLoanLiabilityLedger(userId, loanId, txn.merchant.ifBlank { "Loan" }, now)

                val principal = if (loanPrincipalPaise + loanInterestPaise + loanFeesPaise == amount) {
                    loanPrincipalPaise
                } else {
                    amount
                }
                val interest = if (loanPrincipalPaise + loanInterestPaise + loanFeesPaise == amount) {
                    loanInterestPaise
                } else {
                    0L
                }
                val fees = if (loanPrincipalPaise + loanInterestPaise + loanFeesPaise == amount) {
                    loanFeesPaise
                } else {
                    0L
                }

                val lines = mutableListOf<JournalLineSpec>()
                if (principal > 0L) {
                    lines += JournalLineSpec(loanLedger.id, principal, 0L, "Loan principal repayment")
                }
                if (interest > 0L) {
                    val interestLedger = ensureSystemLedger(
                        userId, "EXP:LOAN_INTEREST", "Loan Interest Expense", LedgerAccountType.EXPENSE, now
                    )
                    lines += JournalLineSpec(interestLedger.id, interest, 0L, "Loan interest expense")
                }
                if (fees > 0L) {
                    val feeLedger = ensureSystemLedger(
                        userId, "EXP:LOAN_FEES", "Loan Fees & Charges", LedgerAccountType.EXPENSE, now
                    )
                    lines += JournalLineSpec(feeLedger.id, fees, 0L, "Loan fees")
                }
                lines += JournalLineSpec(assetLedger.id, 0L, amount, "Bank EMI debit")
                lines
            }

            TransactionType.BALANCE_ADJUSTMENT -> {
                val isCreditIncrease = txn.destinationAccountId != null
                val accId = requireNotNull(txn.destinationAccountId ?: txn.sourceAccountId) {
                    "Balance adjustment requires account ID"
                }
                val acc = accountDao.getById(accId)
                val assetLedger = ensureAssetLedger(userId, accId, acc?.name ?: "Account", now)
                val adjLedger = ensureSystemLedger(
                    userId, "EQUITY:BALANCE_ADJUSTMENT", "Balance Adjustment Equity", LedgerAccountType.EQUITY, now
                )
                if (isCreditIncrease) {
                    listOf(
                        JournalLineSpec(assetLedger.id, amount, 0L, "Positive balance adjustment"),
                        JournalLineSpec(adjLedger.id, 0L, amount, "Balance adjustment offset")
                    )
                } else {
                    listOf(
                        JournalLineSpec(adjLedger.id, amount, 0L, "Negative balance adjustment"),
                        JournalLineSpec(assetLedger.id, 0L, amount, "Account balance reduction")
                    )
                }
            }
        }
    }

    private suspend fun applyEntityBalanceUpdates(
        txn: TransactionEntity,
        sign: Long,
        now: Long
    ) {
        val delta = txn.amountPaise * sign
        when (txn.type) {
            TransactionType.INCOME, TransactionType.LOAN_DISBURSEMENT -> {
                txn.destinationAccountId?.let {
                    accountDao.applyBalanceDelta(it, delta, delta, now)
                }
            }
            TransactionType.EXPENSE -> {
                if (txn.creditCardId != null) {
                    cardDao.applyOutstandingDelta(txn.creditCardId, delta, now)
                } else {
                    txn.sourceAccountId?.let {
                        accountDao.applyBalanceDelta(it, -delta, -delta, now)
                    }
                }
            }
            TransactionType.TRANSFER -> {
                txn.sourceAccountId?.let { accountDao.applyBalanceDelta(it, -delta, -delta, now) }
                txn.destinationAccountId?.let { accountDao.applyBalanceDelta(it, delta, delta, now) }
            }
            TransactionType.REFUND -> {
                if (txn.creditCardId != null) {
                    cardDao.applyOutstandingDelta(txn.creditCardId, -delta, now)
                } else {
                    val destId = txn.destinationAccountId ?: txn.sourceAccountId
                    destId?.let { accountDao.applyBalanceDelta(it, delta, delta, now) }
                }
            }
            TransactionType.CREDIT_CARD_PURCHASE -> {
                txn.creditCardId?.let { cardDao.applyOutstandingDelta(it, delta, now) }
            }
            TransactionType.CREDIT_CARD_PAYMENT -> {
                txn.sourceAccountId?.let { accountDao.applyBalanceDelta(it, -delta, -delta, now) }
                txn.creditCardId?.let { cardDao.applyOutstandingDelta(it, -delta, now) }
            }
            TransactionType.LOAN_PAYMENT -> {
                txn.sourceAccountId?.let { accountDao.applyBalanceDelta(it, -delta, -delta, now) }
            }
            TransactionType.BALANCE_ADJUSTMENT -> {
                if (txn.destinationAccountId != null) {
                    accountDao.applyBalanceDelta(txn.destinationAccountId, delta, delta, now)
                } else if (txn.sourceAccountId != null) {
                    accountDao.applyBalanceDelta(txn.sourceAccountId, -delta, -delta, now)
                }
            }
        }
    }

    private suspend fun persistBalancedEntry(
        userId: String,
        deviceId: String,
        transactionId: String?,
        idempotencyKey: String,
        entryDate: Long,
        description: String,
        isReversal: Boolean,
        reversesEntryId: String?,
        lineSpecs: List<JournalLineSpec>,
        now: Long
    ) {
        val totalDebits = lineSpecs.sumOf { it.debitPaise }
        val totalCredits = lineSpecs.sumOf { it.creditPaise }
        val entryId = UuidProvider.newUuid()

        val entry = JournalEntryEntity(
            id = entryId,
            userId = userId,
            transactionId = transactionId,
            idempotencyKey = idempotencyKey,
            entryDate = entryDate,
            description = description,
            isReversal = isReversal,
            reversesEntryId = reversesEntryId,
            totalDebitsPaise = totalDebits,
            totalCreditsPaise = totalCredits,
            createdAt = now,
            updatedAt = now,
            syncState = SyncState.PENDING
        )
        val lines = lineSpecs.mapIndexed { index, spec ->
            JournalLineEntity(
                id = UuidProvider.newUuid(),
                userId = userId,
                journalEntryId = entryId,
                ledgerAccountId = spec.ledgerAccountId,
                debitPaise = spec.debitPaise,
                creditPaise = spec.creditPaise,
                lineOrder = index,
                memo = spec.memo,
                createdAt = now,
                updatedAt = now,
                syncState = SyncState.PENDING
            )
        }
        ledgerDao.postBalancedJournalAtomically(entry, lines)

        val payload = buildJsonObject {
            put("id", entry.id)
            put("user_id", entry.userId)
            put("transaction_id", entry.transactionId)
            put("idempotency_key", entry.idempotencyKey)
            put("entry_date", entry.entryDate)
            put("timezone", entry.timezone)
            put("description", entry.description)
            put("is_reversal", entry.isReversal)
            put("reverses_entry_id", entry.reversesEntryId)
            put("total_debits_paise", entry.totalDebitsPaise)
            put("total_credits_paise", entry.totalCreditsPaise)
            put("created_at", entry.createdAt)
            put("updated_at", entry.updatedAt)
        }.toString()
        syncDao.upsert(
            SyncOperationEntity(
                id = UuidProvider.newUuid(),
                userId = userId,
                entityType = "journal_entries",
                entityId = entry.id,
                opType = SyncOpType.UPSERT,
                payloadJson = payload,
                baseVersion = 1L,
                createdAt = now,
                updatedAt = now
            )
        )
    }

    private suspend fun enqueueTransactionSync(txn: TransactionEntity, now: Long) {
        val payload = buildJsonObject {
            put("id", txn.id)
            put("user_id", txn.userId)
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
            put("version", txn.version)
            put("updated_at", txn.updatedAt)
            put("deleted_at", txn.deletedAt)
        }.toString()
        syncDao.upsert(
            SyncOperationEntity(
                id = UuidProvider.newUuid(),
                userId = txn.userId,
                entityType = "transactions",
                entityId = txn.id,
                opType = if (txn.deletedAt != null) SyncOpType.SOFT_DELETE else SyncOpType.UPSERT,
                payloadJson = payload,
                baseVersion = txn.version,
                createdAt = now,
                updatedAt = now
            )
        )
    }

    private suspend fun ensureAssetLedger(
        userId: String,
        accountId: String,
        name: String,
        now: Long
    ): LedgerAccountEntity {
        val code = "ASSET:$accountId"
        return ensureSystemLedger(
            userId = userId,
            code = code,
            name = name,
            type = LedgerAccountType.ASSET,
            now = now,
            linkedEntityId = accountId,
            linkedEntityKind = "ACCOUNT"
        )
    }

    private suspend fun ensureCardLiabilityLedger(
        userId: String,
        cardId: String,
        name: String,
        now: Long
    ): LedgerAccountEntity {
        val code = "LIAB:CARD:$cardId"
        return ensureSystemLedger(
            userId = userId,
            code = code,
            name = "$name Liability",
            type = LedgerAccountType.LIABILITY,
            now = now,
            linkedEntityId = cardId,
            linkedEntityKind = "CREDIT_CARD"
        )
    }

    private suspend fun ensureLoanLiabilityLedger(
        userId: String,
        loanId: String,
        name: String,
        now: Long
    ): LedgerAccountEntity {
        val code = "LIAB:LOAN:$loanId"
        return ensureSystemLedger(
            userId = userId,
            code = code,
            name = "$name Principal Liability",
            type = LedgerAccountType.LIABILITY,
            now = now,
            linkedEntityId = loanId,
            linkedEntityKind = "LOAN"
        )
    }

    private suspend fun ensureSystemLedger(
        userId: String,
        code: String,
        name: String,
        type: LedgerAccountType,
        now: Long,
        linkedEntityId: String? = null,
        linkedEntityKind: String? = null
    ): LedgerAccountEntity {
        ledgerDao.getLedgerAccountByCode(userId, code)?.let { return it }
        val created = LedgerAccountEntity(
            id = UuidProvider.newUuid(),
            userId = userId,
            code = code,
            name = name,
            type = type,
            linkedEntityId = linkedEntityId,
            linkedEntityKind = linkedEntityKind,
            createdAt = now,
            updatedAt = now,
            syncState = SyncState.PENDING
        )
        ledgerDao.insertLedgerAccountIgnore(created)
        return ledgerDao.getLedgerAccountByCode(userId, code) ?: created
    }
}
