package com.hisab360.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.hisab360.app.core.database.AccountType
import com.hisab360.app.core.database.CaptureSource
import com.hisab360.app.core.database.HisabDatabase
import com.hisab360.app.core.database.InterestRateType
import com.hisab360.app.core.database.LoanType
import com.hisab360.app.core.database.PaymentMethod
import com.hisab360.app.core.database.TransactionType
import com.hisab360.app.core.security.KeystoreCryptoManager
import com.hisab360.app.core.security.SecurityPreferences
import com.hisab360.app.core.sync.BackupManager
import com.hisab360.app.data.repository.BudgetRepository
import com.hisab360.app.data.repository.CreditCardRepository
import com.hisab360.app.data.repository.LedgerRepository
import com.hisab360.app.data.repository.LoanRepository
import com.hisab360.app.data.repository.RecurringRepository
import com.hisab360.app.domain.accounting.DoubleEntryAccountingEngine
import com.hisab360.app.domain.accounting.DuplicateConfidence
import com.hisab360.app.domain.accounting.DuplicateDetector
import com.hisab360.app.feature.reports.ReportExporter
import com.hisab360.app.feature.reports.ReportsRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import java.time.YearMonth

@RunWith(RobolectricTestRunner::class)
class AccountingAndDatabaseTest {

    private lateinit var context: Context
    private lateinit var db: HisabDatabase
    private lateinit var prefs: SecurityPreferences
    private lateinit var engine: DoubleEntryAccountingEngine
    private lateinit var ledgerRepo: LedgerRepository
    private lateinit var loanRepo: LoanRepository
    private lateinit var cardRepo: CreditCardRepository
    private lateinit var budgetRepo: BudgetRepository
    private lateinit var reportsRepo: ReportsRepository
    private lateinit var duplicateDetector: DuplicateDetector

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, HisabDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        prefs = SecurityPreferences(context, KeystoreCryptoManager())
        engine = DoubleEntryAccountingEngine(db)
        ledgerRepo = LedgerRepository(db, engine, prefs)
        loanRepo = LoanRepository(db, ledgerRepo)
        cardRepo = CreditCardRepository(db, ledgerRepo, engine)
        budgetRepo = BudgetRepository(db, ledgerRepo)
        reportsRepo = ReportsRepository(db, ledgerRepo, budgetRepo)
        duplicateDetector = DuplicateDetector(db.transactionDao())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun enforcesDoubleEntryBalanceAcrossAllFinancialFlows() = runBlocking {
        ledgerRepo.ensureBootstrapped()
        val now = System.currentTimeMillis()

        // 1. Opening balances
        val bank = ledgerRepo.createAccount("HDFC", "HDFC", AccountType.SAVINGS, "4821", 10_000_000L, now)
        val cash = ledgerRepo.createAccount("Cash", "Cash", AccountType.CASH, "", 200_000L, now)

        // 2. Income (+₹50,000)
        ledgerRepo.recordTransaction(
            type = TransactionType.INCOME,
            amountPaise = 5_000_000L,
            destinationAccountId = bank.id,
            categoryName = "Salary",
            merchant = "Employer",
            effectiveAtMillis = now
        )

        // 3. Expense (-₹2,500)
        val expTxn = ledgerRepo.recordTransaction(
            type = TransactionType.EXPENSE,
            amountPaise = 250_000L,
            sourceAccountId = bank.id,
            categoryName = "Groceries",
            merchant = "DMart",
            referenceNumber = "UTR555666777",
            effectiveAtMillis = now
        )

        // 4. Transfer / ATM withdrawal (₹3,000) - must NOT count as expense!
        ledgerRepo.recordTransaction(
            type = TransactionType.TRANSFER,
            amountPaise = 300_000L,
            sourceAccountId = bank.id,
            destinationAccountId = cash.id,
            categoryName = "ATM Withdrawal",
            effectiveAtMillis = now
        )

        // 5. Credit card purchase (₹10,000) + Card bill payment (₹4,000) + Card EMI conversion (₹6,000)
        val card = cardRepo.addCard("ICICI", "Amazon ICICI", "9012", 20_000_000L, 20, 5)
        val cardTxn = cardRepo.recordCardPurchase(card.id, 1_000_000L, "Shopping", "Amazon", effectiveAtMillis = now)
        cardRepo.recordCardPayment(card.id, bank.id, 400_000L, paymentDateMillis = now)
        cardRepo.convertPurchaseToCardEmi(card.id, cardTxn.id, "Laptop EMI", 600_000L, 1200, 19_900L, 6, LocalDate.now())

        // 6. Loan disbursement + EMI payment
        val loan = loanRepo.createLoan(
            name = "Personal Loan",
            lenderName = "HDFC",
            referenceNumber = "LN123",
            loanType = LoanType.PERSONAL,
            linkedBankAccountId = bank.id,
            principalPaise = 12_000_000L,
            interestRateBps = 1200,
            rateType = InterestRateType.REDUCING_BALANCE,
            startDate = LocalDate.now(),
            tenureMonths = 12,
            dueDayOfMonth = 5,
            recordDisbursementToAccount = true
        )
        loanRepo.recordEmiPayment(loan.id, bank.id, loan.emiAmountPaise, paymentDateMillis = now)

        // 7. Reversal of expense
        ledgerRepo.reverseTransaction(expTxn.id, "Duplicate test reversal")

        // Verify Trial Balance invariant: Debits == Credits!
        val (totalDebits, totalCredits) = ledgerRepo.getTrialBalance()
        assertTrue(totalDebits > 0L)
        assertEquals(totalDebits, totalCredits)

        // Verify Credit Card bill payment did NOT double-count as an expense in dashboard summary!
        val summary = ledgerRepo.observeDashboardSummary(YearMonth.now()).first()
        // Gross expenses: ₹2,500 (reversed) + ₹10,000 (card purchase) - ₹2,500 (reversal refund) = ₹10,000
        // Note: card payment ₹4,000 and transfer ₹3,000 are NOT included in expenses!
        assertEquals(1_000_000L, summary.monthlyExpensesPaise)
        assertEquals(5_000_000L, summary.monthlyIncomePaise)
    }

