package com.hisab360.app.domain.validation

import com.hisab360.app.core.database.TransactionType
import com.hisab360.app.core.utilities.MoneyFormatter

sealed class ValidationResult {
    data object Valid : ValidationResult()
    data class Invalid(val message: String) : ValidationResult()
}

object TransactionValidator {

    fun validateAmountInput(rawAmount: String): Pair<Long?, String?> {
        val paise = MoneyFormatter.parseToPaise(rawAmount)
        return when {
            rawAmount.isBlank() -> null to "Enter an amount"
            paise == null -> null to "Enter a valid numeric amount"
            paise <= 0L -> null to "Amount must be greater than ₹0.00"
            paise > 1_000_000_000_00L -> null to "Amount exceeds maximum supported limit"
            else -> paise to null
        }
    }

    fun validateTransaction(
        type: TransactionType,
        amountPaise: Long?,
        sourceAccountId: String?,
        destinationAccountId: String?,
        creditCardId: String?,
        loanId: String?,
        categoryName: String
    ): ValidationResult {
        if (amountPaise == null || amountPaise <= 0L) {
            return ValidationResult.Invalid("Amount must be greater than ₹0.00")
        }
        if (categoryName.isBlank()) {
            return ValidationResult.Invalid("Select or enter a category")
        }
        return when (type) {
            TransactionType.INCOME -> {
                if (destinationAccountId.isNullOrBlank()) {
                    ValidationResult.Invalid("Select a destination bank or cash account")
                } else ValidationResult.Valid
            }
            TransactionType.EXPENSE -> {
                if (sourceAccountId.isNullOrBlank() && creditCardId.isNullOrBlank()) {
                    ValidationResult.Invalid("Select a source account or credit card")
                } else ValidationResult.Valid
            }
            TransactionType.TRANSFER -> {
                when {
                    sourceAccountId.isNullOrBlank() || destinationAccountId.isNullOrBlank() ->
                        ValidationResult.Invalid("Select both source and destination accounts")
                    sourceAccountId == destinationAccountId ->
                        ValidationResult.Invalid("Source and destination accounts must be different")
                    else -> ValidationResult.Valid
                }
            }
            TransactionType.REFUND -> {
                if (destinationAccountId.isNullOrBlank() && sourceAccountId.isNullOrBlank() && creditCardId.isNullOrBlank()) {
                    ValidationResult.Invalid("Select the account or card receiving the refund")
                } else ValidationResult.Valid
            }
            TransactionType.CREDIT_CARD_PURCHASE -> {
                if (creditCardId.isNullOrBlank()) {
                    ValidationResult.Invalid("Select a credit card")
                } else ValidationResult.Valid
            }
            TransactionType.CREDIT_CARD_PAYMENT -> {
                when {
                    sourceAccountId.isNullOrBlank() -> ValidationResult.Invalid("Select source bank account")
                    creditCardId.isNullOrBlank() -> ValidationResult.Invalid("Select credit card to pay")
                    else -> ValidationResult.Valid
                }
            }
            TransactionType.LOAN_DISBURSEMENT -> {
                when {
                    destinationAccountId.isNullOrBlank() -> ValidationResult.Invalid("Select receiving account")
                    loanId.isNullOrBlank() -> ValidationResult.Invalid("Select loan")
                    else -> ValidationResult.Valid
                }
            }
            TransactionType.LOAN_PAYMENT -> {
                when {
                    sourceAccountId.isNullOrBlank() -> ValidationResult.Invalid("Select payment bank account")
                    loanId.isNullOrBlank() -> ValidationResult.Invalid("Select loan")
                    else -> ValidationResult.Valid
                }
            }
            TransactionType.BALANCE_ADJUSTMENT -> {
                if (sourceAccountId.isNullOrBlank() && destinationAccountId.isNullOrBlank()) {
                    ValidationResult.Invalid("Select account to adjust")
                } else ValidationResult.Valid
            }
        }
    }
}
