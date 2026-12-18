package com.hisab360.app.feature.gmail

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.hisab360.app.core.database.entity.CreditCardEntity
import com.hisab360.app.core.security.GmailCardRule
import com.hisab360.app.core.security.SecurityPreferences
import com.hisab360.app.data.repository.CreditCardRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit
import javax.inject.Inject

data class GmailSyncUiState(
    val gmailEmail: String = "",
    val hasAppPasswordSaved: Boolean = false,
    val autoImportEnabled: Boolean = false,
    val lastSyncedTimestamp: Long = 0L,
    val cards: List<CreditCardEntity> = emptyList(),
    val cardRules: List<GmailCardRule> = emptyList(),
    val isSyncing: Boolean = false,
    val statusMessage: String? = null
)

@HiltViewModel
class GmailSyncViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val prefs: SecurityPreferences,
    private val cardRepository: CreditCardRepository,
    private val importer: GmailStatementImporter
) : ViewModel() {

    private val isSyncing = MutableStateFlow(false)
    private val statusMessage = MutableStateFlow<String?>(null)
    private val credentialsVersion = MutableStateFlow(0)

    val uiState: StateFlow<GmailSyncUiState> = combine(
        prefs.gmailAutoImportEnabled,
        prefs.gmailCardRules,
        cardRepository.observeCards(),
        isSyncing,
        statusMessage,
        credentialsVersion
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        GmailSyncUiState(
            gmailEmail = prefs.getGmailEmail(),
            hasAppPasswordSaved = prefs.hasGmailCredentials(),
            autoImportEnabled = values[0] as Boolean,
            lastSyncedTimestamp = prefs.getLastGmailSyncTimestamp(),
            cards = values[2] as List<CreditCardEntity>,
            cardRules = values[1] as List<GmailCardRule>,
            isSyncing = values[3] as Boolean,
            statusMessage = values[4] as String?
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), GmailSyncUiState())

    fun saveCredentials(email: String, appPassword: String) {
        if (email.isBlank() || !email.contains("@")) {
            statusMessage.value = "Enter a valid Gmail address."
            return
        }
        if (appPassword.isBlank() && !prefs.hasGmailCredentials()) {
            statusMessage.value = "Enter your 16-character Google App Password."
            return
        }
        prefs.saveGmailCredentials(email, appPassword)
        credentialsVersion.value++
        statusMessage.value = "Gmail connection saved and encrypted on device."
    }

    fun disconnectGmail() {
        prefs.clearGmailCredentials()
        cancelWorker()
        credentialsVersion.value++
        statusMessage.value = "Gmail disconnected."
    }

    fun setAutoImportEnabled(enabled: Boolean) {
        if (enabled && !prefs.hasGmailCredentials()) {
            statusMessage.value = "Save your Gmail email and App Password first."
            return
        }
        prefs.setGmailAutoImportEnabled(enabled)
        if (enabled) scheduleWorker() else cancelWorker()
        statusMessage.value = if (enabled) {
            "Monthly Gmail credit card statement auto-import enabled."
        } else {
            "Monthly Gmail auto-import paused."
        }
    }

    fun saveCardRule(cardId: String, senderKeyword: String, pdfPassword: String?, enabled: Boolean) {
        prefs.upsertGmailCardRule(cardId, senderKeyword, pdfPassword, enabled)
        statusMessage.value = "Card statement filter & PDF password updated."
    }

    fun syncNow() {
        viewModelScope.launch {
            isSyncing.value = true
            statusMessage.value = null
            val summary = importer.syncMonthlyStatementsNow()
            isSyncing.value = false
            credentialsVersion.value++
            statusMessage.value = summary.errorMessage ?: buildString {
                append("Checked ${summary.emailsChecked} statement email(s): ")
                append("${summary.statementsImported} imported, ")
                append("${summary.transactionsAdded} transaction(s) added")
                if (summary.skippedAlreadyImported > 0) {
                    append(", ${summary.skippedAlreadyImported} duplicate skipped")
                }
                if (summary.passwordLockedSkipped > 0) {
                    append(", ${summary.passwordLockedSkipped} locked PDF(s) need card password")
                }
                append(".")
            }
        }
    }

    private fun scheduleWorker() {
        runCatching {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = PeriodicWorkRequestBuilder<GmailStatementSyncWorker>(1, TimeUnit.DAYS)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(appContext).enqueueUniquePeriodicWork(
                GmailStatementSyncWorker.WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                req
            )
        }
    }

    private fun cancelWorker() {
        runCatching {
            WorkManager.getInstance(appContext).cancelUniqueWork(GmailStatementSyncWorker.WORK_NAME)
        }
    }

    fun clearMessage() {
        statusMessage.value = null
    }
}