    @Test
    fun detectsExactAndAmbiguousDuplicates() = runBlocking {
        ledgerRepo.ensureBootstrapped()
        val now = System.currentTimeMillis()
        val bank = ledgerRepo.createAccount("SBI", "SBI", AccountType.SAVINGS, "1111", 5_000_000L, now)

        ledgerRepo.recordTransaction(
            type = TransactionType.EXPENSE,
            amountPaise = 150_000L,
            sourceAccountId = bank.id,
            categoryName = "Food",
            merchant = "Swiggy",
            referenceNumber = "UPI987654321",
            captureSource = CaptureSource.MANUAL,
            paymentMethod = PaymentMethod.UPI,
            effectiveAtMillis = now,
            sourceFingerprint = "manual_fp_1"
        )

        val exactRef = duplicateDetector.assessCandidate(
            userId = ledgerRepo.activeUserId(),
            sourceFingerprint = "sms_fp_new",
            amountPaise = 150_000L,
            effectiveAtMillis = now + 1000L,
            isCredit = false,
            referenceNumber = "UPI987654321",
            merchant = "Swiggy",
            accountId = bank.id,
            creditCardId = null
        )
        assertEquals(DuplicateConfidence.EXACT_REFERENCE_MATCH, exactRef.confidence)

        val ambiguous = duplicateDetector.assessCandidate(
            userId = ledgerRepo.activeUserId(),
            sourceFingerprint = "csv_fp_new",
            amountPaise = 150_000L,
            effectiveAtMillis = now + 3600_000L,
            isCredit = false,
            referenceNumber = "",
            merchant = "Swiggy Order",
            accountId = bank.id,
            creditCardId = null
        )
        assertEquals(DuplicateConfidence.AMBIGUOUS_CANDIDATE, ambiguous.confidence)
    }

