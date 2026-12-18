package com.hisab360.app.data.repository

import androidx.room.withTransaction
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
import com.hisab360.app.core.database.RecurrenceFrequency
import com.hisab360.app.core.database.SyncState
import com.hisab360.app.core.database.TransactionType
import com.hisab360.app.core.database.UpiProviderType
import com.hisab360.app.core.database.VerificationStatus
import com.hisab360.app.core.database.entity.AccountEntity
import com.hisab360.app.core.database.entity.AccountPaymentAppEntity
import com.hisab360.app.core.database.entity.BudgetCategoryEntity
import com.hisab360.app.core.database.entity.BudgetEntity
import com.hisab360.app.core.database.entity.CardStatementEntity
import com.hisab360.app.core.database.entity.CardTransactionEntity
import com.hisab360.app.core.database.entity.CategoryEntity
import com.hisab360.app.core.database.entity.CreditCardEntity
import com.hisab360.app.core.database.entity.LoanEntity
import com.hisab360.app.core.database.entity.PaymentAppEntity
import com.hisab360.app.core.database.entity.RecurringTransactionEntity
import com.hisab360.app.core.database.entity.TransactionEntity
import com.hisab360.app.core.database.entity.TransactionSourceEntity
import com.hisab360.app.core.database.entity.UserEntity
import com.hisab360.app.core.security.SecurityPreferences
import com.hisab360.app.core.utilities.DateTimeUtils
import com.hisab360.app.core.utilities.UuidProvider
import com.hisab360.app.domain.accounting.DoubleEntryAccountingEngine
import com.hisab360.app.domain.accounting.DuplicateDetector
import com.hisab360.app.domain.accounting.LoanEmiCalculator
import com.hisab360.app.domain.accounting.PostingRequest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import java.time.YearMonth
import javax.inject.Inject
import javax.inject.Singleton

data class DashboardSummary(
    val totalAvailableBalancePaise: Long = 0L,
    val monthlyIncomePaise: Long = 0L,
    val monthlyExpensesPaise: Long = 0L,
    val monthlySurplusPaise: Long = 0L,
    val totalAssetsPaise: Long = 0L,
    val totalLiabilitiesPaise: Long = 0L,
    val netWorthPaise: Long = 0L,
    val monthlyEmiCommitmentPaise: Long = 0L,
    val totalLoanOutstandingPaise: Long = 0L,
    val totalCardOutstandingPaise: Long = 0L,
    val pendingReviewCount: Int = 0
)

