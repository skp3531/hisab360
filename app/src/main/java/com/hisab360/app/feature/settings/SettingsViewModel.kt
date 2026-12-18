package com.hisab360.app.feature.settings

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.hisab360.app.core.database.HisabDatabase
import com.hisab360.app.core.database.entity.SyncOperationEntity
import com.hisab360.app.core.network.SupabaseClient
import com.hisab360.app.core.security.AppThemeMode
import com.hisab360.app.core.security.SecurityPreferences
import com.hisab360.app.core.security.SmsSenderRule
import com.hisab360.app.core.sync.BackupManager
import com.hisab360.app.core.sync.SyncEngine
import com.hisab360.app.core.sync.SyncRunStatus
import com.hisab360.app.core.sync.WeeklyBackupWorker
import com.hisab360.app.core.utilities.AppResult
import com.hisab360.app.core.utilities.MoneyFormatter
import com.hisab360.app.data.repository.LedgerRepository
import com.hisab360.app.feature.sms.SmsInboxScanner
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject

data class SettingsUiState(
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val appLockEnabled: Boolean = false,
    val hasPinConfigured: Boolean = false,
    val biometricEnabled: Boolean = false,
    val smsConsentGranted: Boolean = false,
    val smsAutoAddVerified: Boolean = true,
    val smsSenderRules: List<SmsSenderRule> = SecurityPreferences.DEFAULT_SMS_SENDER_RULES,
    val hasSmsPermission: Boolean = false,
    val gmailAutoImportEnabled: Boolean = false,
    val gmailEmail: String = "",
    val hasGmailConnected: Boolean = false,
    val isSupabaseConfigured: Boolean = false,
    val isSignedIn: Boolean = false,
    val userEmail: String = "",
    val lastSyncTimestamp: Long = 0L,
    val weeklyAutoBackupEnabled: Boolean = true,
    val lastBackupTimestamp: Long = 0L,
    val pendingSyncCount: Int = 0,
    val conflicts: List<SyncOperationEntity> = emptyList(),
    val syncStatus: SyncRunStatus = SyncRunStatus.Idle,
    val isDemoLoaded: Boolean = false,
    val trialBalanceText: String = "",
    val accountNames: Map<String, String> = emptyMap(),
    val statusMessage: String? = null
)