    @Test
    fun computesBudgetsAndExportsCsvXlsxReports() = runBlocking {
        ledgerRepo.ensureBootstrapped()
        val now = System.currentTimeMillis()
        val ym = YearMonth.now()
        val bank = ledgerRepo.createAccount("Axis", "Axis", AccountType.SAVINGS, "2222", 5_000_000L, now)

        ledgerRepo.recordTransaction(
            type = TransactionType.EXPENSE,
            amountPaise = 900_000L,
            sourceAccountId = bank.id,
            categoryName = "Groceries",
            merchant = "BigBasket",
            effectiveAtMillis = now
        )
        budgetRepo.saveMonthlyBudget(
            yearMonth = ym,
            overallLimitPaise = 1_000_000L,
            alertThresholdPercent = 80,
            categoryLimits = mapOf("Groceries" to 800_000L)
        )

        val budget = budgetRepo.observeMonthlyBudgetOverview(ym).first()!!
        assertEquals(90, budget.utilizationPercent)
        assertTrue(budget.isOverThreshold)
        assertTrue(budget.categoryProgress.first().isExceeded)

        val report = reportsRepo.observeReport(ym).first()
        val exporter = ReportExporter(context)
        val csv = exporter.exportCsv(report)
        val xlsx = exporter.exportXlsx(report)
        assertTrue(csv.exists() && csv.readText().contains("BigBasket"))
        assertTrue(xlsx.exists() && xlsx.length() > 100L)

        // Verify updating the same month's budget category reuses ID without duplicates
        budgetRepo.saveMonthlyBudget(
            yearMonth = ym,
            overallLimitPaise = 1_200_000L,
            alertThresholdPercent = 80,
            categoryLimits = mapOf("Groceries" to 950_000L)
        )
        val updatedBudget = budgetRepo.observeMonthlyBudgetOverview(ym).first()!!
        assertEquals(1, updatedBudget.categoryProgress.size)
        assertEquals(950_000L, updatedBudget.categoryProgress.first().limitPaise)
    }

    @Test
    fun balanceAdjustmentAndDemoCleanupPreserveLedgerIntegrity() = runBlocking {
        ledgerRepo.ensureBootstrapped()
        val now = System.currentTimeMillis()
        val bank = ledgerRepo.createAccount("Kotak", "Kotak", AccountType.SAVINGS, "3333", 1_000_000L, now)

        // Positive adjustment (+₹250)
        ledgerRepo.recordTransaction(
            type = TransactionType.BALANCE_ADJUSTMENT,
            amountPaise = 25_000L,
            destinationAccountId = bank.id,
            categoryName = "Balance Adjustment",
            effectiveAtMillis = now
        )
        // Negative adjustment (-₹100)
        ledgerRepo.recordTransaction(
            type = TransactionType.BALANCE_ADJUSTMENT,
            amountPaise = 10_000L,
            sourceAccountId = bank.id,
            categoryName = "Balance Adjustment",
            effectiveAtMillis = now
        )
        assertEquals(1_015_000L, db.accountDao().getById(bank.id)!!.currentBalancePaise)

        ledgerRepo.loadDemoData()
        assertTrue(ledgerRepo.observeActiveAccounts().first().any { it.name.endsWith("(Demo)") })
        ledgerRepo.removeDemoData()
        assertTrue(ledgerRepo.observeActiveAccounts().first().none { it.name.endsWith("(Demo)") })

        val (debits, credits) = ledgerRepo.getTrialBalance()
        assertEquals(debits, credits)
    }

    @Test
    fun upiAccountLinkPersistsAcrossRepeatedUpsertsAndAccountSwitch() = runBlocking {
        ledgerRepo.ensureBootstrapped()
        val now = System.currentTimeMillis()
        val hdfc = ledgerRepo.createAccount("HDFC Salary", "HDFC", AccountType.SAVINGS, "4821", 5_000_000L, now)
        val icici = ledgerRepo.createAccount("ICICI Savings", "ICICI", AccountType.SAVINGS, "9001", 2_000_000L, now)

        val gpay = ledgerRepo.addPaymentAppAndLink(
            provider = com.hisab360.app.core.database.UpiProviderType.GOOGLE_PAY,
            displayName = "Google Pay",
            upiHandle = "user@okhdfcbank",
            linkedAccountId = hdfc.id
        )

        // Simulate repeated parent updates/sync pulls via @Upsert (must NOT cascade-delete child link!)
        db.accountDao().upsert(
            hdfc.copy(
                currentBalancePaise = 4_850_000L,
                reconciledBalancePaise = 4_850_000L,
                updatedAt = now + 1000L
            )
        )
        db.paymentAppDao().upsertApp(gpay.copy(displayName = "GPay Updated", updatedAt = now + 2000L))

        val linksAfterUpsert = ledgerRepo.observePaymentAppLinks().first()
        assertEquals(1, linksAfterUpsert.count { it.paymentAppId == gpay.id && it.accountId == hdfc.id })

        // Switch linked account via repository helper and confirm persistence & no double counting
        ledgerRepo.linkUpiAppToAccount(gpay.id, icici.id)
        val linksAfterSwitch = ledgerRepo.observePaymentAppLinks().first()
        assertEquals(icici.id, linksAfterSwitch.first { it.paymentAppId == gpay.id }.accountId)

        val summary = ledgerRepo.observeDashboardSummary(YearMonth.now()).first()
        assertEquals(6_850_000L, summary.totalAvailableBalancePaise)
        assertEquals(6_850_000L, summary.totalAssetsPaise)
    }

