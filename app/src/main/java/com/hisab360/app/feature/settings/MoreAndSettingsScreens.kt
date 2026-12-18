package com.hisab360.app.feature.settings

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Autorenew
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.EventRepeat
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.ManageAccounts
import androidx.compose.material.icons.outlined.MarkEmailRead
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Savings
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Sms
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.material3.TopAppBarDefaults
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
import com.hisab360.app.core.database.entity.SyncOperationEntity
import com.hisab360.app.core.designsystem.AppHeader
import com.hisab360.app.core.designsystem.ConfirmationDialog
import com.hisab360.app.core.designsystem.HisabCard
import com.hisab360.app.core.designsystem.HisabTheme
import com.hisab360.app.core.designsystem.SectionHeader
import com.hisab360.app.core.designsystem.StatusBadge
import com.hisab360.app.core.security.AppThemeMode
import com.hisab360.app.core.sync.SyncRunStatus
import com.hisab360.app.core.utilities.DateTimeUtils
import com.hisab360.app.core.utilities.MoneyFormatter
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

@Composable
fun MoreScreen(
    onOpenBudgets: () -> Unit,
    onOpenRecurring: () -> Unit = {},
    onOpenLoans: () -> Unit,
    onOpenAccounts: () -> Unit,
    onOpenReports: () -> Unit,
    onOpenImport: () -> Unit,
    onOpenAccountSettings: () -> Unit,
    onOpenSecurity: () -> Unit,
    onOpenSmsSettings: () -> Unit,
    onOpenGmailSync: () -> Unit = {},
    onOpenCreditCards: () -> Unit = onOpenAccounts,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showThemeDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(HisabTheme.colors.background),
        contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            AppHeader(
                title = "More",
                subtitle = if (state.isSignedIn) state.userEmail else "Offline mode active"
            )
        }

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

        if (state.trialBalanceText.isNotBlank()) {
            item {
                HisabCard(containerColor = HisabTheme.colors.accentContainer) {
                    Text(
                        text = state.trialBalanceText,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = HisabTheme.colors.accent,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        }

        // FINANCIAL TOOLS
        item { GroupTitle("FINANCIAL TOOLS") }
        item {
            HisabCard {
                Column {
                    MoreRow("Budgets", "Monthly limits & category caps", Icons.Outlined.Savings, onOpenBudgets)
                    RowDivider()
                    MoreRow("Recurring", "Salary, rent, SIPs, EMIs & monthly bills", Icons.Outlined.Autorenew, onOpenRecurring)
                    RowDivider()
                    MoreRow("Loans & EMIs", "Schedules, EMIs & prepayments", Icons.Outlined.EventRepeat, onOpenLoans)
                    RowDivider()
                    MoreRow("Credit Cards", "Cards deck, bill dues, spends & EMIs", Icons.Outlined.CreditCard, onOpenCreditCards)
                    RowDivider()
                    MoreRow("Reports & Exports", "Full analytics, PDF, CSV & XLSX", Icons.Outlined.BarChart, onOpenReports)
                    RowDivider()
                    MoreRow("Statement Import", "CSV, XLSX or text PDF bank statements", Icons.Outlined.UploadFile, onOpenImport)
                }
            }
        }

        // AUTOMATION
        item { GroupTitle("AUTOMATION") }
        item {
            HisabCard {
                Column {
                    MoreRow(
                        title = "Auto SMS Transactions",
                        subtitle = when {
                            !state.smsConsentGranted -> "Off • Tap to auto-check bank SMS"
                            state.smsAutoAddVerified -> "ON • Auto-adds verified bank SMS"
                            else -> "ON • Queues bank SMS for review"
                        },
                        icon = Icons.Outlined.Sms,
                        onClick = onOpenSmsSettings
                    )
                    RowDivider()
                    MoreRow(
                        title = "Gmail Card Statements",
                        subtitle = if (state.gmailAutoImportEnabled && state.hasGmailConnected) {
                            "ON • Monthly auto-import (${state.gmailEmail})"
                        } else {
                            "Auto-import monthly PDF/CSV card statements"
                        },
                        icon = Icons.Outlined.MarkEmailRead,
                        onClick = onOpenGmailSync
                    )
                }
            }
        }

        // DATA & SAFETY
        item { GroupTitle("DATA & SAFETY") }
        item {
            HisabCard {
                Column {
                    MoreRow("Data Export", "Export full JSON backup of ledger", Icons.Outlined.FileDownload) {
                        viewModel.exportAllBackupJson(context)
                    }
                    RowDivider()
                    MoreRow("Ledger Verification", "Verify double-entry Debits = Credits", Icons.Outlined.VerifiedUser) {
                        viewModel.verifyTrialBalance()
                    }
                }
            }
        }

        // SETTINGS
        item { GroupTitle("SETTINGS") }
        item {
            HisabCard {
                Column {
                    MoreRow(
                        title = "Security & Privacy",
                        subtitle = if (state.appLockEnabled) {
                            "App Lock ON • PIN, biometrics & data deletion"
                        } else {
                            "PIN lock, biometrics, App Lock & data deletion"
                        },
                        icon = Icons.Outlined.Security,
                        onClick = onOpenSecurity
                    )
                    RowDivider()
                    MoreRow("Theme", "Current: ${state.themeMode.name}", Icons.Outlined.Palette) {
                        showThemeDialog = true
                    }
                    RowDivider()
                    MoreRow(
                        title = "Account Settings",
                        subtitle = if (state.isSignedIn) {
                            "Auto-sync ON • ${state.userEmail}"
                        } else {
                            "Cloud sign-in, auto-sync & sample data"
                        },
                        icon = Icons.Outlined.ManageAccounts,
                        onClick = onOpenAccountSettings
                    )
                }
            }
        }

        item {
            Text(
                text = "Hisab 360 v1.0.0 • Your Money. One Dashboard.",
                style = MaterialTheme.typography.bodySmall,
                color = HisabTheme.colors.textSecondary,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
            )
        }
    }

    if (showThemeDialog) {
        AlertDialog(
            onDismissRequest = { showThemeDialog = false },
            containerColor = HisabTheme.colors.surface,
            title = { Text("App Theme") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = state.themeMode == mode,
                            onClick = {
                                viewModel.setThemeMode(mode)
                                showThemeDialog = false
                            },
                            label = { Text(mode.name) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showThemeDialog = false }) { Text("Done") }
            }
        )
    }
}

