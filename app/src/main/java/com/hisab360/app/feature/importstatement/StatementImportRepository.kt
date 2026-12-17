package com.hisab360.app.feature.importstatement

import com.hisab360.app.core.database.CaptureSource
import com.hisab360.app.core.database.HisabDatabase
import com.hisab360.app.core.database.ImportRowStatus
import com.hisab360.app.core.database.ImportStatus
import com.hisab360.app.core.database.PaymentMethod
import com.hisab360.app.core.database.TransactionType
import com.hisab360.app.core.database.VerificationStatus
import com.hisab360.app.core.database.entity.ImportBatchEntity
import com.hisab360.app.core.database.entity.ImportRowEntity
import com.hisab360.app.core.utilities.DateTimeUtils
import com.hisab360.app.core.utilities.UuidProvider
import com.hisab360.app.data.repository.LedgerRepository
import com.hisab360.app.domain.accounting.DuplicateAssessment
import com.hisab360.app.domain.accounting.DuplicateConfidence
import com.hisab360.app.domain.accounting.DuplicateDetector
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import javax.inject.Inject
import javax.inject.Singleton

data class StagedImportRow(
    val normalized: NormalizedStatementRow,
    val rowHash: String,
    val duplicateAssessment: DuplicateAssessment,
    val selectedForImport: Boolean,
    val categoryOverride: String
)

data class ImportCommitSummary(
    val batchId: String,
    val importedCount: Int,
    val duplicateCount: Int,
    val skippedCount: Int
)

@Singleton
class StatementImportRepository @Inject constructor(
    private val db: HisabDatabase,
    private val ledgerRepository: LedgerRepository,
    private val duplicateDetector: DuplicateDetector
) {
    private val importDao = db.importDao()

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeBatches(): Flow<List<ImportBatchEntity>> =
        ledgerRepository.observeActiveUserId().flatMapLatest { importDao.observeBatches(it) }

    suspend fun stageRowsForReview(
        table: ParsedStatementTable,
        mapping: ColumnMapping,
        targetAccountId: String?,
        targetCreditCardId: String?
    ): List<StagedImportRow> {
        val userId = ledgerRepository.activeUserId()
        val normalized = StatementParser.normalizeRows(table, mapping)
        val staged = mutableListOf<StagedImportRow>()

        for (row in normalized) {
            val epoch = DateTimeUtils.toStartOfDayEpochMillis(row.date)
            val rowHash = DuplicateDetector.computeFingerprint(
                targetAccountId ?: targetCreditCardId ?: "",
                row.date.toString(),
                row.amountPaise.toString(),
                row.isCredit.toString(),
                row.narration,
                row.referenceNumber
            )

            val alreadyImportedInBatch = importDao.isRowHashImported(userId, rowHash)
            val assessment = if (alreadyImportedInBatch) {
                DuplicateAssessment(
                    confidence = DuplicateConfidence.EXACT_SOURCE_FINGERPRINT,
                    reason = "Already imported in a previous batch"
                )
            } else {
                duplicateDetector.assessCandidate(
                    userId = userId,
                    sourceFingerprint = rowHash,
                    amountPaise = row.amountPaise,
                    effectiveAtMillis = epoch,
                    isCredit = row.isCredit,
                    referenceNumber = row.referenceNumber,
                    merchant = row.narration,
                    accountId = targetAccountId,
                    creditCardId = targetCreditCardId
                )
            }

            val autoSelect = assessment.confidence == DuplicateConfidence.NONE
            staged += StagedImportRow(
                normalized = row,
                rowHash = rowHash,
                duplicateAssessment = assessment,
                selectedForImport = autoSelect,
                categoryOverride = row.suggestedCategory
            )
        }
        return staged
    }

    suspend fun commitImport(
        fileName: String,
        format: CaptureSource,
        bankPreset: String,
        targetAccountId: String?,
        targetCreditCardId: String?,
        stagedRows: List<StagedImportRow>
    ): ImportCommitSummary {
        val userId = ledgerRepository.activeUserId()
        val now = DateTimeUtils.nowEpochMillis()
        val batchId = UuidProvider.newUuid()

        var importedCount = 0
        var duplicateCount = 0
        var skippedCount = 0
        val rowEntities = mutableListOf<ImportRowEntity>()

        for (item in stagedRows) {
            val row = item.normalized
            val effectiveMillis = DateTimeUtils.toStartOfDayEpochMillis(row.date)

            val status = if (item.selectedForImport) {
                val txnType = when {
                    targetCreditCardId != null && !row.isCredit -> TransactionType.CREDIT_CARD_PURCHASE
                    targetCreditCardId != null && row.isCredit -> TransactionType.REFUND
                    row.isCredit -> TransactionType.INCOME
                    else -> TransactionType.EXPENSE
                }
                val verification = if (item.duplicateAssessment.confidence == DuplicateConfidence.AMBIGUOUS_CANDIDATE) {
                    VerificationStatus.PENDING_REVIEW
                } else {
                    VerificationStatus.VERIFIED
                }

                ledgerRepository.recordTransaction(
                    type = txnType,
                    amountPaise = row.amountPaise,
                    sourceAccountId = if (!row.isCredit && targetCreditCardId == null) targetAccountId else null,
                    destinationAccountId = if (row.isCredit && targetCreditCardId == null) targetAccountId else null,
                    creditCardId = targetCreditCardId,
                    categoryName = item.categoryOverride,
                    merchant = row.narration.take(64),
                    description = "Imported from $fileName",
                    effectiveAtMillis = effectiveMillis,
                    paymentMethod = if (targetCreditCardId != null) PaymentMethod.CREDIT_CARD else PaymentMethod.BANK_TRANSFER,
                    referenceNumber = row.referenceNumber,
                    captureSource = format,
                    verificationStatus = verification,
                    sourceFingerprint = item.rowHash,
                    importBatchId = batchId
                )
                importedCount++
                ImportRowStatus.IMPORTED
            } else if (item.duplicateAssessment.confidence != DuplicateConfidence.NONE) {
                duplicateCount++
                ImportRowStatus.MATCHED_DUPLICATE
            } else {
                skippedCount++
                ImportRowStatus.SKIPPED
            }

            rowEntities += ImportRowEntity(
                id = UuidProvider.newUuid(),
                userId = userId,
                batchId = batchId,
                rowIndex = row.rowIndex,
                effectiveDateEpochMillis = effectiveMillis,
                amountPaise = row.amountPaise,
                isCredit = row.isCredit,
                merchantOrNarration = row.narration,
                referenceNumber = row.referenceNumber,
                suggestedCategory = item.categoryOverride,
                runningBalancePaise = row.runningBalancePaise,
                rowHash = item.rowHash,
                status = status,
                matchedTransactionId = item.duplicateAssessment.matchedTransaction?.id,
                createdAt = now,
                updatedAt = now
            )
        }

        importDao.upsertBatch(
            ImportBatchEntity(
                id = batchId,
                userId = userId,
                fileName = fileName,
                fileFormat = format,
                targetAccountId = targetAccountId,
                targetCreditCardId = targetCreditCardId,
                bankParserKey = bankPreset,
                totalRows = stagedRows.size,
                importedRows = importedCount,
                duplicateRows = duplicateCount,
                skippedRows = skippedCount,
                status = ImportStatus.COMPLETED,
                createdAt = now,
                updatedAt = now
            )
        )
        importDao.insertRows(rowEntities)

        return ImportCommitSummary(
            batchId = batchId,
            importedCount = importedCount,
            duplicateCount = duplicateCount,
            skippedCount = skippedCount
        )
    }
}