    @Test
    fun editTransactionAndReversalsPreserveLedgerAndReports() = runBlocking {
        ledgerRepo.ensureBootstrapped()
        val now = System.currentTimeMillis()
        val bank = ledgerRepo.createAccount("Main Bank", "HDFC", AccountType.SAVINGS, "1234", 1_000_000L, now)
        val cash = ledgerRepo.createAccount("Cash", "Cash", AccountType.CASH, "", 100_000L, now)

        val salary = ledgerRepo.recordTransaction(
            type = TransactionType.INCOME,
            amountPaise = 500_000L,
            destinationAccountId = bank.id,
            categoryName = "Salary",
            merchant = "Acme Corp",
            effectiveAtMillis = now
        )
        val spend = ledgerRepo.recordTransaction(
            type = TransactionType.EXPENSE,
            amountPaise = 100_000L,
            sourceAccountId = bank.id,
            categoryName = "Food",
            merchant = "Cafe",
            effectiveAtMillis = now
        )

        // Metadata-only edit should keep original ID and not alter account balance
        val metaEdited = ledgerRepo.editTransaction(
            originalId = spend.id,
            newAmountPaise = 100_000L,
            newType = TransactionType.EXPENSE,
            newSourceAccountId = bank.id,
            newDestinationAccountId = null,
            newCreditCardId = null,
            newCategoryName = "Food",
            newMerchant = "Cafe Coffee Day",
            newDescription = "Team coffee",
            newReferenceNumber = "REF-100",
            newEffectiveAtMillis = now
        )
        assertEquals(spend.id, metaEdited.id)
        assertEquals("Cafe Coffee Day", db.transactionDao().getById(spend.id)!!.merchant)
        assertEquals(1_400_000L, db.accountDao().getById(bank.id)!!.currentBalancePaise)

        // Financial edit reverses old ₹1,000 and posts new ₹1,500
        val amountEdited = ledgerRepo.editTransaction(
            originalId = spend.id,
            newAmountPaise = 150_000L,
            newType = TransactionType.EXPENSE,
            newSourceAccountId = bank.id,
            newDestinationAccountId = null,
            newCreditCardId = null,
            newCategoryName = "Food",
            newMerchant = "Cafe Coffee Day",
            newDescription = "Corrected bill",
            newReferenceNumber = "REF-100",
            newEffectiveAtMillis = now
        )
        assertTrue(amountEdited.id != spend.id)
        assertEquals(1_350_000L, db.accountDao().getById(bank.id)!!.currentBalancePaise)

        // ATM withdrawal (₹2,000) is TRANSFER and must not count as expense
        ledgerRepo.recordTransaction(
            type = TransactionType.TRANSFER,
            amountPaise = 200_000L,
            sourceAccountId = bank.id,
            destinationAccountId = cash.id,
            categoryName = "Cash Withdrawal (ATM)",
            effectiveAtMillis = now
        )

        // Reversal of INCOME keeps INCOME type (does not turn into REFUND)
        ledgerRepo.reverseTransaction(salary.id, "Payroll correction")
        val reversedSalary = db.transactionDao().getAllOnce(ledgerRepo.activeUserId())
            .first { it.reversedTransactionId == salary.id }
        assertEquals(TransactionType.INCOME, reversedSalary.type)
        assertEquals(salary.id, reversedSalary.reversedTransactionId)

        val (debits, credits) = ledgerRepo.getTrialBalance()
        assertEquals(debits, credits)

        val ym = YearMonth.now()
        val summary = ledgerRepo.observeDashboardSummary(ym).first()
        val report = reportsRepo.observeReport(ym).first()
        assertEquals(summary.monthlyIncomePaise, report.incomePaise)
        assertEquals(summary.monthlyExpensesPaise, report.expensePaise)
        assertEquals(summary.monthlySurplusPaise, report.netSavingsPaise)
        assertEquals(0L, summary.monthlyIncomePaise)
        assertEquals(150_000L, summary.monthlyExpensesPaise)
    }