@Composable
private fun GroupTitle(label: String) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = HisabTheme.colors.textSecondary,
        modifier = Modifier.padding(horizontal = 4.dp)
    )
}

@Composable
private fun RowDivider() {
    HorizontalDivider(
        thickness = 1.dp,
        color = HisabTheme.colors.border.copy(alpha = 0.6f),
        modifier = Modifier.padding(start = 52.dp)
    )
}

@Composable
private fun MoreRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = HisabTheme.colors.accent,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = HisabTheme.colors.textPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = HisabTheme.colors.textSecondary)
        }
        Icon(
            imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
            contentDescription = null,
            tint = HisabTheme.colors.textSecondary,
            modifier = Modifier.size(20.dp)
        )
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
    var pendingKeepLocal by remember { mutableStateOf<SyncOperationEntity?>(null) }
    var pendingAcceptServer by remember { mutableStateOf<SyncOperationEntity?>(null) }

    val statusLabel: String
    val statusBg: androidx.compose.ui.graphics.Color
    val statusFg: androidx.compose.ui.graphics.Color
    when {
        !state.isSupabaseConfigured || !state.isSignedIn -> {
            statusLabel = "Offline"
            statusBg = HisabTheme.colors.surfaceMuted
            statusFg = HisabTheme.colors.textSecondary
        }
        state.conflicts.isNotEmpty() || state.syncStatus is SyncRunStatus.Error -> {
            statusLabel = "Attention Required"
            statusBg = HisabTheme.colors.warningBg
            statusFg = HisabTheme.colors.warning
        }
        state.syncStatus is SyncRunStatus.Syncing -> {
            statusLabel = "Syncing"
            statusBg = HisabTheme.colors.accentContainer
            statusFg = HisabTheme.colors.accent
        }
        else -> {
            statusLabel = "Synced"
            statusBg = HisabTheme.colors.incomeBg
            statusFg = HisabTheme.colors.income
        }
    }

    Scaffold(
        containerColor = HisabTheme.colors.background,
        topBar = {
            TopAppBar(
                title = { Text("Cloud Backup & Sync") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = HisabTheme.colors.background)
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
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

            if (state.conflicts.isNotEmpty()) {
                item {
                    HisabCard(containerColor = HisabTheme.colors.warningBg) {
                        Text(
                            text = "${state.conflicts.size} sync conflicts require manual review before overwriting ledger records.",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = HisabTheme.colors.warning,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }

            if (!state.isSupabaseConfigured) {
                item {
                    HisabCard {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatusBadge(statusLabel, statusBg, statusFg)
                            Text("Offline Storage Active", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Supabase credentials are not configured in supabase.properties. Financial data remains safely stored in your local Room database.",
                                style = MaterialTheme.typography.bodySmall,
                                color = HisabTheme.colors.textSecondary
                            )
                        }
                    }
                }
            } else if (!state.isSignedIn) {
                item {
                    HisabCard {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            StatusBadge(statusLabel, statusBg, statusFg)
                            Text("Sign in to Supabase Cloud", style = MaterialTheme.typography.titleMedium)
                            OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email") }, shape = RoundedCornerShape(12.dp), singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = password, onValueChange = { password = it }, label = { Text("Password") }, shape = RoundedCornerShape(12.dp), visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { viewModel.signIn(email, password) }, shape = RoundedCornerShape(12.dp)) { Text("Sign In") }
                                OutlinedButton(onClick = { viewModel.signUp(email, password) }, shape = RoundedCornerShape(12.dp)) { Text("Register") }
                                TextButton(onClick = { viewModel.resetPassword(email) }) { Text("Reset") }
                            }
                        }
                    }
                }
            } else {
                item {
                    HisabCard {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(state.userEmail, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                StatusBadge(statusLabel, statusBg, statusFg)
                            }
                            Text(
                                "Last Successful Sync: ${if (state.lastSyncTimestamp > 0L) DateTimeUtils.formatDateTime(state.lastSyncTimestamp) else "Never"}",
                                style = MaterialTheme.typography.bodySmall,
                                color = HisabTheme.colors.textSecondary
                            )
                            Text(
                                "Pending Changes: ${state.pendingSyncCount} • Conflicts Requiring Review: ${state.conflicts.size}",
                                style = MaterialTheme.typography.bodySmall,
                                color = HisabTheme.colors.textSecondary
                            )
                            when (val st = state.syncStatus) {
                                is SyncRunStatus.Completed ->
                                    Text("Last run: Pushed ${st.pushedCount} records, conflicts ${st.conflictCount}", style = MaterialTheme.typography.bodySmall, color = HisabTheme.colors.income)
                                is SyncRunStatus.Error ->
                                    Text(st.message, style = MaterialTheme.typography.bodySmall, color = HisabTheme.colors.expense)
                                is SyncRunStatus.Disabled ->
                                    Text(st.reason, style = MaterialTheme.typography.bodySmall, color = HisabTheme.colors.warning)
                                else -> Unit
                            }
                            Spacer(Modifier.height(4.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = viewModel::syncNow, shape = RoundedCornerShape(12.dp)) { Text("Sync Now") }
                                OutlinedButton(onClick = viewModel::signOut, shape = RoundedCornerShape(12.dp)) { Text("Sign Out") }
                            }
                        }
                    }
                }
            }

            if (state.conflicts.isNotEmpty()) {
                item { SectionHeader(title = "Conflicts Requiring Review (${state.conflicts.size})") }
                items(state.conflicts, key = { it.id }) { conflict ->
                    ConflictReviewCard(
                        conflict = conflict,
                        accountNames = state.accountNames,
                        onKeepLocal = { pendingKeepLocal = conflict },
                        onAcceptServer = { pendingAcceptServer = conflict }
                    )
                }
            }

            item {
                HisabCard {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Weekly Auto-Backup", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Automatically creates a local JSON backup (and syncs if signed in) every 7 days.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = HisabTheme.colors.textSecondary
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Switch(
                                checked = state.weeklyAutoBackupEnabled,
                                onCheckedChange = viewModel::setWeeklyAutoBackupEnabled
                            )
                        }
                        Text(
                            text = "Last backed up: ${if (state.lastBackupTimestamp > 0L) DateTimeUtils.formatDateTime(state.lastBackupTimestamp) else "Never"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = HisabTheme.colors.textSecondary
                        )
                        OutlinedButton(
                            onClick = viewModel::runLocalBackupNow,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Back Up Now")
                        }
                    }
                }
            }
        }
    }

    pendingKeepLocal?.let { op ->
        ConfirmationDialog(
            title = "Keep Local Version?",
            message = "This will archive the remote snapshot to your audit log and overwrite the cloud copy of ${op.entityType} (${op.entityId.take(8)}) with your local record.",
            confirmLabel = "Keep Local",
            onConfirm = {
                viewModel.resolveConflictKeepLocal(op)
                pendingKeepLocal = null
            },
            onDismiss = { pendingKeepLocal = null }
        )
    }

    pendingAcceptServer?.let { op ->
        ConfirmationDialog(
            title = "Accept Server Version?",
            message = "This will back up your local edit to audit_events and replace it with the server snapshot.",
            confirmLabel = "Accept Server",
            isDestructive = true,
            onConfirm = {
                viewModel.resolveConflictAcceptServer(op)
                pendingAcceptServer = null
            },
            onDismiss = { pendingAcceptServer = null }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SecuritySettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showSetPin by remember { mutableStateOf(false) }
    var showDeleteLocalConfirm by remember { mutableStateOf(false) }
    var showDeleteCloudConfirm by remember { mutableStateOf(false) }
    var showDeleteAllConfirm by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = HisabTheme.colors.background,
        topBar = {
            TopAppBar(
                title = { Text("Security & Privacy") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = HisabTheme.colors.background)
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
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
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Theme", style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AppThemeMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = state.themeMode == mode,
                                    onClick = { viewModel.setThemeMode(mode) },
                                    label = { Text(mode.name) },
                                    shape = RoundedCornerShape(12.dp)
                                )
                            }
                        }
                    }
                }
            }

            item {
                HisabCard {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("App Lock & Biometrics", style = MaterialTheme.typography.titleMedium)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("App Lock", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text(
                                    if (state.appLockEnabled) "Require PIN or biometrics on launch" else "Off",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = HisabTheme.colors.textSecondary
                                )
                            }
                            Switch(
                                checked = state.appLockEnabled,
                                onCheckedChange = { enabled ->
                                    if (enabled && !state.hasPinConfigured) {
                                        showSetPin = true
                                    } else {
                                        viewModel.setAppLockEnabled(enabled)
                                    }
                                }
                            )
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("PIN Lock (${if (state.hasPinConfigured) "Configured" else "Not set"})", style = MaterialTheme.typography.bodyMedium)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { showSetPin = true }, shape = RoundedCornerShape(12.dp)) {
                                    Text(if (state.hasPinConfigured) "Change PIN" else "Set PIN")
                                }
                                if (state.hasPinConfigured) {
                                    TextButton(onClick = viewModel::disablePin) { Text("Clear PIN") }
                                }
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Biometric Unlock", style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = state.biometricEnabled, onCheckedChange = viewModel::setBiometricEnabled, enabled = state.appLockEnabled)
                        }
                    }
                }
            }

            item {
                HisabCard {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Data Control & Deletion", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Export backups before deleting. Local deletion keeps cloud backups intact; cloud deletion leaves local device data intact.",
                            style = MaterialTheme.typography.bodySmall,
                            color = HisabTheme.colors.textSecondary
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(onClick = { viewModel.exportAllBackupJson(context) }, shape = RoundedCornerShape(12.dp)) { Text("Export Summary") }
                            OutlinedButton(onClick = { showDeleteLocalConfirm = true }, shape = RoundedCornerShape(12.dp)) { Text("Delete Local Data", color = HisabTheme.colors.warning) }
                            OutlinedButton(
                                onClick = { showDeleteCloudConfirm = true },
                                enabled = state.isSupabaseConfigured && state.isSignedIn,
                                shape = RoundedCornerShape(12.dp)
                            ) { Text("Delete Cloud Data", color = HisabTheme.colors.warning) }
                            OutlinedButton(onClick = { showDeleteAllConfirm = true }, shape = RoundedCornerShape(12.dp)) { Text("Delete All Data", color = HisabTheme.colors.expense) }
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
                    shape = RoundedCornerShape(12.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.configurePin(pinInput)
                        showSetPin = false
                    },
                    shape = RoundedCornerShape(12.dp)
                ) { Text("Save PIN") }
            },
            dismissButton = { TextButton(onClick = { showSetPin = false }) { Text("Cancel") } }
        )
    }

    if (showDeleteLocalConfirm) {
        ConfirmationDialog(
            title = "Delete Local Data?",
            message = "This deletes all accounts, transactions, loans, cards, and budgets stored on this device. Cloud records on Supabase remain untouched.",
            confirmLabel = "Delete Local",
            isDestructive = true,
            onConfirm = {
                viewModel.wipeAllLocalData()
                showDeleteLocalConfirm = false
            },
            onDismiss = { showDeleteLocalConfirm = false }
        )
    }

    if (showDeleteCloudConfirm) {
        ConfirmationDialog(
            title = "Delete Cloud Data?",
            message = "This permanently deletes your synced financial records from Supabase cloud storage while keeping local data on this phone.",
            confirmLabel = "Delete Cloud",
            isDestructive = true,
            onConfirm = {
                viewModel.deleteCloudData()
                showDeleteCloudConfirm = false
            },
            onDismiss = { showDeleteCloudConfirm = false }
        )
    }

    if (showDeleteAllConfirm) {
        ConfirmationDialog(
            title = "Delete All Local & Cloud Data?",
            message = "This permanently deletes ALL financial records both on this device and in Supabase cloud storage. This cannot be undone.",
            confirmLabel = "Delete Everything",
            isDestructive = true,
            onConfirm = {
                viewModel.deleteAllLocalAndCloudData()
                showDeleteAllConfirm = false
            },
            onDismiss = { showDeleteAllConfirm = false }
        )
    }
}

