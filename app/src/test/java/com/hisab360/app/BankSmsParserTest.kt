package com.hisab360.app

import com.hisab360.app.core.database.PaymentMethod
import com.hisab360.app.core.database.TransactionType
import com.hisab360.app.feature.sms.BankSmsParser
import com.hisab360.app.feature.sms.SmsDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class BankSmsParserTest {

    @Test
    fun rejectsOtpAndVerificationMessages() {
        val otp = "Your OTP for HDFC NetBanking is 492817. Do not share this one time password with anyone."
        assertNull(BankSmsParser.parse("HDFCBK", otp))
    }

    @Test
    fun parsesUpiDebitSmsCorrectly() {
        val sms = "Rs. 450.00 debited from A/c XX4821 on 17-12-26 to VPA swiggy@icici via UPI. Ref No 435198234112."
        val parsed = BankSmsParser.parse("VM-HDFCBK", sms)
        assertNotNull(parsed)
        assertEquals(SmsDirection.DEBIT, parsed!!.direction)
        assertEquals(TransactionType.EXPENSE, parsed.transactionType)
        assertEquals(45_000L, parsed.amountPaise)
        assertEquals("4821", parsed.maskedLast4)
        assertEquals("435198234112", parsed.referenceNumber)
        assertEquals(PaymentMethod.UPI, parsed.paymentMethod)
        assertEquals("Food", parsed.suggestedCategory)
    }

    @Test
    fun parsesCreditCardPurchaseAndSalaryCredit() {
        val cardSms = "INR 2,499.00 spent on ICICI Credit Card XX9012 at AMAZON PAY INDIA on 16-12-2026."
        val cardParsed = BankSmsParser.parse("ICICIB", cardSms)
        assertNotNull(cardParsed)
        assertEquals(TransactionType.CREDIT_CARD_PURCHASE, cardParsed!!.transactionType)
        assertEquals(249_900L, cardParsed.amountPaise)
        assertEquals("9012", cardParsed.maskedLast4)
        assertEquals("Shopping", cardParsed.suggestedCategory)

        val salarySms = "Dear Customer, INR 95,000.00 credited to A/c XX4821 towards Salary on 01/12/2026. Ref UTR12345678."
        val creditParsed = BankSmsParser.parse("SBIBNK", salarySms)
        assertNotNull(creditParsed)
        assertEquals(TransactionType.INCOME, creditParsed!!.transactionType)
        assertEquals("Salary", creditParsed.suggestedCategory)
    }

    @Test
    fun filtersByAllowedBankSenders() {
        val sms = "Rs. 450.00 debited from A/c XX4821 to VPA swiggy@icici via UPI. Ref No 435198234112."
        assertNotNull(BankSmsParser.parseIfAllowed("VM-HDFCBK", sms, setOf("HDFC", "UPI")))
        assertNull(BankSmsParser.parseIfAllowed("VM-HDFCBK", sms, setOf("SBI", "ICICI", "UPI")))
        assertNotNull(BankSmsParser.parseIfAllowed("AD-IDFCBK", sms, setOf("IDFC")))
        assertNull(BankSmsParser.parseIfAllowed("VM-HDFCBK", sms, emptySet()))
    }
}