    @Test
    fun netWorthToggleAndCashWalletInclusionAreExact() = runBlocking {
        ledgerRepo.ensureBootstrapped()
        val now = System.currentTimeMillis()
        val bank = ledgerRepo.createAccount("HDFC Salary", "HDFC", AccountType.SAVINGS, "4821", 10_000_000L, now)
        val cash = ledgerRepo.createAccount("Cash Wallet", "Cash", AccountType.CASH, "", 450_000L, now)
        val wallet = ledgerRepo.createAccount("Excluded Wallet", "Wallet", AccountType.WALLET, "", 200_000L, now, includeInTotalBalance = false)

        val summary1 = ledgerRepo.observeDashboardSummary(YearMonth.now()).first()
        assertEquals(10_450_000L, summary1.totalAvailableBalancePaise)
        assertEquals(10_450_000L, summary1.netWorthPaise)

        // Toggle cash wallet out of Net Worth, and excluded wallet into Net Worth
        ledgerRepo.updateAccountIncludeInNetWorth(cash.id, false)
        ledgerRepo.updateAccountIncludeInNetWorth(wallet.id, true)
        val summary2 = ledgerRepo.observeDashboardSummary(YearMonth.now()).first()
        assertEquals(10_200_000L, summary2.totalAvailableBalancePaise)
        assertEquals(10_200_000L, summary2.netWorthPaise)

        // Toggle cash back in
        ledgerRepo.updateAccountIncludeInNetWorth(cash.id, true)
        val summary3 = ledgerRepo.observeDashboardSummary(YearMonth.now()).first()
        assertEquals(10_650_000L, summary3.totalAvailableBalancePaise)
        assertEquals(10_650_000L, summary3.netWorthPaise)
        assertTrue(bank.includeInNetWorth)
    }

    @Test
    fun recurringTransactionsAutoPostOncePerMonthAndKeepDebitsEqualCredits() = runBlocking {
        ledgerRepo.ensureBootstrapped()
        val today = LocalDate.now()
        val now = System.currentTimeMillis()
        val recurringRepo = RecurringRepository(db, ledgerRepo, cardRepo)
        val bank = ledgerRepo.createAccount("HDFC", "HDFC", AccountType.SAVINGS, "4821", 10_000_000L, now)
        val cash = ledgerRepo.createAccount("Cash", "Cash", AccountType.CASH, "", 500_000L, now)

        // Normal expense + transfer
        ledgerRepo.recordTransaction(
            type = TransactionType.EXPENSE,
            amountPaise = 100_000L,
            sourceAccountId = bank.id,
            categoryName = "Groceries",
            merchant = "DMart",
            effectiveAtMillis = now
        )
        ledgerRepo.recordTransaction(
            type = TransactionType.TRANSFER,
            amountPaise = 200_000L,
            sourceAccountId = bank.id,
            destinationAccountId = cash.id,
            categoryName = "ATM Withdrawal",
            effectiveAtMillis = now
        )

        // Due recurring expense on today's day-of-month
        val rule = recurringRepo.createMonthlyRecurring(
            title = "House Rent",
            type = TransactionType.EXPENSE,
            amountPaise = 1_500_000L,
            sourceAccountId = bank.id,
            categoryName = "Rent",
            paymentMethod = PaymentMethod.AUTO_DEBIT,
            dayOfMonth = today.dayOfMonth
        )

        val postedFirst = recurringRepo.processDueRecurringTransactions(today)
        assertEquals(1, postedFirst)

        // Running again on the same day or same month must not duplicate
        val postedSecond = recurringRepo.processDueRecurringTransactions(today)
        assertEquals(0, postedSecond)
        assertFalse(recurringRepo.postSingleOccurrence(rule.id, YearMonth.from(today)))

        val txns = ledgerRepo.observeTransactions().first()
        assertEquals(1, txns.count { it.isRecurringInstance && it.merchant == "House Rent" })

        val (debits, credits) = ledgerRepo.getTrialBalance()
        assertTrue(debits > 0L)
        assertEquals(debits, credits)
    }

