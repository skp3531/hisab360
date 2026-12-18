package com.hisab360.app.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.hisab360.app.core.database.VerificationStatus
import com.hisab360.app.core.database.entity.AuditEventEntity
import com.hisab360.app.core.database.entity.JournalEntryEntity
import com.hisab360.app.core.database.entity.JournalLineEntity
import com.hisab360.app.core.database.entity.LedgerAccountEntity
import com.hisab360.app.core.database.entity.TransactionEntity
import com.hisab360.app.core.database.entity.TransactionSourceEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TransactionDao {
    @Upsert
    suspend fun upsert(transaction: TransactionEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSourceIgnore(source: TransactionSourceEntity): Long

    @Query("SELECT * FROM transactions WHERE userId = :userId AND deletedAt IS NULL ORDER BY effectiveAt DESC, createdAt DESC")
    fun observeAll(userId: String): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE userId = :userId AND deletedAt IS NULL AND effectiveAt BETWEEN :startMillis AND :endMillis ORDER BY effectiveAt DESC")
    fun observeInRange(userId: String, startMillis: Long, endMillis: Long): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE userId = :userId AND deletedAt IS NULL AND verificationStatus = :status ORDER BY effectiveAt DESC")
    fun observeByVerificationStatus(userId: String, status: VerificationStatus): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE id = :id AND deletedAt IS NULL LIMIT 1")
    suspend fun getById(id: String): TransactionEntity?

    @Query("SELECT * FROM transactions WHERE id = :id LIMIT 1")
    suspend fun getByIdIncludingDeleted(id: String): TransactionEntity?

    @Query("SELECT * FROM transactions WHERE userId = :userId AND deletedAt IS NULL")
    suspend fun getAllOnce(userId: String): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE userId = :userId AND syncState != 'SYNCED'")
    suspend fun getUnsyncedIncludingDeleted(userId: String): List<TransactionEntity>

    @Query(
        "SELECT * FROM transactions WHERE userId = :userId AND deletedAt IS NULL " +
            "AND effectiveAt BETWEEN :minDate AND :maxDate AND amountPaise = :amountPaise"
    )
    suspend fun findCandidateMatches(
        userId: String,
        amountPaise: Long,
        minDate: Long,
        maxDate: Long
    ): List<TransactionEntity>

    @Query("SELECT * FROM transaction_sources WHERE userId = :userId AND sourceFingerprint = :fingerprint AND deletedAt IS NULL LIMIT 1")
    suspend fun findSourceByFingerprint(userId: String, fingerprint: String): TransactionSourceEntity?

    @Query("SELECT * FROM transaction_sources WHERE transactionId = :transactionId AND deletedAt IS NULL")
    suspend fun getSourcesForTransaction(transactionId: String): List<TransactionSourceEntity>

    @Query("UPDATE transactions SET verificationStatus = :status, updatedAt = :updatedAt, version = version + 1, syncState = 'PENDING' WHERE id = :transactionId")
    suspend fun updateVerificationStatus(transactionId: String, status: VerificationStatus, updatedAt: Long)

    @Query("UPDATE transactions SET verificationStatus = 'VERIFIED', updatedAt = :updatedAt, version = version + 1, syncState = 'PENDING' WHERE userId = :userId AND verificationStatus = 'PENDING_REVIEW' AND deletedAt IS NULL")
    suspend fun verifyAllPending(userId: String, updatedAt: Long): Int

    @Query("UPDATE transactions SET deletedAt = :deletedAt, updatedAt = :deletedAt, version = version + 1, syncState = 'PENDING' WHERE id = :transactionId")
    suspend fun softDelete(transactionId: String, deletedAt: Long)

    @Query("SELECT * FROM transactions WHERE userId = :userId AND reversedTransactionId = :originalId AND deletedAt IS NULL")
    suspend fun getReversalsForTransaction(userId: String, originalId: String): List<TransactionEntity>

    @Query("UPDATE transaction_sources SET deletedAt = :deletedAt, updatedAt = :deletedAt, syncState = 'PENDING' WHERE transactionId = :transactionId AND deletedAt IS NULL")
    suspend fun softDeleteSourcesForTransaction(transactionId: String, deletedAt: Long)

    @Query("DELETE FROM transactions WHERE userId = :userId AND isDemoData = 1")
    suspend fun deleteDemoTransactions(userId: String)
}

@Dao
interface LedgerDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertLedgerAccountIgnore(account: LedgerAccountEntity): Long

    @Query("SELECT * FROM ledger_accounts WHERE userId = :userId AND code = :code AND deletedAt IS NULL LIMIT 1")
    suspend fun getLedgerAccountByCode(userId: String, code: String): LedgerAccountEntity?

    @Query("SELECT * FROM ledger_accounts WHERE userId = :userId AND deletedAt IS NULL")
    suspend fun getAllLedgerAccounts(userId: String): List<LedgerAccountEntity>

    @Query("SELECT * FROM ledger_accounts WHERE userId = :userId AND syncState != 'SYNCED'")
    suspend fun getAllLedgerAccountsUnsynced(userId: String): List<LedgerAccountEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertJournalEntry(entry: JournalEntryEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertJournalLines(lines: List<JournalLineEntity>)

    @Query("SELECT * FROM journal_entries WHERE userId = :userId AND idempotencyKey = :idempotencyKey LIMIT 1")
    suspend fun getEntryByIdempotencyKey(userId: String, idempotencyKey: String): JournalEntryEntity?

    @Query("SELECT * FROM journal_entries WHERE transactionId = :transactionId AND deletedAt IS NULL")
    suspend fun getEntriesForTransaction(transactionId: String): List<JournalEntryEntity>

    @Query("SELECT * FROM journal_lines WHERE journalEntryId = :journalEntryId AND deletedAt IS NULL ORDER BY lineOrder ASC")
    suspend fun getLinesForEntry(journalEntryId: String): List<JournalLineEntity>

    @Query("SELECT * FROM journal_lines WHERE userId = :userId AND deletedAt IS NULL")
    suspend fun getAllLines(userId: String): List<JournalLineEntity>

    @Query("SELECT * FROM journal_lines WHERE userId = :userId AND syncState != 'SYNCED'")
    suspend fun getAllLinesUnsyncedIncludingDeleted(userId: String): List<JournalLineEntity>

    @Query("UPDATE journal_lines SET deletedAt = :deletedAt, updatedAt = :deletedAt, syncState = 'PENDING' WHERE journalEntryId IN (SELECT id FROM journal_entries WHERE transactionId = :transactionId AND deletedAt IS NULL) AND deletedAt IS NULL")
    suspend fun softDeleteLinesForTransaction(transactionId: String, deletedAt: Long)

    @Query("UPDATE journal_entries SET deletedAt = :deletedAt, updatedAt = :deletedAt, syncState = 'PENDING' WHERE transactionId = :transactionId AND deletedAt IS NULL")
    suspend fun softDeleteEntriesForTransaction(transactionId: String, deletedAt: Long)

    @Query("UPDATE journal_lines SET deletedAt = :deletedAt, updatedAt = :deletedAt, syncState = 'PENDING' WHERE journalEntryId = :entryId AND deletedAt IS NULL")
    suspend fun softDeleteLinesForEntry(entryId: String, deletedAt: Long)

    @Query("UPDATE journal_entries SET deletedAt = :deletedAt, updatedAt = :deletedAt, syncState = 'PENDING' WHERE id = :entryId AND deletedAt IS NULL")
    suspend fun softDeleteEntryById(entryId: String, deletedAt: Long)

    @Query("SELECT COALESCE(SUM(debitPaise), 0) FROM journal_lines WHERE ledgerAccountId = :ledgerAccountId AND deletedAt IS NULL")
    suspend fun sumDebitsForAccount(ledgerAccountId: String): Long

    @Query("SELECT COALESCE(SUM(creditPaise), 0) FROM journal_lines WHERE ledgerAccountId = :ledgerAccountId AND deletedAt IS NULL")
    suspend fun sumCreditsForAccount(ledgerAccountId: String): Long

    @Transaction
    suspend fun postBalancedJournalAtomically(
        entry: JournalEntryEntity,
        lines: List<JournalLineEntity>
    ) {
        val totalDebits = lines.sumOf { it.debitPaise }
        val totalCredits = lines.sumOf { it.creditPaise }
        require(lines.size >= 2) { "Journal entry must contain at least 2 lines" }
        require(totalDebits > 0L) { "Journal entry total must be positive" }
        require(totalDebits == totalCredits) {
            "Unbalanced journal entry: debits=$totalDebits credits=$totalCredits"
        }
        require(entry.totalDebitsPaise == totalDebits && entry.totalCreditsPaise == totalCredits) {
            "Entry totals mismatch line sums"
        }
        insertJournalEntry(entry)
        insertJournalLines(lines)
    }
}

@Dao
interface AuditDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(event: AuditEventEntity)

    @Query("SELECT * FROM audit_events WHERE userId = :userId ORDER BY createdAt DESC LIMIT :limit")
    fun observeRecent(userId: String, limit: Int = 100): Flow<List<AuditEventEntity>>
}
