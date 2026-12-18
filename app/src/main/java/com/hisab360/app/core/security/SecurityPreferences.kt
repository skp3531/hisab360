package com.hisab360.app.core.security

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

enum class AppThemeMode { SYSTEM, LIGHT, DARK }

@Serializable
data class SmsSenderRule(
    val senderId: String,
    val label: String,
    val enabled: Boolean = true,
    val isDefault: Boolean = false
)

@Serializable
data class GmailCardRule(
    val cardId: String,
    val senderKeyword: String = "",
    val encryptedPdfPassword: String = "",
    val enabled: Boolean = true,
    val lastImportedMonth: String = ""
)

@Serializable
data class CardVisualStyle(
    val cardId: String,
    val themeId: String = "AUTO",
    val network: String = "AUTO"
)

@Singleton
class SecurityPreferences @Inject constructor(
    @ApplicationContext private val context: Context,
    private val cryptoManager: KeystoreCryptoManager
) {
    private val prefs: SharedPreferences = createSecurePrefs(context)

    private val _themeMode = MutableStateFlow(readThemeMode())
    val themeMode: StateFlow<AppThemeMode> = _themeMode.asStateFlow()

    private val _isAppLockEnabled = MutableStateFlow(prefs.getBoolean(KEY_APP_LOCK_ENABLED, false))
    val isAppLockEnabled: StateFlow<Boolean> = _isAppLockEnabled.asStateFlow()

    private val _isBiometricEnabled = MutableStateFlow(prefs.getBoolean(KEY_BIOMETRIC_ENABLED, false))
    val isBiometricEnabled: StateFlow<Boolean> = _isBiometricEnabled.asStateFlow()

    private val _smsConsentGranted = MutableStateFlow(prefs.getBoolean(KEY_SMS_CONSENT, false))
    val smsConsentGranted: StateFlow<Boolean> = _smsConsentGranted.asStateFlow()

    private val _smsAutoAddVerified = MutableStateFlow(prefs.getBoolean(KEY_SMS_AUTO_ADD, true))
    val smsAutoAddVerified: StateFlow<Boolean> = _smsAutoAddVerified.asStateFlow()

    private val _smsSenderRules = MutableStateFlow(readSmsSenderRules())
    val smsSenderRules: StateFlow<List<SmsSenderRule>> = _smsSenderRules.asStateFlow()

    private val _gmailAutoImportEnabled = MutableStateFlow(prefs.getBoolean(KEY_GMAIL_AUTO_IMPORT, false))
    val gmailAutoImportEnabled: StateFlow<Boolean> = _gmailAutoImportEnabled.asStateFlow()

    private val _gmailCardRules = MutableStateFlow(readGmailCardRules())
    val gmailCardRules: StateFlow<List<GmailCardRule>> = _gmailCardRules.asStateFlow()

    private val _cardVisualStyles = MutableStateFlow(readCardVisualStyles())
    val cardVisualStyles: StateFlow<List<CardVisualStyle>> = _cardVisualStyles.asStateFlow()

    private val _weeklyAutoBackupEnabled = MutableStateFlow(prefs.getBoolean(KEY_WEEKLY_AUTO_BACKUP, true))
    val weeklyAutoBackupEnabled: StateFlow<Boolean> = _weeklyAutoBackupEnabled.asStateFlow()

    private val _lastBackupTimestamp = MutableStateFlow(prefs.getLong(KEY_LAST_BACKUP_TS, 0L))
    val lastBackupTimestamp: StateFlow<Long> = _lastBackupTimestamp.asStateFlow()

    private val _autoLockMinutes = MutableStateFlow(prefs.getInt(KEY_AUTO_LOCK_MIN, 1))
    val autoLockMinutes: StateFlow<Int> = _autoLockMinutes.asStateFlow()

    private val _hasSupabaseSession = MutableStateFlow(hasSavedSupabaseSession())
    val hasSupabaseSession: StateFlow<Boolean> = _hasSupabaseSession.asStateFlow()

    private val _activeUserId = MutableStateFlow(getActiveUserId())
    val activeUserIdFlow: StateFlow<String> = _activeUserId.asStateFlow()

    private fun hasSavedSupabaseSession(): Boolean =
        !prefs.getString(KEY_SB_ACCESS_TOKEN, "").isNullOrBlank() &&
            !prefs.getString(KEY_SB_USER_ID, "").isNullOrBlank()

    private fun createSecurePrefs(context: Context): SharedPreferences {
        return try {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                "hisab360_secure_prefs",
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (_: Throwable) {
            context.getSharedPreferences("hisab360_secure_prefs_fallback", Context.MODE_PRIVATE)
        }
    }

    fun hasPinConfigured(): Boolean = !prefs.getString(KEY_PIN_HASH, null).isNullOrBlank()

    fun setPin(pin: String): Boolean {
        if (pin.length !in 4..6 || !pin.all { it.isDigit() }) return false
        val (hash, salt) = cryptoManager.hashPin(pin)
        prefs.edit()
            .putString(KEY_PIN_HASH, hash)
            .putString(KEY_PIN_SALT, salt)
            .putBoolean(KEY_APP_LOCK_ENABLED, true)
            .apply()
        _isAppLockEnabled.value = true
        return true
    }

    fun verifyPin(pin: String): Boolean {
        val hash = prefs.getString(KEY_PIN_HASH, null) ?: return false
        val salt = prefs.getString(KEY_PIN_SALT, null) ?: return false
        return cryptoManager.verifyPin(pin, hash, salt)
    }

    fun clearPin() {
        prefs.edit()
            .remove(KEY_PIN_HASH)
            .remove(KEY_PIN_SALT)
            .putBoolean(KEY_APP_LOCK_ENABLED, false)
            .putBoolean(KEY_BIOMETRIC_ENABLED, false)
            .apply()
        _isAppLockEnabled.value = false
        _isBiometricEnabled.value = false
    }

    fun setBiometricEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BIOMETRIC_ENABLED, enabled).apply()
        _isBiometricEnabled.value = enabled
    }

    fun setAppLockEnabled(enabled: Boolean): Boolean {
        if (enabled && !hasPinConfigured()) return false
        prefs.edit().putBoolean(KEY_APP_LOCK_ENABLED, enabled).apply()
        _isAppLockEnabled.value = enabled
        if (!enabled) {
            prefs.edit().putBoolean(KEY_BIOMETRIC_ENABLED, false).apply()
            _isBiometricEnabled.value = false
        }
        return true
    }

    fun setAutoLockMinutes(minutes: Int) {
        prefs.edit().putInt(KEY_AUTO_LOCK_MIN, minutes.coerceAtLeast(0)).apply()
        _autoLockMinutes.value = minutes.coerceAtLeast(0)
    }

    fun setThemeMode(mode: AppThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.name).apply()
        _themeMode.value = mode
    }

    private fun readThemeMode(): AppThemeMode {
        val raw = prefs.getString(KEY_THEME_MODE, AppThemeMode.LIGHT.name)
        return runCatching { AppThemeMode.valueOf(raw ?: AppThemeMode.LIGHT.name) }
            .getOrDefault(AppThemeMode.LIGHT)
    }

    fun setSmsConsentGranted(granted: Boolean) {
        prefs.edit().putBoolean(KEY_SMS_CONSENT, granted).apply()
        _smsConsentGranted.value = granted
    }

    fun setSmsAutoAddVerified(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SMS_AUTO_ADD, enabled).apply()
        _smsAutoAddVerified.value = enabled
    }

    fun getLastSmsScanTimestamp(): Long = prefs.getLong(KEY_LAST_SMS_SCAN_TS, 0L)

    fun setLastSmsScanTimestamp(ts: Long) {
        prefs.edit().putLong(KEY_LAST_SMS_SCAN_TS, ts).apply()
    }

    fun setGmailAutoImportEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_GMAIL_AUTO_IMPORT, enabled).apply()
        _gmailAutoImportEnabled.value = enabled
    }

    fun saveGmailCredentials(email: String, appPassword: String) {
        val editor = prefs.edit().putString(KEY_GMAIL_EMAIL, email.trim())
        if (appPassword.isNotBlank()) {
            editor.putString(KEY_GMAIL_APP_PASSWORD, cryptoManager.encrypt(appPassword.replace(" ", "").trim()))
        }
        editor.apply()
    }

    fun clearGmailCredentials() {
        prefs.edit()
            .remove(KEY_GMAIL_EMAIL)
            .remove(KEY_GMAIL_APP_PASSWORD)
            .putBoolean(KEY_GMAIL_AUTO_IMPORT, false)
            .apply()
        _gmailAutoImportEnabled.value = false
    }

    fun getGmailEmail(): String = prefs.getString(KEY_GMAIL_EMAIL, "").orEmpty()

    fun getGmailAppPassword(): String {
        val enc = prefs.getString(KEY_GMAIL_APP_PASSWORD, "").orEmpty()
        return if (enc.isBlank()) "" else cryptoManager.decrypt(enc)
    }

    fun hasGmailCredentials(): Boolean = getGmailEmail().isNotBlank() && getGmailAppPassword().isNotBlank()

    fun getLastGmailSyncTimestamp(): Long = prefs.getLong(KEY_LAST_GMAIL_SYNC_TS, 0L)

    fun setLastGmailSyncTimestamp(ts: Long) {
        prefs.edit().putLong(KEY_LAST_GMAIL_SYNC_TS, ts).apply()
    }

    fun getProcessedGmailMessageIds(): Set<String> =
        prefs.getStringSet(KEY_PROCESSED_GMAIL_IDS, emptySet())?.toSet() ?: emptySet()

    fun markGmailMessageProcessed(msgKey: String) {
        val current = getProcessedGmailMessageIds().toMutableSet()
        current.add(msgKey)
        // Bound stored keys cleanly
        val trimmed = if (current.size > 400) current.toList().takeLast(300).toSet() else current
        prefs.edit().putStringSet(KEY_PROCESSED_GMAIL_IDS, trimmed).apply()
    }

    fun upsertGmailCardRule(cardId: String, senderKeyword: String, plainPdfPassword: String?, enabled: Boolean) {
        val existing = _gmailCardRules.value.firstOrNull { it.cardId == cardId }
        val encPwd = when {
            plainPdfPassword == null -> existing?.encryptedPdfPassword.orEmpty()
            plainPdfPassword.isBlank() -> ""
            else -> cryptoManager.encrypt(plainPdfPassword)
        }
        val updatedRule = GmailCardRule(
            cardId = cardId,
            senderKeyword = senderKeyword.trim(),
            encryptedPdfPassword = encPwd,
            enabled = enabled,
            lastImportedMonth = existing?.lastImportedMonth.orEmpty()
        )
        val updatedList = _gmailCardRules.value.filterNot { it.cardId == cardId } + updatedRule
        saveGmailCardRules(updatedList)
    }

    fun markGmailCardImportedMonth(cardId: String, yearMonth: String) {
        val updatedList = _gmailCardRules.value.map { rule ->
            if (rule.cardId == cardId) rule.copy(lastImportedMonth = yearMonth) else rule
        }
        saveGmailCardRules(updatedList)
    }

    fun decryptCardPdfPassword(rule: GmailCardRule): String? {
        if (rule.encryptedPdfPassword.isBlank()) return null
        return cryptoManager.decrypt(rule.encryptedPdfPassword).takeIf { it.isNotBlank() }
    }

    private fun saveGmailCardRules(rules: List<GmailCardRule>) {
        prefs.edit().putString(KEY_GMAIL_CARD_RULES_JSON, Json.encodeToString(rules)).apply()
        _gmailCardRules.value = rules
    }

    private fun readGmailCardRules(): List<GmailCardRule> {
        val raw = prefs.getString(KEY_GMAIL_CARD_RULES_JSON, null) ?: return emptyList()
        return runCatching { Json.decodeFromString<List<GmailCardRule>>(raw) }.getOrDefault(emptyList())
    }

    fun setCardVisualStyle(cardId: String, themeId: String, network: String) {
        val updated = _cardVisualStyles.value.filterNot { it.cardId == cardId } +
            CardVisualStyle(cardId = cardId, themeId = themeId, network = network)
        prefs.edit().putString(KEY_CARD_VISUAL_STYLES_JSON, Json.encodeToString(updated)).apply()
        _cardVisualStyles.value = updated
    }

    private fun readCardVisualStyles(): List<CardVisualStyle> {
        val raw = prefs.getString(KEY_CARD_VISUAL_STYLES_JSON, null) ?: return emptyList()
        return runCatching { Json.decodeFromString<List<CardVisualStyle>>(raw) }.getOrDefault(emptyList())
    }

    fun getEnabledSmsSenders(): Set<String> =
        _smsSenderRules.value.filter { it.enabled }.map { it.senderId }.toSet()

    fun toggleSmsSender(senderId: String) {
        val updated = _smsSenderRules.value.map { rule ->
            if (rule.senderId.equals(senderId, ignoreCase = true)) {
                rule.copy(enabled = !rule.enabled)
            } else {
                rule
            }
        }
        saveSmsSenderRules(updated)
    }

    fun addSmsSender(senderId: String, label: String): Boolean {
        val normalized = senderId.trim().uppercase()
        if (normalized.length < 2) return false
        val current = _smsSenderRules.value
        if (current.any { it.senderId.equals(normalized, ignoreCase = true) }) return false
        val cleanLabel = label.trim().ifBlank { "$normalized Alerts" }
        saveSmsSenderRules(current + SmsSenderRule(senderId = normalized, label = cleanLabel, enabled = true, isDefault = false))
        return true
    }

    fun removeSmsSender(senderId: String) {
        val updated = _smsSenderRules.value.filterNot {
            it.senderId.equals(senderId, ignoreCase = true) && !it.isDefault
        }
        saveSmsSenderRules(updated)
    }

    private fun saveSmsSenderRules(rules: List<SmsSenderRule>) {
        prefs.edit().putString(KEY_SMS_SENDERS_JSON, Json.encodeToString(rules)).apply()
        _smsSenderRules.value = rules
    }

    private fun readSmsSenderRules(): List<SmsSenderRule> {
        val raw = prefs.getString(KEY_SMS_SENDERS_JSON, null)
        if (!raw.isNullOrBlank()) {
            val parsed = runCatching { Json.decodeFromString<List<SmsSenderRule>>(raw) }.getOrNull()
            if (!parsed.isNullOrEmpty()) return parsed
        }
        return DEFAULT_SMS_SENDER_RULES
    }

    fun setWeeklyAutoBackupEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_WEEKLY_AUTO_BACKUP, enabled).apply()
        _weeklyAutoBackupEnabled.value = enabled
    }

    fun getLastBackupTimestamp(): Long = _lastBackupTimestamp.value

    fun setLastBackupTimestamp(ts: Long) {
        prefs.edit().putLong(KEY_LAST_BACKUP_TS, ts).apply()
        _lastBackupTimestamp.value = ts
    }

    fun getLastBackgroundTimestamp(): Long = prefs.getLong(KEY_LAST_BG_TS, 0L)

    fun setLastBackgroundTimestamp(ts: Long) {
        prefs.edit().putLong(KEY_LAST_BG_TS, ts).apply()
    }

    fun getActiveUserId(): String = prefs.getString(KEY_ACTIVE_USER_ID, LOCAL_DEFAULT_USER_ID) ?: LOCAL_DEFAULT_USER_ID

    fun setActiveUserId(userId: String) {
        prefs.edit().putString(KEY_ACTIVE_USER_ID, userId).apply()
        _activeUserId.value = userId
    }

    fun getUserEmail(): String = prefs.getString(KEY_USER_EMAIL, "").orEmpty()

    fun getUserDisplayName(): String = prefs.getString(KEY_USER_NAME, "Personal Profile").orEmpty()

    fun setUserProfile(name: String, email: String) {
        prefs.edit()
            .putString(KEY_USER_NAME, name)
            .putString(KEY_USER_EMAIL, email)
            .apply()
    }

    fun saveSupabaseSession(accessToken: String, refreshToken: String, userId: String, email: String, expiresAtEpochSec: Long) {
        prefs.edit()
            .putString(KEY_SB_ACCESS_TOKEN, cryptoManager.encrypt(accessToken))
            .putString(KEY_SB_REFRESH_TOKEN, cryptoManager.encrypt(refreshToken))
            .putString(KEY_SB_USER_ID, userId)
            .putString(KEY_USER_EMAIL, email)
            .putLong(KEY_SB_EXPIRES_AT, expiresAtEpochSec)
            .apply()
        _hasSupabaseSession.value = accessToken.isNotBlank() && userId.isNotBlank()
    }

    fun getSupabaseAccessToken(): String {
        val enc = prefs.getString(KEY_SB_ACCESS_TOKEN, "").orEmpty()
        return if (enc.isBlank()) "" else cryptoManager.decrypt(enc)
    }

    fun getSupabaseRefreshToken(): String {
        val enc = prefs.getString(KEY_SB_REFRESH_TOKEN, "").orEmpty()
        return if (enc.isBlank()) "" else cryptoManager.decrypt(enc)
    }

    fun getSupabaseUserId(): String = prefs.getString(KEY_SB_USER_ID, "").orEmpty()

    fun getSupabaseExpiresAt(): Long = prefs.getLong(KEY_SB_EXPIRES_AT, 0L)

    fun clearSupabaseSession() {
        prefs.edit()
            .remove(KEY_SB_ACCESS_TOKEN)
            .remove(KEY_SB_REFRESH_TOKEN)
            .remove(KEY_SB_USER_ID)
            .remove(KEY_SB_EXPIRES_AT)
            .apply()
        _hasSupabaseSession.value = false
    }

    fun getLastSyncTimestamp(): Long = prefs.getLong(KEY_LAST_SYNC_TS, 0L)

    fun setLastSyncTimestamp(ts: Long) {
        prefs.edit().putLong(KEY_LAST_SYNC_TS, ts).apply()
    }

    fun getDeviceId(): String {
        val existing = prefs.getString(KEY_DEVICE_ID, null)
        if (!existing.isNullOrBlank()) return existing
        val created = java.util.UUID.randomUUID().toString()
        prefs.edit().putString(KEY_DEVICE_ID, created).apply()
        return created
    }

    fun isDemoDataLoaded(): Boolean = prefs.getBoolean(KEY_DEMO_LOADED, false)

    fun setDemoDataLoaded(loaded: Boolean) {
        prefs.edit().putBoolean(KEY_DEMO_LOADED, loaded).apply()
    }

    fun getDemoBudgetId(): String = prefs.getString(KEY_DEMO_BUDGET_ID, "").orEmpty()

    fun setDemoBudgetId(id: String?) {
        val e = prefs.edit()
        if (id.isNullOrBlank()) e.remove(KEY_DEMO_BUDGET_ID) else e.putString(KEY_DEMO_BUDGET_ID, id)
        e.apply()
    }

    fun clearAllPreferences() {
        prefs.edit().clear().apply()
        _themeMode.value = AppThemeMode.SYSTEM
        _isAppLockEnabled.value = false
        _isBiometricEnabled.value = false
        _smsConsentGranted.value = false
        _smsAutoAddVerified.value = true
        _smsSenderRules.value = DEFAULT_SMS_SENDER_RULES
        _gmailAutoImportEnabled.value = false
        _gmailCardRules.value = emptyList()
        _cardVisualStyles.value = emptyList()
        _weeklyAutoBackupEnabled.value = true
        _lastBackupTimestamp.value = 0L
        _autoLockMinutes.value = 1
        _hasSupabaseSession.value = false
        _activeUserId.value = LOCAL_DEFAULT_USER_ID
    }

    companion object {
        const val LOCAL_DEFAULT_USER_ID = "00000000-0000-4000-8000-000000000001"
        val DEFAULT_SMS_SENDER_RULES = listOf(
            SmsSenderRule("HDFC", "HDFC Bank", enabled = true, isDefault = true),
            SmsSenderRule("SBI", "State Bank of India", enabled = true, isDefault = true),
            SmsSenderRule("ICICI", "ICICI Bank", enabled = true, isDefault = true),
            SmsSenderRule("AXIS", "Axis Bank", enabled = true, isDefault = true),
            SmsSenderRule("KOTAK", "Kotak Mahindra Bank", enabled = true, isDefault = true),
            SmsSenderRule("UPI", "UPI Alerts", enabled = true, isDefault = true)
        )
        private const val KEY_PIN_HASH = "pin_hash"
        private const val KEY_PIN_SALT = "pin_salt"
        private const val KEY_APP_LOCK_ENABLED = "app_lock_enabled"
        private const val KEY_BIOMETRIC_ENABLED = "biometric_enabled"
        private const val KEY_AUTO_LOCK_MIN = "auto_lock_minutes"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_SMS_CONSENT = "sms_consent"
        private const val KEY_SMS_AUTO_ADD = "sms_auto_add_verified"
        private const val KEY_LAST_SMS_SCAN_TS = "last_sms_scan_ts"
        private const val KEY_SMS_SENDERS_JSON = "sms_senders_json"
        private const val KEY_GMAIL_AUTO_IMPORT = "gmail_auto_import_enabled"
        private const val KEY_GMAIL_EMAIL = "gmail_email"
        private const val KEY_GMAIL_APP_PASSWORD = "gmail_app_password"
        private const val KEY_LAST_GMAIL_SYNC_TS = "last_gmail_sync_ts"
        private const val KEY_PROCESSED_GMAIL_IDS = "processed_gmail_ids"
        private const val KEY_GMAIL_CARD_RULES_JSON = "gmail_card_rules_json"
        private const val KEY_CARD_VISUAL_STYLES_JSON = "card_visual_styles_json"
        private const val KEY_WEEKLY_AUTO_BACKUP = "weekly_auto_backup_enabled"
        private const val KEY_LAST_BACKUP_TS = "last_backup_ts"
        private const val KEY_LAST_BG_TS = "last_bg_ts"
        private const val KEY_ACTIVE_USER_ID = "active_user_id"
        private const val KEY_USER_EMAIL = "user_email"
        private const val KEY_USER_NAME = "user_name"
        private const val KEY_SB_ACCESS_TOKEN = "sb_access_token"
        private const val KEY_SB_REFRESH_TOKEN = "sb_refresh_token"
        private const val KEY_SB_USER_ID = "sb_user_id"
        private const val KEY_SB_EXPIRES_AT = "sb_expires_at"
        private const val KEY_LAST_SYNC_TS = "last_sync_ts"
        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_DEMO_LOADED = "demo_loaded"
        private const val KEY_DEMO_BUDGET_ID = "demo_budget_id"
    }
}