    @Test
    fun bulkApproveAllAndSmartBudgetSuggestionAndLocalBackupWork() = runBlocking {
        ledgerRepo.ensureBootstrapped()
        val now = System.currentTimeMillis()
        val currentYm = YearMonth.now()
        val prevYm = currentYm.minusMonths(1)
        val prevDateMillis = com.hisab360.app.core.utilities.DateTimeUtils.toStartOfDayEpochMillis(prevYm.atDay(10))

        val bank = ledgerRepo.createAccount("SBI", "SBI", AccountType.SAVINGS, "1234", 5_000_000L, prevDateMillis)

        // No previous month spending yet -> null
        assertNull(budgetRepo.suggestBudgetFromPreviousMonth(currentYm))

        // Add previous month spending
        ledgerRepo.recordTransaction(
            type = TransactionType.EXPENSE,
            amountPaise = 300_000L,
            sourceAccountId = bank.id,
            categoryName = "Food",
            merchant = "Swiggy",
            effectiveAtMillis = prevDateMillis
        )
        ledgerRepo.recordTransaction(
            type = TransactionType.EXPENSE,
            amountPaise = 700_000L,
            sourceAccountId = bank.id,
            categoryName = "Groceries",
            merchant = "DMart",
            effectiveAtMillis = prevDateMillis
        )

        val suggestion = budgetRepo.suggestBudgetFromPreviousMonth(currentYm)
        assertNotNull(suggestion)
        assertEquals(1_000_000L, suggestion!!.overallLimitPaise)
        assertEquals(300_000L, suggestion.categoryLimits["Food"])
        assertEquals(700_000L, suggestion.categoryLimits["Groceries"])

        // Pending review bulk approval
        ledgerRepo.recordTransaction(
            type = TransactionType.EXPENSE,
            amountPaise = 50_000L,
            sourceAccountId = bank.id,
            categoryName = "Travel",
            merchant = "Uber",
            captureSource = CaptureSource.SMS,
            verificationStatus = com.hisab360.app.core.database.VerificationStatus.PENDING_REVIEW,
            effectiveAtMillis = now
        )
        ledgerRepo.recordTransaction(
            type = TransactionType.EXPENSE,
            amountPaise = 75_000L,
            sourceAccountId = bank.id,
            categoryName = "Food",
            merchant = "Zomato",
            captureSource = CaptureSource.SMS,
            verificationStatus = com.hisab360.app.core.database.VerificationStatus.PENDING_REVIEW,
            effectiveAtMillis = now
        )
        assertEquals(2, ledgerRepo.observePendingReviewTransactions().first().size)
        val approvedCount = ledgerRepo.verifyAllPendingTransactions()
        assertEquals(2, approvedCount)
        assertEquals(0, ledgerRepo.observePendingReviewTransactions().first().size)

        // Weekly auto-backup defaults ON and writes local JSON backup
        assertTrue(prefs.weeklyAutoBackupEnabled.value)
        val backupMgr = BackupManager(context, db, prefs)
        val backupFile = backupMgr.writeLocalAutoBackup()
        assertTrue(backupFile.exists() && backupFile.readText().contains("DMart"))
        assertTrue(prefs.getLastBackupTimestamp() > 0L)
    }

    @Test
    fun reversesCloudPulledTransactionWithoutLocalJournalEntry() = runBlocking {
        ledgerRepo.ensureBootstrapped()
        val now = System.currentTimeMillis()
        val bank = ledgerRepo.createAccount("HDFC", "HDFC", AccountType.SAVINGS, "4821", 1_000_000L, now)

        // Simulate a transaction pulled from cloud sync (no local journal_entry row)
        val syncedTxn = com.hisab360.app.core.database.entity.TransactionEntity(
            id = "cloud-txn-1",
            userId = ledgerRepo.activeUserId(),
            sourceAccountId = bank.id,
            amountPaise = 25_000L,
            type = TransactionType.EXPENSE,
            categoryName = "Food",
            merchant = "Cloud Cafe",
            effectiveAt = now,
            createdAt = now,
            updatedAt = now
        )
        db.transactionDao().upsert(syncedTxn)

        ledgerRepo.reverseTransaction(syncedTxn.id, "Reverse cloud entry")
        val after = db.transactionDao().getById(syncedTxn.id)!!
        assertEquals(com.hisab360.app.core.database.VerificationStatus.REVERSED, after.verificationStatus)
        assertEquals(1_025_000L, db.accountDao().getById(bank.id)!!.currentBalancePaise)

        val (debits, credits) = ledgerRepo.getTrialBalance()
        assertTrue(debits > 0L)
        assertEquals(debits, credits)
    }

