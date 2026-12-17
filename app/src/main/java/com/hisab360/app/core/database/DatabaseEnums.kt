package com.hisab360.app.core.database

import androidx.room.TypeConverter

enum class SyncState {
    LOCAL_ONLY,
    PENDING,
    SYNCED,
    CONFLICT,
    FAILED
}

enum class AccountType {
    SAVINGS,
    CURRENT,
    CASH,
    WALLET,
    OTHER
}

enum class AccountStatus {
    ACTIVE,
    ARCHIVED,
    CLOSED
}

enum class UpiProviderType {
    GOOGLE_PAY,
    PHONEPE,
    PAYTM,
    BHIM,
    AMAZON_PAY,
    OTHER
}

enum class TransactionType {
    INCOME,
    EXPENSE,
    TRANSFER,
    REFUND,
    LOAN_DISBURSEMENT,
    LOAN_PAYMENT,
    CREDIT_CARD_PURCHASE,
    CREDIT_CARD_PAYMENT,
    BALANCE_ADJUSTMENT
}

enum class PaymentMethod {
    BANK_TRANSFER,
    UPI,
    CASH,
    DEBIT_CARD,
    CREDIT_CARD,
    AUTO_DEBIT,
    CHEQUE,
    OTHER
}

enum class CaptureSource {
    MANUAL,
    SMS,
    CSV,
    XLSX,
    PDF,
    SYSTEM
}

enum class VerificationStatus {
    VERIFIED,
    PENDING_REVIEW,
    FLAGGED_DUPLICATE,
    REVERSED
}

enum class LedgerAccountType {
    ASSET,
    LIABILITY,
    INCOME,
    EXPENSE,
    EQUITY
}

enum class LoanType {
    HOME,
    PERSONAL,
    VEHICLE,
    EDUCATION,
    CONSUMER,
    OTHER
}

enum class InterestRateType {
    REDUCING_BALANCE,
    FIXED_FLAT,
    ZERO_INTEREST
}

enum class LoanStatus {
    ACTIVE,
    CLOSED,
    FORECLOSED,
    DEFAULTED
}

enum class InstallmentStatus {
    PENDING,
    PAID,
    PARTIALLY_PAID,
    OVERDUE,
    WAIVED
}

enum class CardStatus {
    ACTIVE,
    BLOCKED,
    CLOSED
}

enum class CardEmiStatus {
    ACTIVE,
    CLOSED,
    FORECLOSED
}

enum class CategoryKind {
    EXPENSE,
    INCOME,
    TRANSFER,
    SYSTEM
}

enum class RecurrenceFrequency {
    DAILY,
    WEEKLY,
    MONTHLY,
    QUARTERLY,
    YEARLY
}

enum class ReminderType {
    LOAN_EMI,
    CARD_BILL,
    RECURRING_BILL,
    BUDGET_ALERT,
    UNVERIFIED_TXN,
    SYNC_FAILURE
}

enum class ImportStatus {
    STAGED,
    COMPLETED,
    FAILED,
    CANCELLED
}

enum class ImportRowStatus {
    PENDING,
    MATCHED_DUPLICATE,
    AMBIGUOUS_DUPLICATE,
    IMPORTED,
    SKIPPED
}

enum class SyncOpType {
    UPSERT,
    SOFT_DELETE
}

class DatabaseConverters {
    @TypeConverter fun fromSyncState(v: SyncState): String = v.name
    @TypeConverter fun toSyncState(v: String): SyncState = SyncState.valueOf(v)

    @TypeConverter fun fromAccountType(v: AccountType): String = v.name
    @TypeConverter fun toAccountType(v: String): AccountType = AccountType.valueOf(v)

    @TypeConverter fun fromAccountStatus(v: AccountStatus): String = v.name
    @TypeConverter fun toAccountStatus(v: String): AccountStatus = AccountStatus.valueOf(v)

    @TypeConverter fun fromUpiProvider(v: UpiProviderType): String = v.name
    @TypeConverter fun toUpiProvider(v: String): UpiProviderType = UpiProviderType.valueOf(v)

    @TypeConverter fun fromTransactionType(v: TransactionType): String = v.name
    @TypeConverter fun toTransactionType(v: String): TransactionType = TransactionType.valueOf(v)

    @TypeConverter fun fromPaymentMethod(v: PaymentMethod): String = v.name
    @TypeConverter fun toPaymentMethod(v: String): PaymentMethod = PaymentMethod.valueOf(v)

    @TypeConverter fun fromCaptureSource(v: CaptureSource): String = v.name
    @TypeConverter fun toCaptureSource(v: String): CaptureSource = CaptureSource.valueOf(v)

    @TypeConverter fun fromVerificationStatus(v: VerificationStatus): String = v.name
    @TypeConverter fun toVerificationStatus(v: String): VerificationStatus = VerificationStatus.valueOf(v)

    @TypeConverter fun fromLedgerAccountType(v: LedgerAccountType): String = v.name
    @TypeConverter fun toLedgerAccountType(v: String): LedgerAccountType = LedgerAccountType.valueOf(v)

    @TypeConverter fun fromLoanType(v: LoanType): String = v.name
    @TypeConverter fun toLoanType(v: String): LoanType = LoanType.valueOf(v)

    @TypeConverter fun fromInterestRateType(v: InterestRateType): String = v.name
    @TypeConverter fun toInterestRateType(v: String): InterestRateType = InterestRateType.valueOf(v)

    @TypeConverter fun fromLoanStatus(v: LoanStatus): String = v.name
    @TypeConverter fun toLoanStatus(v: String): LoanStatus = LoanStatus.valueOf(v)

    @TypeConverter fun fromInstallmentStatus(v: InstallmentStatus): String = v.name
    @TypeConverter fun toInstallmentStatus(v: String): InstallmentStatus = InstallmentStatus.valueOf(v)

    @TypeConverter fun fromCardStatus(v: CardStatus): String = v.name
    @TypeConverter fun toCardStatus(v: String): CardStatus = CardStatus.valueOf(v)

    @TypeConverter fun fromCardEmiStatus(v: CardEmiStatus): String = v.name
    @TypeConverter fun toCardEmiStatus(v: String): CardEmiStatus = CardEmiStatus.valueOf(v)

    @TypeConverter fun fromCategoryKind(v: CategoryKind): String = v.name
    @TypeConverter fun toCategoryKind(v: String): CategoryKind = CategoryKind.valueOf(v)

    @TypeConverter fun fromRecurrenceFrequency(v: RecurrenceFrequency): String = v.name
    @TypeConverter fun toRecurrenceFrequency(v: String): RecurrenceFrequency = RecurrenceFrequency.valueOf(v)

    @TypeConverter fun fromReminderType(v: ReminderType): String = v.name
    @TypeConverter fun toReminderType(v: String): ReminderType = ReminderType.valueOf(v)

    @TypeConverter fun fromImportStatus(v: ImportStatus): String = v.name
    @TypeConverter fun toImportStatus(v: String): ImportStatus = ImportStatus.valueOf(v)

    @TypeConverter fun fromImportRowStatus(v: ImportRowStatus): String = v.name
    @TypeConverter fun toImportRowStatus(v: String): ImportRowStatus = ImportRowStatus.valueOf(v)

    @TypeConverter fun fromSyncOpType(v: SyncOpType): String = v.name
    @TypeConverter fun toSyncOpType(v: String): SyncOpType = SyncOpType.valueOf(v)
}
