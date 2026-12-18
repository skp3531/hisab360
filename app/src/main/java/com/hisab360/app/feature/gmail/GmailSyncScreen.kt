package com.hisab360.app.feature.gmail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.MarkEmailRead
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hisab360.app.core.database.entity.CreditCardEntity
import com.hisab360.app.core.designsystem.EmptyStateView
import com.hisab360.app.core.designsystem.HisabCard
import com.hisab360.app.core.designsystem.HisabTheme
import com.hisab360.app.core.designsystem.SectionHeader
import com.hisab360.app.core.designsystem.StatusBadge
import com.hisab360.app.core.utilities.DateTimeUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GmailSyncScreen(
    onBack: () -> Unit,
    viewModel: GmailSyncViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var emailInput by remember(state.gmailEmail) { mutableStateOf(state.gmailEmail) }
    var appPasswordInput by remember { mutableStateOf("") }
    var editingCardTarget by remember { mutableStateOf<CreditCardEntity?>(null) }

    Scaffold(
        containerColor = HisabTheme.colors.background,
        topBar = {
            TopAppBar(
                title = { Text("Gmail Card Statements") },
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
                            Text(
                                text = state.statusMessage.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = viewModel::clearMessage) { Text("OK") }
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
                            Text("Monthly Auto-Import", style = MaterialTheme.typography.titleMedium)
                            Switch(
                                checked = state.autoImportEnabled,
                                onCheckedChange = viewModel::setAutoImportEnabled
                            )
                        }
                        Text(
                            "Automatically checks your Gmail over TLS IMAP each month for credit card statement PDFs/CSVs, extracts bills and transactions with duplicate protection, and posts them to your ledger.",
                            style = MaterialTheme.typography.bodySmall,
                            color = HisabTheme.colors.textSecondary
                        )
                        Text(
                            text = "Last synced: ${if (state.lastSyncedTimestamp > 0L) DateTimeUtils.formatDateTime(state.lastSyncedTimestamp) else "Never"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = HisabTheme.colors.textSecondary
                        )
                        if (state.isSyncing) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        Button(
                            onClick = viewModel::syncNow,
                            enabled = state.hasAppPasswordSaved && !state.isSyncing,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (state.isSyncing) "Syncing Gmail..." else "Sync Statements from Gmail Now")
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
                            Text("Gmail IMAP Connection", style = MaterialTheme.typography.titleMedium)
                            StatusBadge(
                                label = if (state.hasAppPasswordSaved) "Connected" else "Not Set",
                                containerColor = if (state.hasAppPasswordSaved) HisabTheme.colors.incomeBg else HisabTheme.colors.surfaceMuted,
                                contentColor = if (state.hasAppPasswordSaved) HisabTheme.colors.income else HisabTheme.colors.textSecondary
                            )
                        }
                        Text(
                            "Use a 16-character Google App Password (Google Account -> Security -> 2-Step Verification -> App passwords). Credentials are encrypted locally with Android Keystore.",
                            style = MaterialTheme.typography.bodySmall,
                            color = HisabTheme.colors.textSecondary
                        )
                        OutlinedTextField(
                            value = emailInput,
                            onValueChange = { emailInput = it },
                            label = { Text("Gmail Address") },
                            placeholder = { Text("you@gmail.com") },
                            shape = RoundedCornerShape(12.dp),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = appPasswordInput,
                            onValueChange = { appPasswordInput = it },
                            label = { Text(if (state.hasAppPasswordSaved) "New App Password (leave blank to keep)" else "16-char Google App Password") },
                            shape = RoundedCornerShape(12.dp),
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    viewModel.saveCredentials(emailInput, appPasswordInput)
                                    appPasswordInput = ""
                                },
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text("Save Connection")
                            }
                            if (state.hasAppPasswordSaved) {
                                OutlinedButton(
                                    onClick = viewModel::disconnectGmail,
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text("Disconnect", color = HisabTheme.colors.expense)
                                }
                            }
                        }
                    }
                }
            }

            item {
                SectionHeader(title = "Card Statement Rules & PDF Passwords")
            }

            if (state.cards.isEmpty()) {
                item {
                    HisabCard {
                        EmptyStateView(
                            title = "No credit cards configured",
                            subtitle = "Add a credit card under Accounts so monthly Gmail statements match automatically.",
                            icon = Icons.Outlined.MarkEmailRead
                        )
                    }
                }
            } else {
                items(state.cards, key = { it.id }) { card ->
                    val rule = state.cardRules.firstOrNull { it.cardId == card.id }
                    val isEnabled = rule?.enabled ?: true
                    val senderLabel = rule?.senderKeyword?.ifBlank { null } ?: "${card.bankName} / ${card.maskedNumber}"
                    val hasPwd = !rule?.encryptedPdfPassword.isNullOrBlank()
                    val lastMonth = rule?.lastImportedMonth.orEmpty()

                    HisabCard {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(card.nickname, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Match: $senderLabel • PDF password: ${if (hasPwd) "Saved" else "None"}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = HisabTheme.colors.textSecondary
                                )
                                if (lastMonth.isNotBlank()) {
                                    Text(
                                        "Last auto-imported: $lastMonth",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = HisabTheme.colors.income,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            Column(horizontalAlignment = Alignment.End) {
                                TextButton(onClick = { editingCardTarget = card }) {
                                    Text("Configure")
                                }
                                Switch(
                                    checked = isEnabled,
                                    onCheckedChange = { checked ->
                                        viewModel.saveCardRule(card.id, rule?.senderKeyword.orEmpty(), null, checked)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    editingCardTarget?.let { card ->
        val existing = state.cardRules.firstOrNull { it.cardId == card.id }
        var senderKw by remember(card.id) { mutableStateOf(existing?.senderKeyword.orEmpty()) }
        var pdfPwd by remember(card.id) { mutableStateOf("") }
        var enabled by remember(card.id) { mutableStateOf(existing?.enabled ?: true) }

        AlertDialog(
            onDismissRequest = { editingCardTarget = null },
            title = { Text("${card.nickname} Gmail Rule") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = senderKw,
                        onValueChange = { senderKw = it },
                        label = { Text("Email Sender / Keyword (Optional)") },
                        placeholder = { Text("e.g., hdfcbank, sbicard, icicibank") },
                        shape = RoundedCornerShape(12.dp),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = pdfPwd,
                        onValueChange = { pdfPwd = it },
                        label = { Text(if (!existing?.encryptedPdfPassword.isNullOrBlank()) "New PDF Password (blank keeps saved)" else "PDF Statement Password (Optional)") },
                        placeholder = { Text("e.g., NAME1234 or DDMMYYYY") },
                        shape = RoundedCornerShape(12.dp),
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.saveCardRule(
                            cardId = card.id,
                            senderKeyword = senderKw,
                            pdfPassword = pdfPwd.takeIf { it.isNotBlank() },
                            enabled = enabled
                        )
                        editingCardTarget = null
                    },
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingCardTarget = null }) { Text("Cancel") }
            }
        )
    }
}