    @Test
    fun deletesTransactionAndPreservesBalancedLedgerAndAccountBalance() = runBlocking {
        ledgerRepo.ensureBootstrapped()
        val now = System.currentTimeMillis()
        val bank = ledgerRepo.createAccount("HDFC", "HDFC", AccountType.SAVINGS, "4821", 1_000_000L, now)

        val expTxn = ledgerRepo.recordTransaction(
            type = TransactionType.EXPENSE,
            amountPaise = 45_000L,
            sourceAccountId = bank.id,
            categoryName = "Groceries",
            merchant = "Local Mart",
            effectiveAtMillis = now
        )
        assertEquals(955_000L, db.accountDao().getById(bank.id)!!.currentBalancePaise)

        ledgerRepo.deleteTransaction(expTxn.id, "Removed duplicate")
        assertNull(db.transactionDao().getById(expTxn.id))
        assertEquals(1_000_000L, db.accountDao().getById(bank.id)!!.currentBalancePaise)
        assertTrue(ledgerRepo.observeTransactions().first().none { it.id == expTxn.id })

        // Legacy reversed pair cleanup must not alter account balance twice and must stay balanced
        val legacyExp = ledgerRepo.recordTransaction(
            type = TransactionType.EXPENSE,
            amountPaise = 30_000L,
            sourceAccountId = bank.id,
            categoryName = "Food",
            merchant = "Old Cafe",
            effectiveAtMillis = now
        )
        ledgerRepo.reverseTransaction(legacyExp.id, "Legacy reversal")
        assertEquals(1_000_000L, db.accountDao().getById(bank.id)!!.currentBalancePaise)

        ledgerRepo.deleteTransaction(legacyExp.id, "Clean legacy pair")
        assertNull(db.transactionDao().getById(legacyExp.id))
        assertEquals(1_000_000L, db.accountDao().getById(bank.id)!!.currentBalancePaise)
        assertTrue(ledgerRepo.observeTransactions().first().none { it.reversedTransactionId == legacyExp.id })

        val (debits, credits) = ledgerRepo.getTrialBalance()
        assertEquals(debits, credits)
    }

    @Test
    fun deleteAccountAndComprehensiveDemoCleanupLeaveTombstonesAndBalancedLedger() = runBlocking {
        ledgerRepo.ensureBootstrapped()
        val now = System.currentTimeMillis()
        val realBank = ledgerRepo.createAccount("Real Bank", "SBI", AccountType.SAVINGS, "1111", 500_000L, now)
        ledgerRepo.recordTransaction(
            type = TransactionType.EXPENSE,
            amountPaise = 20_000L,
            sourceAccountId = realBank.id,
            categoryName = "Food",
            merchant = "Real Diner",
            effectiveAtMillis = now
        )

        ledgerRepo.loadDemoData()
        assertTrue(cardRepo.observeCards().first().any { it.nickname.contains("(Demo)") })
        assertTrue(loanRepo.observeLoans().first().any { it.name.contains("(Demo)") })
        assertTrue(db.recurringDao().getAllOnce(ledgerRepo.activeUserId()).any { it.title.contains("(Demo)") })

        ledgerRepo.removeDemoData()
        assertTrue(ledgerRepo.observeAccounts().first().none { it.name.contains("(Demo)") })
        assertTrue(cardRepo.observeCards().first().none { it.nickname.contains("(Demo)") })
        assertTrue(loanRepo.observeLoans().first().none { it.name.contains("(Demo)") })
        assertTrue(cardRepo.observeUnpaidStatements().first().isEmpty())
        assertTrue(loanRepo.observeUpcomingInstallments().first().isEmpty())
        assertTrue(db.recurringDao().getAllOnce(ledgerRepo.activeUserId()).none { it.title.contains("(Demo)") })

        // Verify soft-deleted demo accounts appear in getUnsyncedIncludingDeleted for cloud tombstone push
        assertTrue(db.accountDao().getUnsyncedIncludingDeleted(ledgerRepo.activeUserId()).any { it.deletedAt != null && it.name.contains("(Demo)") })

        // Delete real account directly
        ledgerRepo.deleteAccount(realBank.id)
        assertNull(db.accountDao().getById(realBank.id))

        val (debits, credits) = ledgerRepo.getTrialBalance()
        assertEquals(debits, credits)
    }

