package com.hisab360.app.feature.authentication

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.hisab360.app.core.designsystem.ExpenseRed

@Composable
fun AppLockScreen(
    biometricAvailable: Boolean,
    onVerifyPin: (String) -> Boolean,
    onBiometricClick: ((String) -> Unit) -> Unit,
    onUnlocked: () -> Unit
) {
    var pin by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    Scaffold { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(padding)
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(48.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Hisab 360 Locked",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Enter your PIN to unlock your ledger",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(24.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                repeat(6) { idx ->
                    val filled = idx < pin.length
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(
                                if (filled) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outline
                            )
                    )
                }
            }

            if (errorMsg != null) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = errorMsg.orEmpty(),
                    color = ExpenseRed,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            Spacer(modifier = Modifier.height(28.dp))

            val rows = listOf(
                listOf("1", "2", "3"),
                listOf("4", "5", "6"),
                listOf("7", "8", "9")
            )
            rows.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    row.forEach { digit ->
                        FilledTonalButton(
                            onClick = {
                                if (pin.length < 6) {
                                    pin += digit
                                    errorMsg = null
                                }
                            },
                            modifier = Modifier.size(width = 76.dp, height = 56.dp)
                        ) {
                            Text(digit, style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (biometricAvailable) {
                    IconButton(
                        onClick = { onBiometricClick { err -> errorMsg = err } },
                        modifier = Modifier.size(width = 76.dp, height = 56.dp)
                    ) {
                        Icon(Icons.Outlined.Fingerprint, contentDescription = "Biometric unlock")
                    }
                } else {
                    Spacer(modifier = Modifier.size(width = 76.dp, height = 56.dp))
                }

                FilledTonalButton(
                    onClick = {
                        if (pin.length < 6) {
                            pin += "0"
                            errorMsg = null
                        }
                    },
                    modifier = Modifier.size(width = 76.dp, height = 56.dp)
                ) {
                    Text("0", style = MaterialTheme.typography.titleMedium)
                }

                IconButton(
                    onClick = {
                        if (pin.isNotEmpty()) pin = pin.dropLast(1)
                    },
                    modifier = Modifier.size(width = 76.dp, height = 56.dp)
                ) {
                    Icon(Icons.AutoMirrored.Outlined.Backspace, contentDescription = "Delete digit")
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
            OutlinedButton(
                onClick = {
                    if (onVerifyPin(pin)) {
                        onUnlocked()
                    } else {
                        errorMsg = "Incorrect PIN. Try again."
                        pin = ""
                    }
                },
                enabled = pin.length in 4..6
            ) {
                Text("Unlock")
            }
        }
    }
}
