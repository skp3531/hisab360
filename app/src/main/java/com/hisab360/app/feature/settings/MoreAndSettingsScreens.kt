package com.hisab360.app.feature.settings

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Savings
import androidx.compose.material.icons.outlined.Sms
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hisab360.app.core.designsystem.ExpenseRed
import com.hisab360.app.core.designsystem.HisabCard
import com.hisab360.app.core.designsystem.IncomeGreen
import com.hisab360.app.core.designsystem.SectionHeader
import com.hisab360.app.core.designsystem.WarningAmber
import com.hisab360.app.core.security.AppThemeMode
import com.hisab360.app.core.sync.SyncRunStatus
import com.hisab360.app.core.utilities.DateTimeUtils

@Composable
fun MoreScreen(
    onOpenBudgets: () -> Unit,
    onOpenReports: () -> Unit,
    onOpenImport: () -> Unit,
    onOpenCloudSync: () -> Unit,
    onOpenSecurity: () -> Unit,
    onOpenSmsSettings: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (state.statusMessage != null) {
            item {
                HisabCard {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(state.statusMessage.orEmpty(), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        TextButton(onClick = viewModel::clearMessage) { Text("OK") }
                    }
                }
            }
        }

        item { SectionHeader(title = "Planning & Insights") }
        item {
            MoreMenuItem("Budgets & Category Caps", "Track monthly limits and alerts", Icons.Outlined.Savings, onOpenBudgets)
        }
        item {
            MoreMenuItem("Reports & Exports", "Charts, PDF, CSV, and XLSX exports", Icons.Outlined.BarChart, onOpenReports)
        }
        item {
            MoreMenuItem("Statement Import", "Import CSV, XLSX, or text PDFs via SAF", Icons.Outlined.UploadFile, onOpenImport)
        }

        item { SectionHeader(title = "Sync, Privacy & Controls") }
        item {
            MoreMenuItem("Cloud Backup & Sync", "Supabase Auth, RLS sync & conflict resolution", Icons.Outlined.CloudSync, onOpenCloudSync)
        }
        item {
            MoreMenuItem("Security & App Lock", "PIN lock, Biometric unlock, Theme & Data", Icons.Outlined.Lock, onOpenSecurity)
        }
        item {
            MoreMenuItem("SMS Transaction Detection", "Optional bank SMS parsing & review", Icons.Outlined.Sms, onOpenSmsSettings)
        }

        item { SectionHeader(title = "Ledger Integrity & Demo") }
        item {
            HisabCard {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Double-Entry Trial Balance", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    if (state.trialBalanceText.isNotBlank()) {
                        Text(state.trialBalanceText, style = MaterialTheme.typography.bodySmall, color = IncomeGreen)
                    }
                    OutlinedButton(onClick = viewModel::verifyTrialBalance) {
                        Text("Verify Debits = Credits")
                    }
                }
            }
        }
        item {
            HisabCard {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Demo Dataset", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Try Hisab 360 with clearly labeled sample accounts and transactions.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = viewModel::loadDemoData, enabled = !state.isDemoLoaded) {
                            Text("Load Demo Data")
                        }
                        OutlinedButton(onClick = viewModel::removeDemoData, enabled = state.isDemoLoaded) {
                            Text("Remove Demo")
                        }
                    }
                }
            }
        }
        item {
            HisabCard {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("Hisab 360 v1.0.0", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text("Your Money. One Dashboard. • INR (₹) • DD/MM/YYYY • Offline-first", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun MoreMenuItem(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit
) {
    HisabCard(onClick = onClick) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CloudSyncScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var email by remember { mutableStateOf(state.userEmail) }
    var password by remember { mutableStateOf("") }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Cloud Backup & Sync") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back") }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (state.statusMessage != null) {
                item {
                    HisabCard {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(state.statusMessage.orEmpty(), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            TextButton(onClick = viewModel::clearMessage) { Text("OK") }
                        }
                    }
                }
            }

            if (!state.isSupabaseConfigured) {
                item {
                    HisabCard {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Cloud Sync Disabled (Offline Mode)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = WarningAmber)
                            Text(
                                "Supabase URL & anon key are not configured in supabase.properties. " +
                                    "All financial data remains safely stored in your local Room database. " +
                                    "To enable multi-device sync, create supabase.properties with SUPABASE_URL and SUPABASE_ANON_KEY and run the SQL migrations in supabase/migrations/.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            } else if (!state.isSignedIn) {
                item {
                    HisabCard {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Sign in to Supabase Cloud", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = password, onValueChange = { password = it }, label = { Text("Password") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { viewModel.signIn(email, password) }) { Text("Sign In") }
                                OutlinedButton(onClick = { viewModel.signUp(email, password) }) { Text("Register") }
                                TextButton(onClick = { viewModel.resetPassword(email) }) { Text("Reset") }
                            }
                        }
                    }
                }
            } else {
                item {
                    HisabCard {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Signed in: ${state.userEmail}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text("Pending queued ops: ${state.pendingSyncCount}", style = MaterialTheme.typography.bodySmall)
                            if (state.lastSyncTimestamp > 0L) {
                                Text("Last sync: ${DateTimeUtils.formatDateTime(state.lastSyncTimestamp)}", style = MaterialTheme.typography.bodySmall)
                            }
                            when (val st = state.syncStatus) {
                                is SyncRunStatus.Syncing ->
                                    Text("Syncing with Supabase...", style = MaterialTheme.typography.bodySmall)
                                is SyncRunStatus.Completed ->
                                    Text("Pushed ${st.pushedCount} records, conflicts ${st.conflictCount}", style = MaterialTheme.typography.bodySmall, color = IncomeGreen)
                                is SyncRunStatus.Error ->
                                    Text(st.message, style = MaterialTheme.typography.bodySmall, color = ExpenseRed)
                                is SyncRunStatus.Disabled ->
                                    Text(st.reason, style = MaterialTheme.typography.bodySmall, color = WarningAmber)
                                SyncRunStatus.Idle -> Unit
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = viewModel::syncNow) { Text("Sync Now") }
                                OutlinedButton(onClick = viewModel::signOut) { Text("Sign Out") }
                            }
                        }
                    }
                }
            }

            if (state.conflicts.isNotEmpty()) {
                item { SectionHeader(title = "Sync Conflicts Requiring Review (${state.conflicts.size})") }
                items(state.conflicts, key = { it.id }) { conflict ->
                    HisabCard {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("${conflict.entityType} • ${conflict.entityId.take(8)}", style = MaterialTheme.typography.titleSmall, color = ExpenseRed)
                            Text(conflict.lastError ?: "Server version diverged from local edit", style = MaterialTheme.typography.bodySmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { viewModel.resolveConflictKeepLocal(conflict) }) { Text("Keep Local") }
                                OutlinedButton(onClick = { viewModel.resolveConflictAcceptServer(conflict) }) { Text("Accept Server") }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SecuritySettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showSetPin by remember { mutableStateOf(false) }
    var showWipeConfirm by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Security & Preferences") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back") } }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (state.statusMessage != null) {
                item {
                    HisabCard {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(state.statusMessage.orEmpty(), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            TextButton(onClick = viewModel::clearMessage) { Text("OK") }
                        }
                    }
                }
            }

            item {
                HisabCard {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Theme", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AppThemeMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = state.themeMode == mode,
                                    onClick = { viewModel.setThemeMode(mode) },
                                    label = { Text(mode.name) }
                                )
                            }
                        }
                    }
                }
            }

            item {
                HisabCard {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("App Lock & Biometrics", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("PIN Lock (${if (state.appLockEnabled) "Enabled" else "Off"})")
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { showSetPin = true }) { Text(if (state.appLockEnabled) "Change PIN" else "Set PIN") }
                                if (state.appLockEnabled) {
                                    TextButton(onClick = viewModel::disablePin) { Text("Disable") }
                                }
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Biometric Unlock")
                            Switch(checked = state.biometricEnabled, onCheckedChange = viewModel::setBiometricEnabled, enabled = state.appLockEnabled)
                        }
                    }
                }
            }

            item {
                HisabCard {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Data Control", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { viewModel.exportAllBackupJson(context) }) { Text("Export Summary") }
                            OutlinedButton(onClick = { showWipeConfirm = true }) { Text("Delete All Data", color = ExpenseRed) }
                        }
                    }
                }
            }
        }
    }

    if (showSetPin) {
        var pinInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showSetPin = false },
            title = { Text("Set 4–6 Digit App PIN") },
            text = {
                OutlinedTextField(
                    value = pinInput,
                    onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) pinInput = it },
                    label = { Text("PIN") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.configurePin(pinInput)
                    showSetPin = false
                }) { Text("Save PIN") }
            },
            dismissButton = { TextButton(onClick = { showSetPin = false }) { Text("Cancel") } }
        )
    }

    if (showWipeConfirm) {
        AlertDialog(
            onDismissRequest = { showWipeConfirm = false },
            title = { Text("Delete All Local Data?") },
            text = { Text("This permanently deletes all local accounts, transactions, loans, cards, and budgets on this device.") },
            confirmButton = {
                Button(onClick = {
                    viewModel.wipeAllLocalData()
                    showWipeConfirm = false
                }) { Text("Delete Everything") }
            },
            dismissButton = { TextButton(onClick = { showWipeConfirm = false }) { Text("Cancel") } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmsSettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val smsPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants.values.all { it }
        if (granted) viewModel.setSmsConsent(true)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("SMS Transaction Detection") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back") } }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            HisabCard {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Privacy & Explicit Consent", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(
                        "Hisab 360 works 100% offline without SMS permissions. If you opt in, only bank transaction alerts (debits, credits, UPI, card spends, EMIs) are parsed on-device. OTPs, verification codes, and personal messages are strictly ignored and never stored.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Enable Bank SMS Detection")
                        Switch(
                            checked = state.smsConsentGranted,
                            onCheckedChange = { enabled ->
                                if (enabled && !state.hasSmsPermission) {
                                    smsPermLauncher.launch(arrayOf(Manifest.permission.RECEIVE_SMS, Manifest.permission.READ_SMS))
                                } else {
                                    viewModel.setSmsConsent(enabled)
                                }
                            }
                        )
                    }
                    Button(
                        onClick = viewModel::scanRecentSmsNow,
                        enabled = state.smsConsentGranted && state.hasSmsPermission
                    ) {
                        Text("Scan Last 30 Days Bank SMS")
                    }
                    if (state.statusMessage != null) {
                        Text(state.statusMessage.orEmpty(), style = MaterialTheme.typography.bodySmall, color = IncomeGreen)
                    }
                }
            }
        }
    }
}