    @Test
    fun smsRecorderSafelyHandlesUnmatchedCardAtmEmiAndAutoAddsCleanDebit() = runBlocking {
        ledgerRepo.ensureBootstrapped()
        val now = System.currentTimeMillis()
        val bank = ledgerRepo.createAccount("SBI", "SBI", AccountType.SAVINGS, "3596", 1_000_000L, now)
        val accounts = listOf(bank)

        // 1. Unmatched Credit Card SMS must NOT throw "Card purchase requires creditCardId"
        val cardSms = com.hisab360.app.feature.sms.BankSmsParser.parse(
            "HDFCBK",
            "INR 1,200.00 spent on Credit Card XX9999 at AMAZON PAY on 18-12-2026."
        )!!
        val r1 = com.hisab360.app.feature.sms.SmsTransactionRecorder.recordParsedSms(
            parsed = cardSms,
            timestampMillis = now,
            userId = ledgerRepo.activeUserId(),
            accounts = accounts,
            cards = emptyList(),
            loans = emptyList(),
            prefs = prefs,
            ledgerRepository = ledgerRepo,
            duplicateDetector = duplicateDetector
        )
        assertTrue(r1 is com.hisab360.app.feature.sms.SmsRecordOutcome.Recorded)

        // 2. ATM withdrawal SMS without a Cash Wallet must NOT crash Transfer
        val atmSms = com.hisab360.app.feature.sms.BankSmsParser.parse(
            "SBIBNK",
            "Rs. 2,000.00 withdrawn at SBI ATM from A/c XX3596 on 18-12-2026. Ref ATM998877."
        )!!
        val r2 = com.hisab360.app.feature.sms.SmsTransactionRecorder.recordParsedSms(
            parsed = atmSms,
            timestampMillis = now + 1000L,
            userId = ledgerRepo.activeUserId(),
            accounts = accounts,
            cards = emptyList(),
            loans = emptyList(),
            prefs = prefs,
            ledgerRepository = ledgerRepo,
            duplicateDetector = duplicateDetector
        )
        assertTrue(r2 is com.hisab360.app.feature.sms.SmsRecordOutcome.Recorded)

        // 3. EMI debit SMS without a configured loan must NOT crash Loan Payment
        val emiSms = com.hisab360.app.feature.sms.BankSmsParser.parse(
            "HDFCBK",
            "Rs. 3,500.00 debited from A/c XX3596 towards Bajaj Finserv EMI on 18-12-2026. Ref EMI112233."
        )!!
        val r3 = com.hisab360.app.feature.sms.SmsTransactionRecorder.recordParsedSms(
            parsed = emiSms,
            timestampMillis = now + 2000L,
            userId = ledgerRepo.activeUserId(),
            accounts = accounts,
            cards = emptyList(),
            loans = emptyList(),
            prefs = prefs,
            ledgerRepository = ledgerRepo,
            duplicateDetector = duplicateDetector
        )
        assertTrue(r3 is com.hisab360.app.feature.sms.SmsRecordOutcome.Recorded)

        // 4. Clean UPI debit auto-adds directly as VERIFIED
        val upiSms = com.hisab360.app.feature.sms.BankSmsParser.parse(
            "SBIBNK",
            "Rs. 250.00 debited from A/c XX3596 to VPA swiggy@icici via UPI. Ref 435198234112."
        )!!
        val r4 = com.hisab360.app.feature.sms.SmsTransactionRecorder.recordParsedSms(
            parsed = upiSms,
            timestampMillis = now + 3000L,
            userId = ledgerRepo.activeUserId(),
            accounts = accounts,
            cards = emptyList(),
            loans = emptyList(),
            prefs = prefs,
            ledgerRepository = ledgerRepo,
            duplicateDetector = duplicateDetector
        )
        assertEquals(
            com.hisab360.app.feature.sms.SmsRecordOutcome.Recorded(com.hisab360.app.core.database.VerificationStatus.VERIFIED),
            r4
        )

        val (debits, credits) = ledgerRepo.getTrialBalance()
        assertEquals(debits, credits)
    }
}
