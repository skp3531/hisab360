package com.hisab360.app.feature.settings

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hisab360.app.core.database.HisabDatabase
import com.hisab360.app.core.database.entity.SyncOperationEntity
import com.hisab360.app.core.network.SupabaseClient
import com.hisab360.app.core.security.AppThemeMode
import com.hisab360.app.core.security.SecurityPreferences
import com.hisab360.app.core.sync.SyncEngine
import com.hisab360.app.core.sync.SyncRunStatus
import com.hisab360.app.core.utilities.AppResult
import com.hisab360.app.core.utilities.MoneyFormatter
import com.hisab360.app.data.repository.LedgerRepository
import com.hisab360.app.feature.sms.SmsInboxScanner
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File
import javax.inject.Inject

data class SettingsUiState(
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val appLockEnabled: Boolean = false,
    val biometricEnabled: Boolean = false,
    val smsConsentGranted: Boolean = false,
    val hasSmsPermission: Boolean = false,
    val isSupabaseConfigured: Boolean = false,
    val isSignedIn: Boolean = false,
    val userEmail: String = "",
    val lastSyncTimestamp: Long = 0L,
    val pendingSyncCount: Int = 0,
    val conflicts: List<SyncOperationEntity> = emptyList(),
    val syncStatus: SyncRunStatus = SyncRunStatus.Idle,
    val isDemoLoaded: Boolean = false,
    val trialBalanceText: String = "",
    val accountNames: Map<String, String> = emptyMap(),
    val statusMessage: String? = null
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val db: HisabDatabase,
    private val prefs: SecurityPreferences,
    private val supabase: SupabaseClient,
    private val syncEngine: SyncEngine,
    private val ledgerRepository: LedgerRepository,
    private val smsInboxScanner: SmsInboxScanner
) : ViewModel() {

    private val statusMessage = MutableStateFlow<String?>(null)
    private val trialBalanceText = MutableStateFlow("")
    private val isDemoLoaded = MutableStateFlow(prefs.isDemoDataLoaded())
    private val isSignedIn = MutableStateFlow(supabase.hasActiveSession())

    val uiState: StateFlow<SettingsUiState> = combine(
        prefs.themeMode,
        prefs.isAppLockEnabled,
        prefs.isBiometricEnabled,
        prefs.smsConsentGranted,
        syncEngine.observePendingCount(),
        syncEngine.observeConflicts(),
        syncEngine.status,
        isDemoLoaded,
        trialBalanceText,
        isSignedIn,
        statusMessage,
        ledgerRepository.observeAccounts()
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val accounts = values[11] as List<com.hisab360.app.core.database.entity.AccountEntity>
        SettingsUiState(
            themeMode = values[0] as AppThemeMode,
            appLockEnabled = values[1] as Boolean,
            biometricEnabled = values[2] as Boolean,
            smsConsentGranted = values[3] as Boolean,
            hasSmsPermission = smsInboxScanner.hasSmsPermission(),
            isSupabaseConfigured = supabase.isConfigured(),
            isSignedIn = (values[9] as Boolean) || supabase.hasActiveSession(),
            userEmail = prefs.getUserEmail(),
            lastSyncTimestamp = prefs.getLastSyncTimestamp(),
            pendingSyncCount = values[4] as Int,
            conflicts = values[5] as List<SyncOperationEntity>,
            syncStatus = values[6] as SyncRunStatus,
            isDemoLoaded = values[7] as Boolean,
            trialBalanceText = values[8] as String,
            accountNames = accounts.associate { it.id to it.name },
            statusMessage = values[10] as String?
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SettingsUiState())

    fun setThemeMode(mode: AppThemeMode) = prefs.setThemeMode(mode)

    fun configurePin(pin: String) {
        if (prefs.setPin(pin)) {
            statusMessage.value = "App PIN enabled and hashed via PBKDF2."
        } else {
            statusMessage.value = "PIN must be 4 to 6 numeric digits."
        }
    }

    fun disablePin() {
        prefs.clearPin()
        statusMessage.value = "App lock disabled."
    }

    fun setBiometricEnabled(enabled: Boolean) {
        prefs.setBiometricEnabled(enabled)
    }

    fun setSmsConsent(granted: Boolean) {
        prefs.setSmsConsentGranted(granted)
        statusMessage.value = if (granted) "SMS detection consent recorded." else "SMS detection disabled."
    }

    fun scanRecentSmsNow() {
        viewModelScope.launch {
            val res = smsInboxScanner.scanRecentBankSms()
            statusMessage.value = "Scanned ${res.scannedCount} messages: ${res.importedForReviewCount} added for review, ${res.skippedDuplicatesCount} duplicates skipped."
        }
    }

    fun verifyTrialBalance() {
        viewModelScope.launch {
            val (debits, credits) = ledgerRepository.getTrialBalance()
            val balanced = debits == credits
            trialBalanceText.value = if (balanced) {
                "Balanced Ledger: Debits = Credits = ${MoneyFormatter.formatInr(debits)}"
            } else {
                "IMBALANCE DETECTED: DR ${MoneyFormatter.formatInr(debits)} vs CR ${MoneyFormatter.formatInr(credits)}"
            }
        }
    }

    fun loadDemoData() {
        viewModelScope.launch {
            ledgerRepository.loadDemoData()
            isDemoLoaded.value = true
            statusMessage.value = "Demo accounts and transactions loaded (labeled Demo)."
        }
    }

    fun removeDemoData() {
        viewModelScope.launch {
            ledgerRepository.removeDemoData()
            isDemoLoaded.value = false
            statusMessage.value = "Demo data reversed and removed."
        }
    }

    fun signIn(email: String, password: String) {
        viewModelScope.launch {
            when (val res = supabase.signIn(email, password)) {
                is AppResult.Success -> {
                    ledgerRepository.attachAuthenticatedUser(res.data.userId, res.data.email)
                    isSignedIn.value = true
                    val syncRes = syncEngine.syncNow()
                    statusMessage.value = when (syncRes) {
                        is SyncRunStatus.Completed -> "Signed in as ${res.data.email} • Synced ${syncRes.pushedCount} records"
                        is SyncRunStatus.Error -> "Signed in as ${res.data.email} • Sync note: ${syncRes.message}"
                        else -> "Signed in as ${res.data.email}"
                    }
                }
                is AppResult.Error -> statusMessage.value = res.message
            }
        }
    }

    fun signUp(email: String, password: String) {
        viewModelScope.launch {
            when (val res = supabase.signUp(email, password)) {
                is AppResult.Success -> {
                    ledgerRepository.attachAuthenticatedUser(res.data.userId, res.data.email)
                    isSignedIn.value = true
                    val syncRes = syncEngine.syncNow()
                    statusMessage.value = when (syncRes) {
                        is SyncRunStatus.Completed -> "Account created & synced ${syncRes.pushedCount} records"
                        is SyncRunStatus.Error -> "Account created • Sync note: ${syncRes.message}"
                        else -> "Account created & signed in as ${res.data.email}"
                    }
                }
                is AppResult.Error -> statusMessage.value = res.message
            }
        }
    }

    fun resetPassword(email: String) {
        viewModelScope.launch {
            when (val res = supabase.sendPasswordReset(email)) {
                is AppResult.Success -> statusMessage.value = "Password reset email sent."
                is AppResult.Error -> statusMessage.value = res.message
            }
        }
    }

    fun signOut() {
        supabase.signOut()
        isSignedIn.value = false
        statusMessage.value = "Signed out from cloud."
    }

    fun syncNow() {
        viewModelScope.launch {
            val res = syncEngine.syncNow()
            statusMessage.value = when (res) {
                is SyncRunStatus.Completed -> "Sync completed: ${res.pushedCount} records pushed, ${res.conflictCount} conflicts"
                is SyncRunStatus.Error -> res.message
                is SyncRunStatus.Disabled -> res.reason
                else -> null
            }
        }
    }

    fun resolveConflictKeepLocal(op: SyncOperationEntity) {
        viewModelScope.launch {
            when (val res = syncEngine.resolveConflictKeepLocal(op)) {
                is AppResult.Success -> statusMessage.value = "Kept local version and pushed to cloud (snapshot archived)."
                is AppResult.Error -> statusMessage.value = "Keep local failed: ${res.message}"
            }
        }
    }

    fun resolveConflictAcceptServer(op: SyncOperationEntity) {
        viewModelScope.launch {
            when (val res = syncEngine.resolveConflictAcceptServer(op)) {
                is AppResult.Success -> statusMessage.value = "Accepted server state (local snapshot archived)."
                is AppResult.Error -> statusMessage.value = "Accept server failed: ${res.message}"
            }
        }
    }

    fun exportAllBackupJson(context: Context) {
        viewModelScope.launch {
            runCatching {
                val file = withContext(Dispatchers.IO) {
                    val userId = ledgerRepository.activeUserId()
                    val txns = db.transactionDao().getAllOnce(userId)
                    val accs = db.accountDao().getAllOnce(userId)
                    val loans = db.loanDao().getLoansOnce(userId)
                    val cards = db.creditCardDao().getCardsOnce(userId)
                    val json = buildJsonObject {
                        put("exportedAt", System.currentTimeMillis())
                        put("currency", "INR")
                        put("accounts", buildJsonArray {
                            accs.forEach { a ->
                                addJsonObject {
                                    put("id", a.id)
                                    put("name", a.name)
                                    put("bankName", a.bankName)
                                    put("type", a.type.name)
                                    put("maskedNumber", a.maskedNumber)
                                    put("currentBalancePaise", a.currentBalancePaise)
                                }
                            }
                        })
                        put("creditCards", buildJsonArray {
                            cards.forEach { c ->
                                addJsonObject {
                                    put("id", c.id)
                                    put("nickname", c.nickname)
                                    put("bankName", c.bankName)
                                    put("maskedNumber", c.maskedNumber)
                                    put("creditLimitPaise", c.creditLimitPaise)
                                    put("outstandingPaise", c.outstandingPaise)
                                }
                            }
                        })
                        put("loans", buildJsonArray {
                            loans.forEach { l ->
                                addJsonObject {
                                    put("id", l.id)
                                    put("name", l.name)
                                    put("lenderName", l.lenderName)
                                    put("outstandingPrincipalPaise", l.outstandingPrincipalPaise)
                                    put("emiAmountPaise", l.emiAmountPaise)
                                }
                            }
                        })
                        put("transactions", buildJsonArray {
                            txns.forEach { t ->
                                addJsonObject {
                                    put("id", t.id)
                                    put("type", t.type.name)
                                    put("amountPaise", t.amountPaise)
                                    put("category", t.categoryName)
                                    put("merchant", t.merchant)
                                    put("effectiveAt", t.effectiveAt)
                                    put("status", t.verificationStatus.name)
                                }
                            }
                        })
                    }.toString()
                    val outDir = File(context.cacheDir, "exports").apply { mkdirs() }
                    val outFile = File(outDir, "hisab360_backup_${System.currentTimeMillis()}.json")
                    outFile.writeText(json)
                    outFile
                }
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "application/json"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(shareIntent, "Export Hisab 360 JSON Backup"))
                file.name
            }.onSuccess { fileName ->
                statusMessage.value = "Exported $fileName"
            }.onFailure { err ->
                statusMessage.value = "Backup export failed: ${err.message}"
            }
        }
    }

    fun wipeAllLocalData() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                db.clearAllTables()
            }
            prefs.clearAllPreferences()
            ledgerRepository.ensureBootstrapped()
            isDemoLoaded.value = false
            isSignedIn.value = false
            statusMessage.value = "All local financial records deleted. Cloud backup untouched."
        }
    }

    fun deleteCloudData() {
        viewModelScope.launch {
            val userId = ledgerRepository.activeUserId()
            when (val res = supabase.deleteUserCloudData(userId)) {
                is AppResult.Success -> statusMessage.value = "Cloud backup deleted from Supabase. Local device records kept."
                is AppResult.Error -> statusMessage.value = res.message
            }
        }
    }

    fun deleteAllLocalAndCloudData() {
        viewModelScope.launch {
            val userId = ledgerRepository.activeUserId()
            if (supabase.isConfigured() && supabase.hasActiveSession()) {
                when (val res = supabase.deleteUserCloudData(userId)) {
                    is AppResult.Error -> {
                        statusMessage.value = "Cloud deletion failed: ${res.message}. Local data was preserved."
                        return@launch
                    }
                    is AppResult.Success -> Unit
                }
            }
            withContext(Dispatchers.IO) {
                db.clearAllTables()
            }
            prefs.clearAllPreferences()
            ledgerRepository.ensureBootstrapped()
            isDemoLoaded.value = false
            isSignedIn.value = false
            statusMessage.value = "All local and cloud financial records deleted."
        }
    }

    fun clearMessage() {
        statusMessage.value = null
    }
}
