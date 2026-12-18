package com.hisab360.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.hisab360.app.core.designsystem.Hisab360Theme
import com.hisab360.app.core.network.SupabaseClient
import com.hisab360.app.core.security.AppThemeMode
import com.hisab360.app.core.security.BiometricHelper
import com.hisab360.app.core.security.SecurityPreferences
import com.hisab360.app.core.sync.SyncEngine
import com.hisab360.app.core.utilities.AppResult
import com.hisab360.app.data.repository.LedgerRepository
import com.hisab360.app.feature.authentication.AppLockScreen
import com.hisab360.app.feature.authentication.CloudLoginScreen
import com.hisab360.app.feature.dashboard.HisabMainScaffold
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    @Inject lateinit var prefs: SecurityPreferences
    @Inject lateinit var ledgerRepository: LedgerRepository
    @Inject lateinit var supabaseClient: SupabaseClient
    @Inject lateinit var syncEngine: SyncEngine

    private val isUnlockedState = mutableStateOf(true)
    private val pendingStatementUriState = mutableStateOf<android.net.Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        isUnlockedState.value = !prefs.isAppLockEnabled.value
        processIncomingIntent(intent)
        setContent {
            val themeMode by prefs.themeMode.collectAsStateWithLifecycle()
            val lockEnabled by prefs.isAppLockEnabled.collectAsStateWithLifecycle()
            val biometricEnabled by prefs.isBiometricEnabled.collectAsStateWithLifecycle()
            val hasCloudSession by prefs.hasSupabaseSession.collectAsStateWithLifecycle()

            var isUnlocked by isUnlockedState
            var continuedOffline by rememberSaveable { mutableStateOf(false) }

            LaunchedEffect(Unit) {
                ledgerRepository.ensureBootstrapped()
            }

            LaunchedEffect(hasCloudSession) {
                if (hasCloudSession) {
                    val uid = prefs.getSupabaseUserId()
                    val email = prefs.getUserEmail()
                    if (uid.isNotBlank()) {
                        ledgerRepository.attachAuthenticatedUser(uid, email)
                    }
                    syncEngine.syncNow()
                }
            }

            LaunchedEffect(lockEnabled) {
                if (!lockEnabled) isUnlocked = true
            }

            val darkTheme = when (themeMode) {
                AppThemeMode.SYSTEM -> isSystemInDarkTheme()
                AppThemeMode.LIGHT -> false
                AppThemeMode.DARK -> true
            }

            val view = LocalView.current
            if (!view.isInEditMode) {
                SideEffect {
                    val controller = WindowCompat.getInsetsController(window, view)
                    controller.isAppearanceLightStatusBars = !darkTheme
                    controller.isAppearanceLightNavigationBars = !darkTheme
                }
            }

            Hisab360Theme(darkTheme = darkTheme) {
                when {
                    lockEnabled && !isUnlocked -> {
                        AppLockScreen(
                            biometricAvailable = biometricEnabled && BiometricHelper.isBiometricAvailable(this),
                            onVerifyPin = { pin -> prefs.verifyPin(pin) },
                            onBiometricClick = { onError ->
                                BiometricHelper.authenticate(
                                    activity = this,
                                    onSuccess = { isUnlocked = true },
                                    onError = onError
                                )
                            },
                            onUnlocked = { isUnlocked = true }
                        )
                    }
                    supabaseClient.isConfigured() && !hasCloudSession && !continuedOffline -> {
                        CloudLoginScreen(
                            onAuthenticated = { continuedOffline = false },
                            onContinueOffline = { continuedOffline = true }
                        )
                    }
                    else -> {
                        HisabMainScaffold(
                            pendingStatementUri = pendingStatementUriState.value,
                            onConsumePendingStatementUri = { pendingStatementUriState.value = null }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        processIncomingIntent(intent)
    }

    private fun processIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val data = intent.data
        if (data != null && data.scheme == "hisab360" && data.host == "auth") {
            val fragmentOrQuery = data.encodedFragment ?: data.encodedQuery ?: return
            lifecycleScope.launch {
                val res = supabaseClient.handleAuthDeepLink(fragmentOrQuery)
                if (res is AppResult.Success) {
                    ledgerRepository.attachAuthenticatedUser(res.data.userId, res.data.email)
                    syncEngine.syncNow()
                }
            }
            return
        }

        when (intent.action) {
            Intent.ACTION_VIEW -> if (data != null) {
                pendingStatementUriState.value = data
            }
            Intent.ACTION_SEND -> {
                @Suppress("DEPRECATION")
                val streamUri = intent.getParcelableExtra<android.net.Uri>(Intent.EXTRA_STREAM)
                if (streamUri != null) {
                    pendingStatementUriState.value = streamUri
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (prefs.isAppLockEnabled.value) {
            val lastBg = prefs.getLastBackgroundTimestamp()
            val timeoutMs = prefs.autoLockMinutes.value * 60_000L
            if (lastBg > 0L && System.currentTimeMillis() - lastBg >= timeoutMs) {
                isUnlockedState.value = false
            }
        }
    }

    override fun onPause() {
        super.onPause()
        prefs.setLastBackgroundTimestamp(System.currentTimeMillis())
    }
}
