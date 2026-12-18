package com.hisab360.app.feature.sms

import com.hisab360.app.core.database.PaymentMethod
import com.hisab360.app.core.database.TransactionType
import com.hisab360.app.core.utilities.MoneyFormatter
import java.util.Locale

enum class SmsDirection {
    DEBIT,
    CREDIT,
    CARD_PURCHASE,
    ATM_WITHDRAWAL,
    EMI_DEBIT,
    REFUND
}

data class ParsedSmsTransaction(
    val bankHint: String,
    val direction: SmsDirection,
    val transactionType: TransactionType,
    val amountPaise: Long,
    val maskedLast4: String,
    val merchant: String,
    val referenceNumber: String,
    val paymentMethod: PaymentMethod,
    val suggestedCategory: String,
    val isAmbiguous: Boolean,
    val redactedSnippet: String
)

object CategorySuggester {
    fun suggest(merchantOrNarration: String, isCredit: Boolean): String {
        val text = merchantOrNarration.lowercase(Locale.ENGLISH)
        if (isCredit) {
            return when {
                text.contains("salary") || text.contains("payroll") -> "Salary"
                text.contains("interest") -> "Interest"
                text.contains("dividend") -> "Dividend"
                text.contains("refund") || text.contains("reversal") -> "Refund"
                else -> "Other Income"
            }
        }
        return when {
            listOf("swiggy", "zomato", "domino", "kfc", "mcdonald", "cafe", "restaurant", "starbucks", "bakery")
                .any { text.contains(it) } -> "Food"
            listOf("dmart", "bigbasket", "blinkit", "zepto", "instamart", "jiomart", "grocery", "supermarket", "milk")
                .any { text.contains(it) } -> "Groceries"
            listOf("iocl", "bpcl", "hpcl", "petrol", "diesel", "fuel", "shell", "indian oil")
                .any { text.contains(it) } -> "Fuel"
            listOf("bescom", "msedcl", "tatapower", "adani elec", "electricity", "power", "eb bill")
                .any { text.contains(it) } -> "Electricity"
            listOf("jio", "airtel", "vodafone", "vi ", "bsnl", "act fibernet", "broadband", "internet", "recharge")
                .any { text.contains(it) } -> "Internet"
            listOf("apollo", "pharmeasy", "1mg", "medplus", "hospital", "clinic", "pharmacy", "diagnostic")
                .any { text.contains(it) } -> "Healthcare"
            listOf("uber", "ola", "rapido", "irctc", "indigo", "vistara", "air india", "makemytrip", "metro", "fastag", "toll")
                .any { text.contains(it) } -> "Travel"
            listOf("amazon", "flipkart", "myntra", "ajio", "nykaa", "meesho", "mall", "store")
                .any { text.contains(it) } -> "Shopping"
            listOf("netflix", "spotify", "hotstar", "prime video", "bookmyshow", "pvr", "inox", "cinema")
                .any { text.contains(it) } -> "Entertainment"
            listOf("lic", "insurance", "policybazaar", "acko", "hdfc ergo", "icici lombard")
                .any { text.contains(it) } -> "Insurance"
            listOf("rent", "nobroker", "housing", "landlord")
                .any { text.contains(it) } -> "Rent"
            listOf("school", "college", "tuition", "udemy", "coursera", "fees", "byju")
                .any { text.contains(it) } -> "Education"
            listOf("emi", "loan", "bajaj finserv", "nach", "ecs")
                .any { text.contains(it) } -> "EMI & Loan"
            else -> "Other"
        }
    }
}

object BankSmsParser {

    private val OTP_KEYWORDS = listOf(
        "otp", "one time password", "one-time password", "verification code",
        "do not share", "valid for", "passcode", "cvv", "secret code", "login code"
    )

    private val AMOUNT_REGEX = Regex(
        """(?:INR|Rs\.?|₹)\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)""",
        RegexOption.IGNORE_CASE
    )
    private val ACCOUNT_LAST4_REGEX = Regex(
        """(?:a/c|acct|account|card|xx|x{2,}|ending\s*with)\s*(?:no\.?\s*)?(?:xx+|[*]+)?(\d{4})""",
        RegexOption.IGNORE_CASE
    )
    private val UTR_REF_REGEX = Regex(
        """(?:utr|ref(?:\s*no\.?)?|rrn|txn\s*id|upi\s*ref)[:\s#-]*([A-Z0-9]{6,22})""",
        RegexOption.IGNORE_CASE
    )
    private val MERCHANT_REGEX = Regex(
        """(?:at|to|towards|info[:\s]*|vpa\s+|merchant\s+)([A-Za-z0-9@._\- &]{3,40})""",
        RegexOption.IGNORE_CASE
    )

    fun isSenderAllowed(sender: String, enabledSenderIds: Set<String>): Boolean {
        if (enabledSenderIds.isEmpty()) return false
        val upperSender = sender.uppercase(Locale.ENGLISH)
        return enabledSenderIds.any { ruleId ->
            val token = ruleId.trim().uppercase(Locale.ENGLISH)
            if (token.isEmpty()) return@any false
            if (token == "UPI") {
                listOf("UPI", "GPAY", "PHONEPE", "PAYTM", "BHIM", "NPCI").any { upperSender.contains(it) }
            } else {
                upperSender.contains(token)
            }
        }
    }

    fun parseIfAllowed(
        sender: String,
        body: String,
        enabledSenderIds: Set<String>
    ): ParsedSmsTransaction? {
        if (!isSenderAllowed(sender, enabledSenderIds)) return null
        return parse(sender, body)
    }