@Singleton
class LedgerRepository @Inject constructor(
    private val db: HisabDatabase,
    private val accountingEngine: DoubleEntryAccountingEngine,
    private val prefs: SecurityPreferences
) {
    private val userDao = db.userDao()
    private val accountDao = db.accountDao()
    private val paymentAppDao = db.paymentAppDao()
    private val categoryDao = db.categoryDao()
    private val transactionDao = db.transactionDao()
    private val loanDao = db.loanDao()
    private val cardDao = db.creditCardDao()

    fun activeUserId(): String = prefs.getActiveUserId()
    fun observeActiveUserId(): StateFlow<String> = prefs.activeUserIdFlow
    fun deviceId(): String = prefs.getDeviceId()

    suspend fun ensureBootstrapped() {
        val userId = activeUserId()
        val now = DateTimeUtils.nowEpochMillis()
        if (userDao.getById(userId) == null) {
            userDao.upsert(
                UserEntity(
                    id = userId,
                    email = prefs.getUserEmail(),
                    displayName = prefs.getUserDisplayName().ifBlank { "Personal Profile" },
                    createdAt = now,
                    updatedAt = now
                )
            )
        }
        // Always ensure all default categories (including Bank Charges & Interest Expense) exist
        seedDefaultCategories(userId, now)
    }

    /**
     * Migrates local offline data owned by LOCAL_DEFAULT_USER_ID to the authenticated
     * Supabase user UUID so PostgreSQL Row Level Security (auth.uid() = user_id) succeeds.
     */
    suspend fun attachAuthenticatedUser(authUserId: String, email: String) {
        val previousUserId = activeUserId()
        val now = DateTimeUtils.nowEpochMillis()
        db.withTransaction {
            val existingNew = userDao.getById(authUserId)
            if (existingNew == null) {
                userDao.upsert(
                    UserEntity(
                        id = authUserId,
                        email = email,
                        displayName = prefs.getUserDisplayName().ifBlank { "Personal Profile" },
                        createdAt = now,
                        updatedAt = now,
                        syncState = SyncState.PENDING
                    )
                )
            }
            if (previousUserId != authUserId && previousUserId == SecurityPreferences.LOCAL_DEFAULT_USER_ID) {
                val sqlDb = db.openHelper.writableDatabase
                val tablesWithUserId = listOf(
                    "devices", "accounts", "payment_apps", "account_payment_apps",
                    "categories", "transactions", "transaction_sources",
                    "ledger_accounts", "journal_entries", "journal_lines",
                    "loans", "loan_installments", "loan_payments",
                    "credit_cards", "card_statements", "card_transactions",
                    "card_payments", "card_emi_plans", "card_emi_installments",
                    "budgets", "budget_categories", "recurring_transactions",
                    "reminders", "import_batches", "import_rows",
                    "sync_operations", "audit_events"
                )
                for (table in tablesWithUserId) {
                    sqlDb.execSQL(
                        "UPDATE OR IGNORE $table SET userId = ? WHERE userId = ?",
                        arrayOf<Any>(authUserId, previousUserId)
                    )
                }
                sqlDb.execSQL("DELETE FROM users WHERE id = ?", arrayOf<Any>(previousUserId))
            }
        }
        prefs.setActiveUserId(authUserId)
        prefs.setUserProfile(prefs.getUserDisplayName().ifBlank { "Personal Profile" }, email)
        if (categoryDao.getAllOnce(authUserId).isEmpty()) {
            seedDefaultCategories(authUserId, now)
        }
    }

    private suspend fun seedDefaultCategories(userId: String, now: Long) {
        val expenseCats = listOf(
            "Groceries" to 0xFF16A34AL,
            "Food" to 0xFFEA580CL,
            "Shopping" to 0xFF9333EAL,
            "Fuel" to 0xFF0284C7L,
            "Electricity" to 0xFFD97706L,
            "Internet" to 0xFF2563EBL,
            "Healthcare" to 0xFFDC2626L,
            "Travel" to 0xFF0D9488L,
            "Education" to 0xFF4F46E5L,
            "Entertainment" to 0xFFDB2777L,
            "Insurance" to 0xFF0E7490L,
            "Rent" to 0xFF7C3AEDL,
            "Bank Charges" to 0xFF475569L,
            "Interest Expense" to 0xFFB91C1CL,
            "EMI & Loan" to 0xFF334155L,
            "Credit Card Bill" to 0xFF1E3A5FL,
            "Other" to 0xFF64748BL
        ).map { (name, color) ->
            CategoryEntity(
                id = UuidProvider.newUuid(),
                userId = userId,
                name = name,
                kind = CategoryKind.EXPENSE,
                iconKey = name.lowercase(),
                colorHex = color,
                isDefault = true,
                createdAt = now,
                updatedAt = now
            )
        }

        val incomeCats = listOf(
            "Salary" to 0xFF16A34AL,
            "Business" to 0xFF10B981L,
            "Freelance" to 0xFF059669L,
            "Interest" to 0xFF0284C7L,
            "Dividend" to 0xFF0D9488L,
            "Refund" to 0xFF2563EBL,
            "Other Income" to 0xFF475569L
        ).map { (name, color) ->
            CategoryEntity(
                id = UuidProvider.newUuid(),
                userId = userId,
                name = name,
                kind = CategoryKind.INCOME,
                iconKey = name.lowercase(),
                colorHex = color,
                isDefault = true,
                createdAt = now,
                updatedAt = now
            )
        }

        categoryDao.insertAllIgnore(expenseCats + incomeCats)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeAccounts(): Flow<List<AccountEntity>> =
        observeActiveUserId().flatMapLatest { accountDao.observeAll(it) }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeActiveAccounts(): Flow<List<AccountEntity>> =
        observeActiveUserId().flatMapLatest { accountDao.observeByStatus(it, AccountStatus.ACTIVE) }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeTransactions(): Flow<List<TransactionEntity>> =
        observeActiveUserId().flatMapLatest { transactionDao.observeAll(it) }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observePendingReviewTransactions(): Flow<List<TransactionEntity>> =
        observeActiveUserId().flatMapLatest {
            transactionDao.observeByVerificationStatus(it, VerificationStatus.PENDING_REVIEW)
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeCategories(): Flow<List<CategoryEntity>> =
        observeActiveUserId().flatMapLatest { categoryDao.observeAll(it) }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observePaymentApps(): Flow<List<PaymentAppEntity>> =
        observeActiveUserId().flatMapLatest { paymentAppDao.observeApps(it) }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observePaymentAppLinks(): Flow<List<AccountPaymentAppEntity>> =
        observeActiveUserId().flatMapLatest { paymentAppDao.observeLinks(it) }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeDashboardSummary(
        yearMonth: YearMonth,
        accountFilterId: String? = null
    ): Flow<DashboardSummary> {
        val (startMillis, endMillis) = DateTimeUtils.monthBounds(yearMonth)
        return observeActiveUserId().flatMapLatest { userId ->
            combine(
                accountDao.observeAll(userId),
                transactionDao.observeAll(userId),
                loanDao.observeLoans(userId),
                cardDao.observeCards(userId)
            ) { accounts, txns, loans, cards ->
            val filteredAccounts = accounts.filter { acc ->
                acc.status == AccountStatus.ACTIVE &&
                    (if (accountFilterId == null) acc.includeInTotalBalance else acc.id == accountFilterId)
            }
            // Available balance derived from reconciled asset accounts
            val totalAvailableBalance = filteredAccounts.sumOf { it.reconciledBalancePaise }

            val monthTxns = txns.filter { txn ->
                txn.effectiveAt in startMillis..endMillis &&
                    txn.verificationStatus != VerificationStatus.REVERSED &&
                    txn.reversedTransactionId == null &&
                    (accountFilterId == null ||
                        txn.sourceAccountId == accountFilterId ||
                        txn.destinationAccountId == accountFilterId)
            }

            val monthlyIncome = monthTxns
                .filter { it.type == TransactionType.INCOME }
                .sumOf { it.amountPaise }

            val monthlyExpenses = monthTxns
                .filter { it.type == TransactionType.EXPENSE || it.type == TransactionType.CREDIT_CARD_PURCHASE }
                .sumOf { it.amountPaise }

            val monthlyRefunds = monthTxns
                .filter { it.type == TransactionType.REFUND }
                .sumOf { it.amountPaise }

            val netExpenses = (monthlyExpenses - monthlyRefunds).coerceAtLeast(0L)
            val monthlySurplus = monthlyIncome - netExpenses

            val activeLoans = loans.filter { it.status.name == "ACTIVE" }
            val monthlyEmi = activeLoans.sumOf { it.emiAmountPaise }
            val totalLoanOutstanding = activeLoans.sumOf { it.outstandingPrincipalPaise }
            val totalCardOutstanding = cards.filter { it.status.name == "ACTIVE" }.sumOf { it.outstandingPaise }
            val totalAssets = filteredAccounts.sumOf { it.currentBalancePaise }
            val totalLiabilities = if (accountFilterId == null) totalLoanOutstanding + totalCardOutstanding else 0L
            val netWorth = totalAssets - totalLiabilities
            val pendingReview = txns.count { it.verificationStatus == VerificationStatus.PENDING_REVIEW }

            DashboardSummary(
                totalAvailableBalancePaise = totalAvailableBalance,
                monthlyIncomePaise = monthlyIncome,
                monthlyExpensesPaise = netExpenses,
                monthlySurplusPaise = monthlySurplus,
                totalAssetsPaise = totalAssets,
                totalLiabilitiesPaise = totalLiabilities,
                netWorthPaise = netWorth,
                monthlyEmiCommitmentPaise = monthlyEmi,
                totalLoanOutstandingPaise = totalLoanOutstanding,
                totalCardOutstandingPaise = totalCardOutstanding,
                pendingReviewCount = pendingReview
            )
        }
        }
    }

    suspend fun createAccount(
        name: String,
        bankName: String,
        type: AccountType,
        maskedNumber: String,
        openingBalancePaise: Long,
        openingDateEpochMillis: Long,
        includeInTotalBalance: Boolean = true
    ): AccountEntity {
        val userId = activeUserId()
        val now = DateTimeUtils.nowEpochMillis()
        val account = AccountEntity(
            id = UuidProvider.newUuid(),
            userId = userId,
            name = name.trim(),
            bankName = bankName.trim(),
            type = type,
            maskedNumber = DateTimeUtils.maskAccountNumber(maskedNumber),
            openingBalancePaise = openingBalancePaise,
            openingDateEpochMillis = openingDateEpochMillis,
            currentBalancePaise = openingBalancePaise,
            reconciledBalancePaise = openingBalancePaise,
            lastReconciledAt = now,
            includeInTotalBalance = includeInTotalBalance,
            createdAt = now,
            updatedAt = now,
            syncState = SyncState.PENDING
        )
        accountDao.upsert(account)
        accountingEngine.postOpeningBalance(
            userId = userId,
            deviceId = deviceId(),
            accountId = account.id,
            accountName = account.name,
            openingBalancePaise = openingBalancePaise,
            openingDateEpochMillis = openingDateEpochMillis
        )
        return account
    }

    suspend fun updateAccountStatus(accountId: String, status: AccountStatus) {
        val existing = accountDao.getById(accountId) ?: return
        val now = DateTimeUtils.nowEpochMillis()
        accountDao.upsert(
            existing.copy(
                status = status,
                updatedAt = now,
                version = existing.version + 1,
                syncState = SyncState.PENDING
            )
        )
    }

    suspend fun updateAccountIncludeInNetWorth(accountId: String, includeInNetWorth: Boolean) {
        val existing = accountDao.getById(accountId) ?: return
        val now = DateTimeUtils.nowEpochMillis()
        accountDao.upsert(
            existing.copy(
                includeInTotalBalance = includeInNetWorth,
                updatedAt = now,
                version = existing.version + 1,
                syncState = SyncState.PENDING
            )
        )
    }

    suspend fun deleteAccount(accountId: String, reason: String = "User deleted account") {
        accountingEngine.deleteAccount(
            userId = activeUserId(),
            deviceId = deviceId(),
            accountId = accountId,
            reason = reason
        )
    }

    suspend fun deletePaymentApp(paymentAppId: String) {
        val now = DateTimeUtils.nowEpochMillis()
        paymentAppDao.softDeleteLinksForApp(paymentAppId, now)
        paymentAppDao.softDeleteApp(paymentAppId, now)
    }

    suspend fun reconcileAccount(accountId: String, actualStatementBalancePaise: Long) {
        val existing = accountDao.getById(accountId) ?: return
        val now = DateTimeUtils.nowEpochMillis()
        val diff = actualStatementBalancePaise - existing.currentBalancePaise
        if (diff != 0L) {
            val isPositive = diff > 0L
            recordTransaction(
                type = TransactionType.BALANCE_ADJUSTMENT,
                amountPaise = kotlin.math.abs(diff),
                sourceAccountId = if (!isPositive) accountId else null,
                destinationAccountId = if (isPositive) accountId else null,
                categoryName = "Balance Adjustment",
                merchant = existing.bankName.ifBlank { existing.name },
                description = "Statement reconciliation adjustment",
                effectiveAtMillis = now,
                paymentMethod = PaymentMethod.OTHER,
                captureSource = CaptureSource.MANUAL
            )
        }
        accountDao.markReconciled(accountId, now)
    }

    suspend fun addPaymentAppAndLink(
        provider: UpiProviderType,
        displayName: String,
        upiHandle: String,
        linkedAccountId: String
    ): PaymentAppEntity {
        val userId = activeUserId()
        val now = DateTimeUtils.nowEpochMillis()
        val app = PaymentAppEntity(
            id = UuidProvider.newUuid(),
            userId = userId,
            provider = provider,
            displayName = displayName.trim(),
            upiHandle = upiHandle.trim(),
            createdAt = now,
            updatedAt = now
        )
        paymentAppDao.upsertApp(app)
        paymentAppDao.upsertLink(
            AccountPaymentAppEntity(
                id = UuidProvider.newUuid(),
                userId = userId,
                accountId = linkedAccountId,
                paymentAppId = app.id,
                isDefaultForApp = true,
                createdAt = now,
                updatedAt = now
            )
        )
        return app
    }

    suspend fun linkUpiAppToAccount(paymentAppId: String, accountId: String) {
        val target = accountDao.getById(accountId)
            ?: throw IllegalArgumentException("Selected bank account does not exist")
        require(target.deletedAt == null && target.status == AccountStatus.ACTIVE) {
            "Cannot link UPI app to an archived or deleted account"
        }
        val userId = activeUserId()
        val now = DateTimeUtils.nowEpochMillis()
        val activeLinks = paymentAppDao.getLinksOnce(userId).filter { it.paymentAppId == paymentAppId }
        // Deactivate old default links to other accounts so the UPI app points cleanly to one primary account
        activeLinks.filter { it.accountId != accountId }.forEach { old ->
            paymentAppDao.unlink(paymentAppId, old.accountId, now)
        }
        val existingTarget = activeLinks.firstOrNull { it.accountId == accountId }
        val link = existingTarget?.copy(
            isDefaultForApp = true,
            deletedAt = null,
            updatedAt = now,
            syncState = SyncState.PENDING
        ) ?: AccountPaymentAppEntity(
            id = UuidProvider.newUuid(),
            userId = userId,
            accountId = accountId,
            paymentAppId = paymentAppId,
            isDefaultForApp = true,
            createdAt = now,
            updatedAt = now
        )
        paymentAppDao.upsertLink(link)
    }

    suspend fun addCustomCategory(name: String, kind: CategoryKind, colorHex: Long = 0xFF0E2744L): CategoryEntity {
        val userId = activeUserId()
        val now = DateTimeUtils.nowEpochMillis()
        val cat = CategoryEntity(
            id = UuidProvider.newUuid(),
            userId = userId,
            name = name.trim(),
            kind = kind,
            iconKey = name.trim().lowercase(),
            colorHex = colorHex,
            isDefault = false,
            createdAt = now,
            updatedAt = now
        )
        categoryDao.upsert(cat)
        return cat
    }

    suspend fun recordTransaction(
        type: TransactionType,
        amountPaise: Long,
        sourceAccountId: String? = null,
        destinationAccountId: String? = null,
        creditCardId: String? = null,
        loanId: String? = null,
        categoryName: String,
        merchant: String = "",
        description: String = "",
        effectiveAtMillis: Long = DateTimeUtils.nowEpochMillis(),
        paymentMethod: PaymentMethod = PaymentMethod.BANK_TRANSFER,
        upiAppId: String? = null,
        referenceNumber: String = "",
        captureSource: CaptureSource = CaptureSource.MANUAL,
        verificationStatus: VerificationStatus = VerificationStatus.VERIFIED,
        sourceFingerprint: String? = null,
        importBatchId: String? = null,
        rawSnippetRedacted: String = "",
        loanPrincipalPaise: Long = 0L,
        loanInterestPaise: Long = 0L,
        loanFeesPaise: Long = 0L,
        isRecurringInstance: Boolean = false,
        isDemoData: Boolean = false
    ): TransactionEntity {
        val userId = activeUserId()
        val now = DateTimeUtils.nowEpochMillis()
        val txnId = UuidProvider.newUuid()

        val txn = TransactionEntity(
            id = txnId,
            userId = userId,
            sourceAccountId = sourceAccountId,
            destinationAccountId = destinationAccountId,
            creditCardId = creditCardId,
            loanId = loanId,
            amountPaise = amountPaise,
            type = type,
            categoryName = categoryName,
            merchant = merchant.trim(),
            description = description.trim(),
            effectiveAt = effectiveAtMillis,
            paymentMethod = paymentMethod,
            upiAppId = upiAppId,
            referenceNumber = referenceNumber.trim(),
            captureSource = captureSource,
            verificationStatus = verificationStatus,
            isRecurringInstance = isRecurringInstance,
            isDemoData = isDemoData,
            createdAt = now,
            updatedAt = now
        )

        val posted = accountingEngine.postTransaction(
            PostingRequest(
                userId = userId,
                deviceId = deviceId(),
                transaction = txn,
                loanPrincipalPaise = loanPrincipalPaise,
                loanInterestPaise = loanInterestPaise,
                loanFeesPaise = loanFeesPaise
            )
        )

        val fingerprint = sourceFingerprint ?: DuplicateDetector.computeFingerprint(
            captureSource.name,
            txnId,
            amountPaise.toString(),
            effectiveAtMillis.toString()
        )
        transactionDao.insertSourceIgnore(
            TransactionSourceEntity(
                id = UuidProvider.newUuid(),
                userId = userId,
                transactionId = posted.id,
                captureSource = captureSource,
                sourceFingerprint = fingerprint,
                importBatchId = importBatchId,
                rawSnippetRedacted = rawSnippetRedacted,
                createdAt = now,
                updatedAt = now
            )
        )
        return posted
    }

    suspend fun verifyTransaction(transactionId: String) {
        transactionDao.updateVerificationStatus(
            transactionId,
            VerificationStatus.VERIFIED,
            DateTimeUtils.nowEpochMillis()
        )
    }

    suspend fun verifyAllPendingTransactions(): Int {
        return transactionDao.verifyAllPending(
            userId = activeUserId(),
            updatedAt = DateTimeUtils.nowEpochMillis()
        )
    }

    suspend fun reverseTransaction(transactionId: String, reason: String) {
        accountingEngine.reverseTransaction(
            userId = activeUserId(),
            deviceId = deviceId(),
            transactionId = transactionId,
            reason = reason.ifBlank { "User requested reversal" }
        )
    }

    suspend fun deleteTransaction(transactionId: String, reason: String = "User deleted transaction") {
        accountingEngine.deleteTransaction(
            userId = activeUserId(),
            deviceId = deviceId(),
            transactionId = transactionId,
            reason = reason.ifBlank { "User deleted transaction" }
        )
    }

    suspend fun editTransaction(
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
        reason: String = "User edited entry"
    ): TransactionEntity {
        return accountingEngine.editTransaction(
            userId = activeUserId(),
            deviceId = deviceId(),
            originalId = originalId,
            newAmountPaise = newAmountPaise,
            newType = newType,
            newSourceAccountId = newSourceAccountId,
            newDestinationAccountId = newDestinationAccountId,
            newCreditCardId = newCreditCardId,
            newCategoryName = newCategoryName,
            newMerchant = newMerchant,
            newDescription = newDescription,
            newReferenceNumber = newReferenceNumber,
            newEffectiveAtMillis = newEffectiveAtMillis,
            reason = reason
        )
    }

    suspend fun getTrialBalance(): Pair<Long, Long> = accountingEngine.getTrialBalanceSummary(activeUserId())

    suspend fun loadDemoData() {
        ensureBootstrapped()
        val userId = activeUserId()
        val now = DateTimeUtils.nowEpochMillis()
        if (prefs.isDemoDataLoaded()) return

        val hdfc = createAccount(
            name = "HDFC Salary (Demo)",
            bankName = "HDFC Bank",
            type = AccountType.SAVINGS,
            maskedNumber = "4821",
            openingBalancePaise = 12_500_000L, // ₹1,25,000
            openingDateEpochMillis = now - 25L * 86400_000L
        )
        val cash = createAccount(
            name = "Cash Wallet (Demo)",
            bankName = "Cash",
            type = AccountType.CASH,
            maskedNumber = "CASH",
            openingBalancePaise = 450_000L, // ₹4,500
            openingDateEpochMillis = now - 25L * 86400_000L
        )
        val gpay = addPaymentAppAndLink(
            provider = UpiProviderType.GOOGLE_PAY,
            displayName = "Google Pay (Demo)",
            upiHandle = "demo@okhdfcbank",
            linkedAccountId = hdfc.id
        )

        recordTransaction(
            type = TransactionType.INCOME,
            amountPaise = 9_500_000L, // ₹95,000
            destinationAccountId = hdfc.id,
            categoryName = "Salary",
            merchant = "Employer Payroll",
            description = "Monthly Salary Credit (Demo)",
            effectiveAtMillis = now - 10L * 86400_000L,
            paymentMethod = PaymentMethod.BANK_TRANSFER,
            isDemoData = true
        )
        recordTransaction(
            type = TransactionType.EXPENSE,
            amountPaise = 325_000L, // ₹3,250
            sourceAccountId = hdfc.id,
            categoryName = "Groceries",
            merchant = "DMart Ready",
            description = "Monthly groceries (Demo)",
            effectiveAtMillis = now - 5L * 86400_000L,
            paymentMethod = PaymentMethod.UPI,
            upiAppId = gpay.id,
            referenceNumber = "UPI432198765432",
            isDemoData = true
        )
        recordTransaction(
            type = TransactionType.TRANSFER,
            amountPaise = 500_000L, // ₹5,000 ATM withdrawal
            sourceAccountId = hdfc.id,
            destinationAccountId = cash.id,
            categoryName = "ATM Withdrawal",
            merchant = "HDFC ATM",
            description = "ATM cash withdrawal (Demo)",
            effectiveAtMillis = now - 3L * 86400_000L,
            paymentMethod = PaymentMethod.BANK_TRANSFER,
            isDemoData = true
        )

        // Demo Credit Card + Card Purchase + Monthly Statement
        val card = CreditCardEntity(
            id = UuidProvider.newUuid(),
            userId = userId,
            bankName = "HDFC Bank",
            nickname = "HDFC Millennia (Demo)",
            maskedNumber = DateTimeUtils.maskAccountNumber("7742"),
            creditLimitPaise = 15_000_000L, // ₹1,50,000
            outstandingPaise = 0L,
            billingCycleDay = 15,
            dueDayOfMonth = 5,
            status = CardStatus.ACTIVE,
            createdAt = now,
            updatedAt = now,
            syncState = SyncState.PENDING
        )
        cardDao.upsertCard(card)
        val cardPurchaseTxn = recordTransaction(
            type = TransactionType.CREDIT_CARD_PURCHASE,
            amountPaise = 249_900L, // ₹2,499
            creditCardId = card.id,
            categoryName = "Shopping",
            merchant = "Amazon India",
            description = "Online electronics order (Demo)",
            effectiveAtMillis = now - 2L * 86400_000L,
            paymentMethod = PaymentMethod.CREDIT_CARD,
            isDemoData = true
        )
        cardDao.insertCardTransaction(
            CardTransactionEntity(
                id = UuidProvider.newUuid(),
                userId = userId,
                creditCardId = card.id,
                transactionId = cardPurchaseTxn.id,
                amountPaise = 249_900L,
                isRefund = false,
                merchant = "Amazon India",
                transactionDateEpochMillis = now - 2L * 86400_000L,
                createdAt = now,
                updatedAt = now
            )
        )
        val todayDate = DateTimeUtils.todayIst()
        val stmtDate = todayDate.withDayOfMonth(15.coerceAtMost(todayDate.lengthOfMonth()))
        val dueDate = todayDate.plusMonths(1).withDayOfMonth(5)
        cardDao.upsertStatement(
            CardStatementEntity(
                id = UuidProvider.newUuid(),
                userId = userId,
                creditCardId = card.id,
                cycleStartEpochMillis = DateTimeUtils.toStartOfDayEpochMillis(stmtDate.minusMonths(1).plusDays(1)),
                cycleEndEpochMillis = DateTimeUtils.toEndOfDayEpochMillis(stmtDate),
                statementDateEpochMillis = DateTimeUtils.toStartOfDayEpochMillis(stmtDate),
                dueDateEpochMillis = DateTimeUtils.toStartOfDayEpochMillis(dueDate),
                totalDuePaise = 249_900L,
                minimumDuePaise = 25_000L,
                paidAmountPaise = 0L,
                isReconciled = false,
                createdAt = now,
                updatedAt = now
            )
        )

        // Demo Loan + EMI schedule
        val demoLoanId = UuidProvider.newUuid()
        val loanPrincipal = 40_000_000L // ₹4,00,000
        val loanEmi = LoanEmiCalculator.calculateMonthlyEmiPaise(
            principalPaise = loanPrincipal,
            annualRateBps = 925,
            tenureMonths = 24,
            rateType = InterestRateType.REDUCING_BALANCE
        )
        val demoLoan = LoanEntity(
            id = demoLoanId,
            userId = userId,
            name = "Car Loan (Demo)",
            lenderName = "Axis Bank",
            referenceNumber = "DEMO-LN-01",
            loanType = LoanType.VEHICLE,
            linkedBankAccountId = hdfc.id,
            originalPrincipalPaise = loanPrincipal,
            outstandingPrincipalPaise = loanPrincipal,
            interestRateBps = 925,
            rateType = InterestRateType.REDUCING_BALANCE,
            startDateEpochMillis = DateTimeUtils.toStartOfDayEpochMillis(todayDate.minusDays(10)),
            tenureMonths = 24,
            emiAmountPaise = loanEmi,
            dueDayOfMonth = 5,
            status = LoanStatus.ACTIVE,
            createdAt = now,
            updatedAt = now,
            syncState = SyncState.PENDING
        )
        val loanSchedule = LoanEmiCalculator.generateSchedule(
            userId = userId,
            loanId = demoLoanId,
            principalPaise = loanPrincipal,
            annualRateBps = 925,
            tenureMonths = 24,
            rateType = InterestRateType.REDUCING_BALANCE,
            startDate = todayDate.minusDays(10),
            dueDayOfMonth = 5,
            overrideEmiPaise = loanEmi,
            nowMillis = now
        )
        loanDao.saveLoanWithSchedule(demoLoan, loanSchedule)

        // Demo Recurring Rule
        val nextMonthDate = YearMonth.from(todayDate).plusMonths(1).atDay(1)
        db.recurringDao().upsert(
            RecurringTransactionEntity(
                id = UuidProvider.newUuid(),
                userId = userId,
                title = "House Rent (Demo)",
                type = TransactionType.EXPENSE,
                amountPaise = 1_800_000L, // ₹18,000
                sourceAccountId = hdfc.id,
                categoryName = "Rent",
                paymentMethod = PaymentMethod.BANK_TRANSFER,
                frequency = RecurrenceFrequency.MONTHLY,
                nextDueDateEpochMillis = DateTimeUtils.toStartOfDayEpochMillis(nextMonthDate),
                autoPost = true,
                isActive = true,
                createdAt = now,
                updatedAt = now,
                syncState = SyncState.PENDING
            )
        )

        // Demo Budget (only if current month has no user budget)
        val currentYmKey = DateTimeUtils.currentYearMonthIst().toString()
        val budgetDao = db.budgetDao()
        if (budgetDao.getBudgetForMonthOnce(userId, currentYmKey) == null) {
            val demoBudgetId = UuidProvider.newUuid()
            budgetDao.upsertBudget(
                BudgetEntity(
                    id = demoBudgetId,
                    userId = userId,
                    yearMonth = currentYmKey,
                    overallLimitPaise = 3_500_000L, // ₹35,000
                    alertThresholdPercent = 80,
                    isRecurring = true,
                    createdAt = now,
                    updatedAt = now,
                    syncState = SyncState.PENDING
                )
            )
            listOf("Groceries" to 800_000L, "Food" to 600_000L, "Shopping" to 700_000L).forEach { (catName, lim) ->
                budgetDao.upsertBudgetCategory(
                    BudgetCategoryEntity(
                        id = UuidProvider.newUuid(),
                        userId = userId,
                        budgetId = demoBudgetId,
                        categoryName = catName,
                        limitPaise = lim,
                        createdAt = now,
                        updatedAt = now
                    )
                )
            }
            prefs.setDemoBudgetId(demoBudgetId)
        }

        prefs.setDemoDataLoaded(true)
    }

    suspend fun removeDemoData() {
        val userId = activeUserId()
        val now = DateTimeUtils.nowEpochMillis()
        val demoTxns = transactionDao.getAllOnce(userId).filter { it.isDemoData }
        demoTxns.forEach { txn ->
            runCatching { deleteTransaction(txn.id, "Removed demo data") }
        }
        accountDao.getAllOnce(userId)
            .filter { it.name.contains("(Demo)", ignoreCase = true) }
            .forEach { acc ->
                runCatching { deleteAccount(acc.id, "Removed demo data") }
            }
        paymentAppDao.getAppsOnce(userId)
            .filter { it.displayName.contains("(Demo)", ignoreCase = true) }
            .forEach { app ->
                deletePaymentApp(app.id)
            }
        cardDao.getCardsOnce(userId)
            .filter { it.nickname.contains("(Demo)", ignoreCase = true) || it.bankName.contains("(Demo)", ignoreCase = true) }
            .forEach { card ->
                cardDao.softDeleteStatementsForCard(card.id, now)
                cardDao.softDeleteCardTransactionsForCard(card.id, now)
                cardDao.softDeleteCard(card.id, now)
            }
        loanDao.getLoansOnce(userId)
            .filter { it.name.contains("(Demo)", ignoreCase = true) || it.referenceNumber.startsWith("DEMO-") }
            .forEach { loan ->
                loanDao.softDeleteInstallmentsForLoan(loan.id, now)
                loanDao.softDeleteLoan(loan.id, now)
            }
        db.recurringDao().getAllOnce(userId)
            .filter { it.title.contains("(Demo)", ignoreCase = true) }
            .forEach { rec ->
                db.recurringDao().upsert(
                    rec.copy(isActive = false, deletedAt = now, updatedAt = now, syncState = SyncState.PENDING)
                )
            }
        val demoBudgetId = prefs.getDemoBudgetId()
        if (demoBudgetId.isNotBlank()) {
            db.openHelper.writableDatabase.execSQL(
                "UPDATE budget_categories SET deletedAt = ?, updatedAt = ? WHERE budgetId = ? AND deletedAt IS NULL",
                arrayOf<Any>(now, now, demoBudgetId)
            )
            db.openHelper.writableDatabase.execSQL(
                "UPDATE budgets SET deletedAt = ?, updatedAt = ?, syncState = 'PENDING' WHERE id = ? AND deletedAt IS NULL",
                arrayOf<Any>(now, now, demoBudgetId)
            )
            prefs.setDemoBudgetId(null)
        }
        prefs.setDemoDataLoaded(false)
    }
}