@Composable
private fun ConflictReviewCard(
    conflict: SyncOperationEntity,
    accountNames: Map<String, String>,
    onKeepLocal: () -> Unit,
    onAcceptServer: () -> Unit
) {
    var showDiffs by remember { mutableStateOf(false) }
    val localObj = remember(conflict.payloadJson) { parseJsonObj(conflict.payloadJson) }
    val rawServerObj = remember(conflict.serverSnapshotJson) { parseJsonObj(conflict.serverSnapshotJson) }
    val isServerErrorPayload = rawServerObj != null && !rawServerObj.containsKey("id") && rawServerObj.containsKey("code")
    val serverObj = if (isServerErrorPayload) null else rawServerObj

    val description = localObj.str("description", "merchant", "name", "title", "category_name", "categoryName")
        ?: serverObj.str("description", "merchant", "name", "title", "category_name", "categoryName")
        ?: conflict.entityId.take(12)
    val amountPaise = localObj.long("amount_paise", "amountPaise", "current_balance_paise", "currentBalancePaise", "outstanding_paise")
        ?: serverObj.long("amount_paise", "amountPaise", "current_balance_paise", "currentBalancePaise", "outstanding_paise")
    val accId = localObj.str("source_account_id", "sourceAccountId", "account_id", "accountId", "destination_account_id")
        ?: serverObj.str("source_account_id", "sourceAccountId", "account_id", "accountId", "destination_account_id")
    val accountLabel = accId?.let { accountNames[it] ?: it.take(8) }
    val txnDate = localObj.long("effective_at", "effectiveAt") ?: serverObj.long("effective_at", "effectiveAt")
    val localUpdatedAt = localObj.long("updated_at", "updatedAt") ?: conflict.updatedAt
    val serverUpdatedAt = serverObj.long("updated_at", "updatedAt")

    val ignoredDiffKeys = setOf("updated_at", "updatedAt", "created_at", "createdAt", "code", "details", "hint", "message")
    val diffs = remember(localObj, serverObj) {
        if (localObj == null || serverObj == null) emptyList()
        else {
            val keys = (localObj.keys + serverObj.keys).filterNot { it in ignoredDiffKeys }.sorted()
            keys.mapNotNull { k ->
                val lv = localObj[k]?.jsonPrimitive?.contentOrNull ?: localObj[k]?.toString()
                val sv = serverObj[k]?.jsonPrimitive?.contentOrNull ?: serverObj[k]?.toString()
                if (lv != sv) Triple(k, lv ?: "null", sv ?: "null") else null
            }
        }
    }

    HisabCard {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "${conflict.entityType} • $description",
                style = MaterialTheme.typography.titleSmall,
                color = HisabTheme.colors.expense,
                fontWeight = FontWeight.SemiBold
            )
            if (amountPaise != null || accountLabel != null || txnDate != null) {
                val summaryParts = buildList {
                    amountPaise?.let { add(MoneyFormatter.formatInr(it)) }
                    accountLabel?.let { add(it) }
                    txnDate?.let { add(DateTimeUtils.formatDate(it)) }
                }
                Text(summaryParts.joinToString(" • "), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
            }
            Text(
                "Local: ${DateTimeUtils.formatDateTime(localUpdatedAt)} • Server: ${serverUpdatedAt?.let { DateTimeUtils.formatDateTime(it) } ?: "Unavailable"}",
                style = MaterialTheme.typography.bodySmall,
                color = HisabTheme.colors.textSecondary
            )
            if (!conflict.lastError.isNullOrBlank()) {
                Text(conflict.lastError, style = MaterialTheme.typography.bodySmall, color = HisabTheme.colors.warning)
            }
            if (diffs.isNotEmpty()) {
                TextButton(onClick = { showDiffs = !showDiffs }) {
                    Text(if (showDiffs) "Hide Differences" else "View Differences (${diffs.size})")
                }
                if (showDiffs) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        diffs.forEach { (key, lv, sv) ->
                            Text(
                                "$key: Local=\"$lv\" vs Server=\"$sv\"",
                                style = MaterialTheme.typography.bodySmall,
                                color = HisabTheme.colors.textSecondary
                            )
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onKeepLocal, shape = RoundedCornerShape(12.dp)) { Text("Keep Local") }
                OutlinedButton(onClick = onAcceptServer, shape = RoundedCornerShape(12.dp)) { Text("Accept Server") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountSettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var email by remember(state.userEmail) { mutableStateOf(state.userEmail) }
    var password by remember { mutableStateOf("") }
    var showLoadDemoConfirm by remember { mutableStateOf(false) }
    var showRemoveDemoConfirm by remember { mutableStateOf(false) }
    var pendingKeepLocal by remember { mutableStateOf<SyncOperationEntity?>(null) }
    var pendingAcceptServer by remember { mutableStateOf<SyncOperationEntity?>(null) }

    Scaffold(
        containerColor = HisabTheme.colors.background,
        topBar = {
            TopAppBar(
                title = { Text("Account Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = HisabTheme.colors.background)
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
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
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Cloud Account & Automatic Sync", style = MaterialTheme.typography.titleMedium)
                        when {
                            !state.isSupabaseConfigured -> {
                                Text(
                                    "Offline-first Room database active (no cloud backend configured).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = HisabTheme.colors.textSecondary
                                )
                            }
                            !state.isSignedIn -> {
                                Text(
                                    "Sign in to sync every addition, edit, and deletion automatically across devices.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = HisabTheme.colors.textSecondary
                                )
                                OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email") }, shape = RoundedCornerShape(12.dp), singleLine = true, modifier = Modifier.fillMaxWidth())
                                OutlinedTextField(value = password, onValueChange = { password = it }, label = { Text("Password") }, shape = RoundedCornerShape(12.dp), visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = { viewModel.signIn(email, password) }, shape = RoundedCornerShape(12.dp)) { Text("Sign In") }
                                    OutlinedButton(onClick = { viewModel.signUp(email, password) }, shape = RoundedCornerShape(12.dp)) { Text("Register") }
                                    TextButton(onClick = { viewModel.resetPassword(email) }) { Text("Reset") }
                                }
                            }
                            else -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(state.userEmail, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            text = if (state.pendingSyncCount == 0) "Auto-sync ON • All changes synced" else "Auto-sync ON • Syncing ${state.pendingSyncCount} change(s)",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = HisabTheme.colors.income
                                        )
                                    }
                                    StatusBadge(
                                        label = if (state.syncStatus is SyncRunStatus.Syncing) "Syncing" else "Auto",
                                        containerColor = HisabTheme.colors.incomeBg,
                                        contentColor = HisabTheme.colors.income
                                    )
                                }
                                Text(
                                    "Last synced: ${if (state.lastSyncTimestamp > 0L) DateTimeUtils.formatDateTime(state.lastSyncTimestamp) else "Waiting for first change"}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = HisabTheme.colors.textSecondary
                                )
                                OutlinedButton(onClick = viewModel::signOut, shape = RoundedCornerShape(12.dp)) { Text("Sign Out") }
                            }
                        }
                    }
                }
            }

            if (state.conflicts.isNotEmpty()) {
                item { SectionHeader(title = "Sync Conflicts (${state.conflicts.size})") }
                items(state.conflicts, key = { it.id }) { conflict ->
                    ConflictReviewCard(
                        conflict = conflict,
                        accountNames = state.accountNames,
                        onKeepLocal = { pendingKeepLocal = conflict },
                        onAcceptServer = { pendingAcceptServer = conflict }
                    )
                }
            }

            item {
                HisabCard {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Demo Dataset", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Load or remove labeled (Demo) sample accounts, credit card, budget, loan, recurring bill, and transactions to test all features.",
                            style = MaterialTheme.typography.bodySmall,
                            color = HisabTheme.colors.textSecondary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { showLoadDemoConfirm = true },
                                enabled = !state.isDemoLoaded,
                                shape = RoundedCornerShape(12.dp)
                            ) { Text("Load Demo Data") }
                            OutlinedButton(
                                onClick = { showRemoveDemoConfirm = true },
                                enabled = state.isDemoLoaded,
                                shape = RoundedCornerShape(12.dp)
                            ) { Text("Remove Demo") }
                        }
                    }
                }
            }
        }
    }

    pendingKeepLocal?.let { op ->
        ConfirmationDialog(
            title = "Keep Local Version?",
            message = "Archive server copy and push your local record?",
            confirmLabel = "Keep Local",
            onConfirm = {
                viewModel.resolveConflictKeepLocal(op)
                pendingKeepLocal = null
            },
            onDismiss = { pendingKeepLocal = null }
        )
    }

    pendingAcceptServer?.let { op ->
        ConfirmationDialog(
            title = "Accept Server Version?",
            message = "Back up local edit and use server snapshot?",
            confirmLabel = "Accept Server",
            isDestructive = true,
            onConfirm = {
                viewModel.resolveConflictAcceptServer(op)
                pendingAcceptServer = null
            },
            onDismiss = { pendingAcceptServer = null }
        )
    }

    if (showLoadDemoConfirm) {
        ConfirmationDialog(
            title = "Load Demo Sample Data?",
            message = "This adds labeled (Demo) bank, wallet, credit card, loan, recurring, budget, and transaction entries without overwriting your real data.",
            confirmLabel = "Load Demo Data",
            onConfirm = {
                viewModel.loadDemoData()
                showLoadDemoConfirm = false
            },
            onDismiss = { showLoadDemoConfirm = false }
        )
    }

    if (showRemoveDemoConfirm) {
        ConfirmationDialog(
            title = "Remove Demo Dataset?",
            message = "This deletes all (Demo) accounts, cards, loans, recurring rules, and demo transactions permanently without touching your real accounts.",
            confirmLabel = "Remove Demo",
            isDestructive = true,
            onConfirm = {
                viewModel.removeDemoData()
                showRemoveDemoConfirm = false
            },
            onDismiss = { showRemoveDemoConfirm = false }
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
    var showAddSenderDialog by remember { mutableStateOf(false) }
    val smsPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants.values.all { it }
        if (granted) viewModel.setSmsConsent(true)
    }

    Scaffold(
        containerColor = HisabTheme.colors.background,
        topBar = {
            TopAppBar(
                title = { Text("SMS Transaction Detection") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = HisabTheme.colors.background)
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                HisabCard {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Privacy & Explicit Consent", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Hisab 360 works 100% offline without SMS permissions. If you opt in, only bank transaction alerts (debits, credits, UPI, card spends, EMIs) are parsed on-device. OTPs, verification codes, and personal messages are strictly ignored and never stored.",
                            style = MaterialTheme.typography.bodySmall,
                            color = HisabTheme.colors.textSecondary
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Enable Bank SMS Detection", style = MaterialTheme.typography.bodyMedium)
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
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Auto-Add Verified SMS", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "Directly add clear bank transactions (only ambiguous items need review).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = HisabTheme.colors.textSecondary
                                )
                            }
                            Switch(
                                checked = state.smsAutoAddVerified,
                                onCheckedChange = viewModel::setSmsAutoAddVerified,
                                enabled = state.smsConsentGranted
                            )
                        }
                        Button(
                            onClick = viewModel::scanRecentSmsNow,
                            enabled = state.smsConsentGranted && state.hasSmsPermission,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Check & Add Bank SMS Now")
                        }
                        if (state.statusMessage != null) {
                            Text(state.statusMessage.orEmpty(), style = MaterialTheme.typography.bodySmall, color = HisabTheme.colors.income)
                        }
                    }
                }
            }

            item {
                HisabCard {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Manage Bank Senders", style = MaterialTheme.typography.titleMedium)
                            TextButton(onClick = { showAddSenderDialog = true }) {
                                Text("+ Add Sender")
                            }
                        }
                        Text(
                            "Only SMS from enabled sender IDs are parsed. Toggle off any sender you want to ignore.",
                            style = MaterialTheme.typography.bodySmall,
                            color = HisabTheme.colors.textSecondary
                        )
                        state.smsSenderRules.forEachIndexed { index, rule ->
                            if (index > 0) {
                                HorizontalDivider(color = HisabTheme.colors.border.copy(alpha = 0.5f))
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(rule.senderId, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    Text(rule.label, style = MaterialTheme.typography.bodySmall, color = HisabTheme.colors.textSecondary)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (!rule.isDefault) {
                                        IconButton(onClick = { viewModel.removeSmsSender(rule.senderId) }) {
                                            Icon(
                                                imageVector = Icons.Outlined.DeleteOutline,
                                                contentDescription = "Remove ${rule.senderId}",
                                                tint = HisabTheme.colors.expense
                                            )
                                        }
                                    }
                                    Switch(
                                        checked = rule.enabled,
                                        onCheckedChange = { viewModel.toggleSmsSender(rule.senderId) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddSenderDialog) {
        var senderIdInput by remember { mutableStateOf("") }
        var labelInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddSenderDialog = false },
            title = { Text("Add Bank Sender ID") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = senderIdInput,
                        onValueChange = { senderIdInput = it },
                        label = { Text("Sender ID / Keyword") },
                        placeholder = { Text("e.g., IDFC, YESB, PNB, PAYTM") },
                        shape = RoundedCornerShape(12.dp),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = labelInput,
                        onValueChange = { labelInput = it },
                        label = { Text("Bank / Label (Optional)") },
                        placeholder = { Text("e.g., IDFC First Bank") },
                        shape = RoundedCornerShape(12.dp),
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.addSmsSender(senderIdInput, labelInput)
                        showAddSenderDialog = false
                    },
                    shape = RoundedCornerShape(12.dp)
                ) { Text("Add") }
            },
            dismissButton = {
                TextButton(onClick = { showAddSenderDialog = false }) { Text("Cancel") }
            }
        )
    }
}

private fun parseJsonObj(raw: String?): JsonObject? =
    if (raw.isNullOrBlank()) null else runCatching { Json.parseToJsonElement(raw).jsonObject }.getOrNull()

private fun JsonObject?.str(vararg keys: String): String? {
    if (this == null) return null
    for (k in keys) {
        val v = this[k]?.jsonPrimitive?.contentOrNull
        if (!v.isNullOrBlank()) return v
    }
    return null
}

private fun JsonObject?.long(vararg keys: String): Long? {
    if (this == null) return null
    for (k in keys) {
        val v = this[k]?.jsonPrimitive?.longOrNull
        if (v != null) return v
    }
    return null
}