    fun parse(sender: String, body: String): ParsedSmsTransaction? {
        if (body.isBlank()) return null
        val lower = body.lowercase(Locale.ENGLISH)

        // Strictly reject OTPs and authentication messages
        if (OTP_KEYWORDS.any { lower.contains(it) }) return null

        // Require financial transaction signal
        val hasDebit = listOf("debited", "spent", "paid", "withdrawn", "sent", "charged", "deducted", "purchase")
            .any { lower.contains(it) }
        val hasCredit = listOf("credited", "received", "deposited", "refund", "reversed", "cashback")
            .any { lower.contains(it) }
        if (!hasDebit && !hasCredit) return null

        val amountMatch = AMOUNT_REGEX.find(body) ?: return null
        val amountPaise = MoneyFormatter.parseToPaise(amountMatch.groupValues[1]) ?: return null
        if (amountPaise <= 0L) return null

        val bankHint = detectBank(sender, lower)
        val last4 = ACCOUNT_LAST4_REGEX.find(body)?.groupValues?.getOrNull(1).orEmpty()
        val ref = UTR_REF_REGEX.find(body)?.groupValues?.getOrNull(1).orEmpty()

        val isAtm = lower.contains("atm") || lower.contains("cash withdrawn")
        val isCard = lower.contains("credit card") || lower.contains("cc ") || lower.contains("card xx") || lower.contains("card ending")
        val isEmi = lower.contains("emi") || lower.contains("nach") || lower.contains("loan")
        val isRefund = lower.contains("refund") || lower.contains("reversed")
        val isUpi = lower.contains("upi") || lower.contains("vpa") || body.contains("@")

        val direction = when {
            isRefund -> SmsDirection.REFUND
            hasCredit && !hasDebit -> SmsDirection.CREDIT
            isAtm -> SmsDirection.ATM_WITHDRAWAL
            isEmi -> SmsDirection.EMI_DEBIT
            isCard -> SmsDirection.CARD_PURCHASE
            hasDebit -> SmsDirection.DEBIT
            else -> return null
        }

        val txnType = when (direction) {
            SmsDirection.CREDIT -> TransactionType.INCOME
            SmsDirection.REFUND -> TransactionType.REFUND
            SmsDirection.CARD_PURCHASE -> TransactionType.CREDIT_CARD_PURCHASE
            SmsDirection.EMI_DEBIT -> TransactionType.LOAN_PAYMENT
            SmsDirection.ATM_WITHDRAWAL -> TransactionType.TRANSFER
            SmsDirection.DEBIT -> TransactionType.EXPENSE
        }

        val paymentMethod = when {
            isUpi -> PaymentMethod.UPI
            isCard -> PaymentMethod.CREDIT_CARD
            isAtm -> PaymentMethod.DEBIT_CARD
            isEmi -> PaymentMethod.AUTO_DEBIT
            else -> PaymentMethod.BANK_TRANSFER
        }

        val merchantRaw = MERCHANT_REGEX.find(body)?.groupValues?.getOrNull(1)
            ?.replace(Regex("""\b(on|via|ref|avl|bal|not)\b.*""", RegexOption.IGNORE_CASE), "")
            ?.trim()
            .orEmpty()

        val merchant = merchantRaw.ifBlank {
            when (direction) {
                SmsDirection.ATM_WITHDRAWAL -> "ATM Cash Withdrawal"
                SmsDirection.EMI_DEBIT -> "$bankHint EMI"
                else -> bankHint
            }
        }

        val category = CategorySuggester.suggest(
            merchantOrNarration = "$merchant $body",
            isCredit = direction == SmsDirection.CREDIT || direction == SmsDirection.REFUND
        )

        val isAmbiguous = last4.isBlank() || (hasDebit && hasCredit) || merchantRaw.isBlank()
        val redacted = redactSensitiveNumbers(body).take(140)

        return ParsedSmsTransaction(
            bankHint = bankHint,
            direction = direction,
            transactionType = txnType,
            amountPaise = amountPaise,
            maskedLast4 = last4,
            merchant = merchant,
            referenceNumber = ref,
            paymentMethod = paymentMethod,
            suggestedCategory = category,
            isAmbiguous = isAmbiguous,
            redactedSnippet = redacted
        )
    }

    private fun detectBank(sender: String, lowerBody: String): String {
        val combined = "${sender.lowercase(Locale.ENGLISH)} $lowerBody"
        return when {
            combined.contains("hdfc") -> "HDFC Bank"
            combined.contains("icici") -> "ICICI Bank"
            combined.contains("sbi") -> "State Bank of India"
            combined.contains("axis") -> "Axis Bank"
            combined.contains("kotak") -> "Kotak Mahindra Bank"
            combined.contains("indus") -> "IndusInd Bank"
            combined.contains("yesb") || combined.contains("yes bank") -> "Yes Bank"
            combined.contains("idfc") -> "IDFC First Bank"
            combined.contains("pnb") -> "Punjab National Bank"
            combined.contains("bob") || combined.contains("baroda") -> "Bank of Baroda"
            else -> "Bank"
        }
    }

    private fun redactSensitiveNumbers(raw: String): String {
        return raw.replace(Regex("""\b\d{6,18}\b""")) { match ->
            val v = match.value
            if (v.length >= 8) "XXXX${v.takeLast(4)}" else v
        }
    }
}
