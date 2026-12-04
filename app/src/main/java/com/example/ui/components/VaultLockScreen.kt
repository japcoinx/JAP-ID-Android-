package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.example.crypto.EncryptedVaultEnvelope
import com.example.crypto.VaultUnlockMethod
import com.example.ui.theme.JapBorder
import com.example.ui.theme.JapObsidian
import com.example.ui.theme.JapRed
import com.example.ui.theme.JapSurface
import com.example.ui.theme.JapTextPrimary
import com.example.ui.theme.JapTextSecondary
import com.example.ui.theme.LocalIdentityAccentColor

@Composable
fun VaultLockScreen(
    envelope: EncryptedVaultEnvelope,
    isBiometricHardwareAvailable: Boolean,
    unlockError: String?,
    activity: FragmentActivity?,
    onUnlockWithBiometric: (FragmentActivity) -> Unit,
    onUnlockWithPasscode: (String) -> Unit,
    onResetVault: () -> Unit
) {
    val accent = LocalIdentityAccentColor.current
    var passcode by remember { mutableStateOf("") }
    var showResetConfirm by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(JapObsidian, JapSurface, JapObsidian)
                )
            )
            .safeDrawingPadding()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            shape = RoundedCornerShape(24.dp),
            color = JapSurface,
            border = BorderStroke(1.dp, accent.copy(alpha = 0.35f))
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                JapIdLogoMark(size = 56.dp, accentColor = accent)

                JapBadge(
                    text = if (envelope.method == VaultUnlockMethod.BIOMETRIC_KEYSTORE) {
                        "ANDROID KEYSTORE · BIOMETRIC VAULT"
                    } else {
                        "PBKDF2 310K · AES-256-GCM VAULT"
                    },
                    color = accent
                )

                Text(
                    text = "Unlock JAP ID Vault",
                    style = MaterialTheme.typography.headlineMedium,
                    color = JapTextPrimary
                )
                Text(
                    text = "Your Polygon HD wallet mnemonic and @jap P-256 mail keys are sealed locally with AES-256-GCM. Authenticate to load your signer into ephemeral RAM.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = JapTextSecondary
                )

                if (envelope.method == VaultUnlockMethod.BIOMETRIC_KEYSTORE && isBiometricHardwareAvailable && activity != null) {
                    Button(
                        onClick = { onUnlockWithBiometric(activity) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("unlock_biometric_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accent,
                            contentColor = JapObsidian
                        ),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Fingerprint, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Unlock with Biometrics", fontWeight = FontWeight.SemiBold)
                    }
                }

                if (envelope.passcodeWrappedDekB64 != null) {
                    OutlinedTextField(
                        value = passcode,
                        onValueChange = { passcode = it },
                        label = {
                            Text(
                                if (envelope.method == VaultUnlockMethod.BIOMETRIC_KEYSTORE) {
                                    "Or enter backup vault passcode"
                                } else {
                                    "Enter vault passcode"
                                }
                            )
                        },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("vault_passcode_input")
                    )

                    OutlinedButton(
                        onClick = { onUnlockWithPasscode(passcode) },
                        enabled = passcode.length >= 6,
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("unlock_passcode_button"),
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.55f))
                    ) {
                        Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Unlock with Passcode")
                    }
                }

                if (!unlockError.isNullOrBlank()) {
                    Surface(
                        color = JapRed.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, JapRed.copy(alpha = 0.45f))
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = JapRed)
                            Text(unlockError, style = MaterialTheme.typography.bodySmall, color = JapRed)
                        }
                    }
                }

                Spacer(Modifier.height(4.dp))
                TextButton(
                    onClick = { showResetConfirm = true },
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("reset_vault_trigger")
                ) {
                    Text("Forgot passcode? Reset & Start Fresh", color = JapTextSecondary)
                }
            }
        }
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            containerColor = JapSurface,
            titleContentColor = JapTextPrimary,
            textContentColor = JapTextSecondary,
            title = { Text("Wipe Local Encrypted Vault?") },
            text = {
                Text("This permanently erases the encrypted keystore vault on this device. Make sure you have your 12/24-word BIP-39 recovery phrase backed up before resetting.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showResetConfirm = false
                        onResetVault()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = JapRed)
                ) {
                    Text("Wipe & Reset")
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}
