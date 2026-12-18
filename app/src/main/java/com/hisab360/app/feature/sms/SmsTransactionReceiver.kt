package com.hisab360.app.feature.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import com.hisab360.app.core.database.HisabDatabase
import com.hisab360.app.core.security.SecurityPreferences
import com.hisab360.app.core.utilities.DateTimeUtils
import com.hisab360.app.data.repository.LedgerRepository
import com.hisab360.app.domain.accounting.DuplicateDetector
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class SmsTransactionReceiver : BroadcastReceiver() {

    @Inject lateinit var prefs: SecurityPreferences
    @Inject lateinit var db: HisabDatabase
    @Inject lateinit var ledgerRepository: LedgerRepository
    @Inject lateinit var duplicateDetector: DuplicateDetector

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        if (!prefs.smsConsentGranted.value) return

        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                ledgerRepository.ensureBootstrapped()
                val userId = ledgerRepository.activeUserId()
                val accounts = db.accountDao().getAllOnce(userId)
                val cards = db.creditCardDao().getCardsOnce(userId)
                val loans = db.loanDao().getLoansOnce(userId)

                val enabledSenders = prefs.getEnabledSmsSenders()
                for (sms in messages) {
                    val sender = sms.originatingAddress.orEmpty()
                    val body = sms.messageBody.orEmpty()
                    val parsed = BankSmsParser.parseIfAllowed(sender, body, enabledSenders) ?: continue
                    val ts = sms.timestampMillis.takeIf { it > 0L } ?: DateTimeUtils.nowEpochMillis()
                    runCatching {
                        SmsTransactionRecorder.recordParsedSms(
                            parsed = parsed,
                            timestampMillis = ts,
                            userId = userId,
                            accounts = accounts,
                            cards = cards,
                            loans = loans,
                            prefs = prefs,
                            ledgerRepository = ledgerRepository,
                            duplicateDetector = duplicateDetector
                        )
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