private data class PrefsUiSlice(
    val themeMode: AppThemeMode,
    val appLockEnabled: Boolean,
    val biometricEnabled: Boolean,
    val smsConsentGranted: Boolean,
    val smsAutoAddVerified: Boolean,
    val smsSenderRules: List<SmsSenderRule>,
    val gmailAutoImportEnabled: Boolean,
    val weeklyAutoBackupEnabled: Boolean,
    val lastBackupTimestamp: Long
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val db: HisabDatabase,
    private val prefs: SecurityPreferences,
    private val supabase: SupabaseClient,
    private val syncEngine: SyncEngine,
    private val backupManager: BackupManager,
    private val ledgerRepository: LedgerRepository,
    private val smsInboxScanner: SmsInboxScanner
) : ViewModel() {

    private val statusMessage = MutableStateFlow<String?>(null)
    private val trialBalanceText = MutableStateFlow("")
    private val isDemoLoaded = MutableStateFlow(prefs.isDemoDataLoaded())
    private val isSignedIn = MutableStateFlow(supabase.hasActiveSession())

    private val prefsSliceFlow = combine(
        prefs.themeMode,
        prefs.isAppLockEnabled,
        prefs.isBiometricEnabled,
        prefs.smsConsentGranted,
        prefs.smsAutoAddVerified,
        prefs.smsSenderRules,
        prefs.gmailAutoImportEnabled,
        prefs.weeklyAutoBackupEnabled,
        prefs.lastBackupTimestamp
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        PrefsUiSlice(
            themeMode = values[0] as AppThemeMode,
            appLockEnabled = values[1] as Boolean,
            biometricEnabled = values[2] as Boolean,
            smsConsentGranted = values[3] as Boolean,
            smsAutoAddVerified = values[4] as Boolean,
            smsSenderRules = values[5] as List<SmsSenderRule>,
            gmailAutoImportEnabled = values[6] as Boolean,
            weeklyAutoBackupEnabled = values[7] as Boolean,
            lastBackupTimestamp = values[8] as Long
        )
    }

    val uiState: StateFlow<SettingsUiState> = combine(
        prefsSliceFlow,
        syncEngine.observePendingCount(),
        syncEngine.observeConflicts(),
        syncEngine.status,
        isDemoLoaded,
        trialBalanceText,
        isSignedIn,
        statusMessage,
        ledgerRepository.observeAccounts()
    ) { values ->
        val p = values[0] as PrefsUiSlice
        @Suppress("UNCHECKED_CAST")
        val accounts = values[8] as List<com.hisab360.app.core.database.entity.AccountEntity>
        @Suppress("UNCHECKED_CAST")
        val conflicts = values[2] as List<SyncOperationEntity>
        SettingsUiState(
            themeMode = p.themeMode,
            appLockEnabled = p.appLockEnabled,
            hasPinConfigured = prefs.hasPinConfigured(),
            biometricEnabled = p.biometricEnabled,
            smsConsentGranted = p.smsConsentGranted,
            smsAutoAddVerified = p.smsAutoAddVerified,
            smsSenderRules = p.smsSenderRules,
            hasSmsPermission = smsInboxScanner.hasSmsPermission(),
            gmailAutoImportEnabled = p.gmailAutoImportEnabled,
            gmailEmail = prefs.getGmailEmail(),
            hasGmailConnected = prefs.hasGmailCredentials(),
            isSupabaseConfigured = supabase.isConfigured(),
            isSignedIn = (values[6] as Boolean) || supabase.hasActiveSession(),
            userEmail = prefs.getUserEmail(),
            lastSyncTimestamp = prefs.getLastSyncTimestamp(),
            weeklyAutoBackupEnabled = p.weeklyAutoBackupEnabled,
            lastBackupTimestamp = p.lastBackupTimestamp,
            pendingSyncCount = values[1] as Int,
            conflicts = conflicts,
            syncStatus = values[3] as SyncRunStatus,
            isDemoLoaded = values[4] as Boolean,
            trialBalanceText = values[5] as String,
            accountNames = accounts.associate { it.id to it.name },
            statusMessage = values[7] as String?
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

    fun setAppLockEnabled(enabled: Boolean) {
        if (prefs.setAppLockEnabled(enabled)) {
            statusMessage.value = if (enabled) "App Lock enabled." else "App Lock turned off."
        } else {
            statusMessage.value = "Set a 4–6 digit PIN to enable App Lock."
        }
    }

    fun setSmsConsent(granted: Boolean) {
        prefs.setSmsConsentGranted(granted)
        if (granted && smsInboxScanner.hasSmsPermission()) {
            scanRecentSmsNow()
        } else {
            statusMessage.value = if (granted) "Auto SMS detection enabled." else "SMS detection disabled."
        }
    }

    fun setSmsAutoAddVerified(enabled: Boolean) {
        prefs.setSmsAutoAddVerified(enabled)
        statusMessage.value = if (enabled) {
            "Verified bank SMS will be added automatically."
        } else {
            "Detected bank SMS will pause in Transaction Review."
        }
    }

    fun toggleSmsSender(senderId: String) {
        prefs.toggleSmsSender(senderId)
    }

    fun addSmsSender(senderId: String, label: String) {
        if (prefs.addSmsSender(senderId, label)) {
            statusMessage.value = "Added SMS sender '${senderId.trim().uppercase()}'"
        } else {
            statusMessage.value = "Enter a unique sender ID (at least 2 characters)."
        }
    }

    fun removeSmsSender(senderId: String) {
        prefs.removeSmsSender(senderId)
    }

    fun setWeeklyAutoBackupEnabled(enabled: Boolean) {
        prefs.setWeeklyAutoBackupEnabled(enabled)
        runCatching {
            val wm = WorkManager.getInstance(appContext)
            if (enabled) {
                val req = PeriodicWorkRequestBuilder<WeeklyBackupWorker>(7, TimeUnit.DAYS).build()
                wm.enqueueUniquePeriodicWork(
                    WeeklyBackupWorker.WORK_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    req
                )
            } else {
                wm.cancelUniqueWork(WeeklyBackupWorker.WORK_NAME)
            }
        }
        statusMessage.value = if (enabled) {
            "Weekly Auto-Backup enabled (runs every 7 days)."
        } else {
            "Weekly Auto-Backup paused."
        }
    }

    fun runLocalBackupNow() {
        viewModelScope.launch {
            runCatching {
                backupManager.writeLocalAutoBackup()
                if (supabase.isConfigured() && supabase.hasActiveSession()) {
                    syncEngine.syncNow()
                }
            }.onSuccess {
                statusMessage.value = "Local JSON backup saved."
            }.onFailure { err ->
                statusMessage.value = "Backup failed: ${err.message}"
            }
        }
    }

    fun scanRecentSmsNow() {
        viewModelScope.launch {
            val res = smsInboxScanner.scanRecentBankSms()
            statusMessage.value = buildString {
                append("Checked ${res.scannedCount} SMS: ")
                append("${res.autoAddedCount} auto-added")
                if (res.importedForReviewCount > 0) append(", ${res.importedForReviewCount} queued for review")
                append(", ${res.skippedDuplicatesCount} duplicates skipped.")
            }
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
                val file = backupManager.writeExportBackup()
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
