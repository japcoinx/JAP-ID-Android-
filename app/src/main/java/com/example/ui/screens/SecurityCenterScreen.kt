package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Password
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.example.crypto.VaultUnlockMethod
import com.example.domain.MultisigOwnerRole
import com.example.domain.MultisigProposalStatus
import com.example.domain.MultisigTransactionKind
import com.example.domain.POLYGON_AMOY_CONTRACTS_BLUEPRINT
import com.example.domain.RecoveryRequestStatus
import com.example.domain.SECURITY_ASSET_SEPARATION
import com.example.domain.SecurityDeviceKind
import com.example.domain.SmartTransactionAlertSettings
import com.example.domain.SmartTransactionAlertSeverity
import com.example.domain.formatCoolingOffRemaining
import com.example.ui.components.CopyableMonoChip
import com.example.ui.components.JapBadge
import com.example.ui.components.JapCard
import com.example.ui.components.JapSectionHeader
import com.example.ui.theme.JapAmber
import com.example.ui.theme.JapBorder
import com.example.ui.theme.JapEmerald
import com.example.ui.theme.JapObsidian
import com.example.ui.theme.JapRed
import com.example.ui.theme.JapSky
import com.example.ui.theme.JapSurfaceMuted
import com.example.ui.theme.JapTextMuted
import com.example.ui.theme.JapTextPrimary
import com.example.ui.theme.JapTextSecondary
import com.example.ui.theme.MonoSmallStyle
import com.example.viewmodel.JapIdUiState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SecurityCenterScreen(
    state: JapIdUiState,
    activity: FragmentActivity?,
    onEnrollPasscodeVault: (String) -> Unit,
    onEnrollBiometricVault: (FragmentActivity, String?) -> Unit,
    onDisableVault: () -> Unit,
    onLockNow: () -> Unit,
    onSetAutoLockMinutes: (Int) -> Unit,
    onRevealSeed: (String?, FragmentActivity?) -> Unit,
    onHideSeed: () -> Unit,
    onRunTestRecovery: (String?) -> Unit,
    onAddMultisigOwner: (String, String, MultisigOwnerRole) -> Unit,
    onUpdateMultisigThreshold: (Int) -> Unit,
    onCreateMultisigProposal: (MultisigTransactionKind, String, String, String, String, Double, String, Int) -> Unit,
    onConfirmMultisigProposal: (String) -> Unit,
    onExecuteOrRejectProposal: (String, Boolean) -> Unit,
    onUpdateAlertSettings: (SmartTransactionAlertSettings) -> Unit,
    onAcknowledgeAlert: (String) -> Unit,
    onRegisterDevice: (String, SecurityDeviceKind) -> Unit,
    onRevokeDevice: (String) -> Unit,
    onIssueBackupCodes: () -> Unit,
    onVerifyBackupCode: (String) -> Unit,
    onAddGuardian: (String, String, String) -> Unit,
    onRemoveGuardian: (String) -> Unit,
    onInitiateRecovery: (String) -> Unit,
    onApproveRecovery: (String) -> Unit,
    onCancelRecovery: () -> Unit
) {
    val accent = state.resolvedTheme.accentColor
    var sectionTab by remember { mutableIntStateOf(0) } // 0=Vault & Recovery, 1=Multi-Sig Safe & Alerts, 2=Devices, Guardians & Blueprint

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.widthIn(max = 840.dp).fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                JapSectionHeader(
                    eyebrow = "ZERO-TRUST DEFENSE IN DEPTH",
                    title = "Security Center",
                    subtitle = "Hardware biometric vault, 30s seed phrase reveal, recovery dry-run, M-of-N Multi-Sig Safe with Smart Transaction Alerts, and 3-of-5 48h recovery."
                )
            }

            item {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("Vault & Seed", "Multi-Sig Safe", "Devices & Guardians").forEachIndexed { idx, label ->
                        FilterChip(
                            selected = sectionTab == idx,
                            onClick = { sectionTab = idx },
                            label = { Text(label) },
                            modifier = Modifier.testTag("security_subtab_$idx")
                        )
                    }
                }
            }

            when (sectionTab) {
                0 -> {
                    // Vault Lock & Biometric Protection
                    item {
                        var passcode by remember { mutableStateOf("") }
                        val env = state.encryptedVault
                        JapCard(highlighted = env != null, accentBorderColor = if (env != null) JapEmerald else accent) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Rounded.Fingerprint, null, tint = accent)
                                    Text("Encrypted Keystore Vault", style = MaterialTheme.typography.titleMedium)
                                }
                                JapBadge(
                                    text = when (env?.method) {
                                        VaultUnlockMethod.BIOMETRIC_KEYSTORE -> "BIOMETRIC KEYSTORE"
                                        VaultUnlockMethod.PASSCODE_PBKDF2 -> "PASSCODE PBKDF2"
                                        null -> "NOT ENROLLED"
                                    },
                                    color = if (env != null) JapEmerald else JapAmber
                                )
                            }
                            Text(
                                "Wraps mnemonics & @jap decryption keys inside AES-256-GCM using Android Hardware Keystore + PBKDF2-SHA256 (310,000 iterations).",
                                style = MaterialTheme.typography.bodySmall,
                                color = JapTextSecondary
                            )
                            OutlinedTextField(
                                value = passcode,
                                onValueChange = { passcode = it },
                                label = { Text("Vault Passcode (min 6 chars; optional backup for biometrics)") },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                modifier = Modifier.fillMaxWidth().testTag("security_vault_passcode_input")
                            )
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (state.isBiometricHardwareAvailable && activity != null) {
                                    Button(
                                        onClick = { onEnrollBiometricVault(activity, passcode) },
                                        modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("enroll_biometric_vault_button"),
                                        colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = JapObsidian)
                                    ) {
                                        Text("Enable Biometric", fontWeight = FontWeight.SemiBold)
                                    }
                                }
                                OutlinedButton(
                                    onClick = { onEnrollPasscodeVault(passcode) },
                                    modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("enroll_passcode_vault_button")
                                ) {
                                    Text("Enable Passcode")
                                }
                            }
                            if (env != null) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = onLockNow,
                                        modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("lock_vault_now_button"),
                                        colors = ButtonDefaults.buttonColors(containerColor = JapAmber, contentColor = JapObsidian)
                                    ) {
                                        Icon(Icons.Rounded.Lock, null, Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Lock Now", fontWeight = FontWeight.SemiBold)
                                    }
                                    TextButton(
                                        onClick = onDisableVault,
                                        modifier = Modifier.weight(1f).minimumInteractiveComponentSize()
                                    ) {
                                        Text("Disable Lock", color = JapRed)
                                    }
                                }
                                HorizontalDivider(color = JapBorder)
                                Text(
                                    "Inactivity Auto-Lock (${state.autoLockRemainingSeconds?.let { "${it}s left" } ?: "active"})",
                                    style = MaterialTheme.typography.labelLarge
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf(1, 5, 15, 30, 0).forEach { min ->
                                        FilterChip(
                                            selected = state.autoLockMinutes == min,
                                            onClick = { onSetAutoLockMinutes(min) },
                                            label = { Text(if (min == 0) "Never" else "${min}m") }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Reveal Seed Phrase (30s auto-wipe)
                    item {
                        var reauthPass by remember { mutableStateOf("") }
                        JapCard {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.Visibility, null, tint = accent)
                                Text("Reveal Seed Phrase (30s Auto-Clear)", style = MaterialTheme.typography.titleMedium)
                            }
                            if (state.revealedSeedEntries.isEmpty()) {
                                if (state.encryptedVault?.passcodeWrappedDekB64 != null) {
                                    OutlinedTextField(
                                        value = reauthPass,
                                        onValueChange = { reauthPass = it },
                                        label = { Text("Enter passcode to authorize reveal") },
                                        singleLine = true,
                                        visualTransformation = PasswordVisualTransformation(),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (state.encryptedVault?.method == VaultUnlockMethod.BIOMETRIC_KEYSTORE && activity != null) {
                                        Button(
                                            onClick = { onRevealSeed(null, activity) },
                                            modifier = Modifier.weight(1f).minimumInteractiveComponentSize(),
                                            colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = JapObsidian)
                                        ) {
                                            Text("Reveal via Biometrics", fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                    OutlinedButton(
                                        onClick = { onRevealSeed(reauthPass.takeIf { it.isNotBlank() }, null) },
                                        modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("reveal_seed_button")
                                    ) {
                                        Text("Reveal Seed Phrase")
                                    }
                                }
                            } else {
                                JapBadge(
                                    text = "AUTO-HIDES IN ${state.seedRevealCountdownSeconds}s",
                                    color = JapAmber
                                )
                                state.revealedSeedEntries.forEach { entry ->
                                    Surface(
                                        color = JapSurfaceMuted,
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, JapBorder)
                                    ) {
                                        Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(entry.address, style = MonoSmallStyle, color = accent)
                                            CopyableMonoChip(value = entry.mnemonic, displayValue = entry.mnemonic)
                                        }
                                    }
                                }
                                OutlinedButton(onClick = onHideSeed, modifier = Modifier.fillMaxWidth()) {
                                    Text("Hide Now")
                                }
                            }
                        }
                    }

                    // Test Recovery Dry-Run
                    item {
                        var testPhrase by remember { mutableStateOf("") }
                        JapCard {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.Science, null, tint = accent)
                                Text("Test Recovery Dry-Run", style = MaterialTheme.typography.titleMedium)
                            }
                            Text(
                                "Re-derives m/44'/60'/0'/0/0 from your phrase (or unlocked vault) and verifies exact address & key integrity without altering active sessions.",
                                style = MaterialTheme.typography.bodySmall,
                                color = JapTextSecondary
                            )
                            OutlinedTextField(
                                value = testPhrase,
                                onValueChange = { testPhrase = it },
                                label = { Text("Optional 12/24 words (leave blank to test unlocked vault)") },
                                minLines = 2,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(
                                onClick = { onRunTestRecovery(testPhrase) },
                                modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("run_test_recovery_button"),
                                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = JapObsidian)
                            ) {
                                Text("Run Non-Destructive Recovery Check", fontWeight = FontWeight.SemiBold)
                            }
                            state.testRecoveryResult?.let { res ->
                                Surface(
                                    color = (if (res.passed) JapEmerald else JapRed).copy(alpha = 0.12f),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(res.summary, style = MaterialTheme.typography.labelLarge, color = if (res.passed) JapEmerald else JapRed)
                                        res.checks.forEach { (label, ok) ->
                                            Text("${if (ok) "✓" else "✕"} $label", style = MaterialTheme.typography.bodySmall)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                1 -> {
                    // Multi-Sig Safe Vault & 7-Rule Smart Transaction Alerts
                    val vault = state.multisigVault
                    if (vault == null) {
                        item {
                            JapCard { Text("Connect or create a Polygon DID to configure your Multi-Sig Safe.") }
                        }
                    } else {
                        item {
                            var ownerAddr by remember { mutableStateOf("") }
                            var ownerLabel by remember { mutableStateOf("") }
                            JapCard(highlighted = true, accentBorderColor = accent) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Rounded.AccountBalance, null, tint = accent)
                                    Text("${vault.vaultName} (${vault.threshold}-of-${vault.owners.size})", style = MaterialTheme.typography.titleMedium)
                                }
                                CopyableMonoChip(value = vault.safeAddress, displayValue = "Safe: ${vault.safeAddress}")
                                vault.owners.forEach { ow ->
                                    Text("• ${ow.label} (${ow.role.label}): ${ow.address.take(14)}...", style = MonoSmallStyle, color = JapTextSecondary)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    (1..vault.owners.size.coerceAtLeast(1)).forEach { t ->
                                        FilterChip(
                                            selected = vault.threshold == t,
                                            onClick = { onUpdateMultisigThreshold(t) },
                                            label = { Text("$t/${vault.owners.size}") }
                                        )
                                    }
                                }
                                HorizontalDivider(color = JapBorder)
                                OutlinedTextField(
                                    value = ownerAddr,
                                    onValueChange = { ownerAddr = it },
                                    label = { Text("Add Co-Signer 0x Address") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = ownerLabel,
                                    onValueChange = { ownerLabel = it },
                                    label = { Text("Signer Label") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedButton(
                                    onClick = {
                                        onAddMultisigOwner(ownerAddr, ownerLabel, MultisigOwnerRole.CO_SIGNER)
                                        ownerAddr = ""
                                        ownerLabel = ""
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("Add Multi-Sig Owner") }
                            }
                        }

                        // Queue Proposal + Smart Alerts Check
                        item {
                            var kind by remember { mutableStateOf(MultisigTransactionKind.ERC20_OR_POL_TRANSFER) }
                            var title by remember { mutableStateOf("Treasury POL Transfer") }
                            var toAddr by remember { mutableStateOf("0xaD219C62746EFfde793D5571520C5badee5B6eC2") }
                            var amount by remember { mutableStateOf("600") }
                            var dataHex by remember { mutableStateOf("0x") }
                            var op by remember { mutableIntStateOf(0) }

                            JapCard {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Rounded.NotificationsActive, null, tint = accent)
                                    Text("Queue Safe Proposal & Smart Alert Scan", style = MaterialTheme.typography.titleMedium)
                                }
                                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    MultisigTransactionKind.entries.forEach { k ->
                                        FilterChip(selected = kind == k, onClick = { kind = k }, label = { Text(k.label) })
                                    }
                                }
                                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Proposal Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                OutlinedTextField(value = toAddr, onValueChange = { toAddr = it }, label = { Text("Target 0x Address") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                OutlinedTextField(value = amount, onValueChange = { amount = it }, label = { Text("POL Amount") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                OutlinedTextField(value = dataHex, onValueChange = { dataHex = it }, label = { Text("Calldata Hex (0x...)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(selected = op == 0, onClick = { op = 0 }, label = { Text("Call (0)") })
                                    FilterChip(selected = op == 1, onClick = { op = 1 }, label = { Text("DelegateCall (1)") })
                                }
                                Button(
                                    onClick = {
                                        val amt = amount.toDoubleOrNull() ?: 0.0
                                        onCreateMultisigProposal(kind, title, toAddr, "POL", amount, amt * 0.45, dataHex, op)
                                    },
                                    modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("queue_multisig_proposal_button"),
                                    colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = JapObsidian)
                                ) {
                                    Text("Queue Safe Proposal", fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }

                        // Proposals Queue
                        vault.proposals.forEach { prop ->
                            item(key = prop.id) {
                                val riskCol = when (prop.highestRiskSeverity) {
                                    SmartTransactionAlertSeverity.CRITICAL -> JapRed
                                    SmartTransactionAlertSeverity.HIGH -> JapAmber
                                    else -> JapSky
                                }
                                JapCard(highlighted = prop.smartAlerts.isNotEmpty(), accentBorderColor = riskCol) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("#${prop.nonce} · ${prop.title}", style = MaterialTheme.typography.titleSmall)
                                        JapBadge(text = prop.status.name.replace('_', ' '), color = accent)
                                    }
                                    Text("${prop.amountDisplay} ${prop.assetSymbol} -> ${prop.toAddress.take(14)}...", style = MonoSmallStyle, color = JapTextSecondary)
                                    Text("Confirmations: ${prop.confirmations.size}/${prop.thresholdRequired}", style = MaterialTheme.typography.bodySmall)
                                    prop.smartAlerts.forEach { al ->
                                        Surface(color = riskCol.copy(alpha = 0.14f), shape = RoundedCornerShape(8.dp)) {
                                            Text("${al.severity.label}: ${al.title} — ${al.description}", style = MaterialTheme.typography.bodySmall, color = riskCol, modifier = Modifier.padding(8.dp))
                                        }
                                    }
                                    if (prop.status != MultisigProposalStatus.EXECUTED && prop.status != MultisigProposalStatus.REJECTED) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedButton(onClick = { onConfirmMultisigProposal(prop.id) }) { Text("Co-Sign") }
                                            if (prop.status == MultisigProposalStatus.READY_TO_EXECUTE) {
                                                Button(
                                                    onClick = { onExecuteOrRejectProposal(prop.id, false) },
                                                    colors = ButtonDefaults.buttonColors(containerColor = JapEmerald, contentColor = JapObsidian)
                                                ) { Text("Execute") }
                                            }
                                            TextButton(onClick = { onExecuteOrRejectProposal(prop.id, true) }) { Text("Reject", color = JapRed) }
                                        }
                                    }
                                }
                            }
                        }

                        // Alert Rules Settings
                        item {
                            val st = vault.alertSettings
                            JapCard {
                                Text("Smart Transaction Alert Rules", style = MaterialTheme.typography.titleMedium)
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("Real-Time Alert Engine Enabled", style = MaterialTheme.typography.bodySmall)
                                    Switch(checked = st.enabled, onCheckedChange = { onUpdateAlertSettings(st.copy(enabled = it)) })
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("Flag New Recipients", style = MaterialTheme.typography.bodySmall)
                                    Switch(checked = st.alertOnNewRecipient, onCheckedChange = { onUpdateAlertSettings(st.copy(alertOnNewRecipient = it)) })
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("Flag Unlimited Approval / DelegateCall", style = MaterialTheme.typography.bodySmall)
                                    Switch(checked = st.alertOnUnlimitedApprovalOrCalldata, onCheckedChange = { onUpdateAlertSettings(st.copy(alertOnUnlimitedApprovalOrCalldata = it)) })
                                }
                                vault.liveAlertsFeed.filter { !it.acknowledged }.take(3).forEach { live ->
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text("${live.severity.label}: ${live.title}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                        TextButton(onClick = { onAcknowledgeAlert(live.id) }) { Text("Ack") }
                                    }
                                }
                            }
                        }
                    }
                }

                else -> {
                    // Devices, Backup Codes, 3-of-5 Guardians, 48h Recovery, 3-Asset Separation, Contract Blueprint
                    item {
                        JapCard {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.Security, null, tint = accent)
                                Text("3-Asset Separation Architecture", style = MaterialTheme.typography.titleMedium)
                            }
                            SECURITY_ASSET_SEPARATION.forEach { spec ->
                                Surface(color = JapSurfaceMuted, shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, JapBorder)) {
                                    Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(spec.title, style = MaterialTheme.typography.titleSmall, color = accent)
                                        Text(spec.controls, style = MaterialTheme.typography.bodySmall, color = JapTextPrimary)
                                        Text(spec.securityRule, style = MaterialTheme.typography.bodySmall, color = JapTextSecondary)
                                    }
                                }
                            }
                        }
                    }

                    state.securityState?.let { sec ->
                        item {
                            var devLabel by remember { mutableStateOf("") }
                            var devKind by remember { mutableStateOf(SecurityDeviceKind.HARDWARE_SECURITY_KEY) }
                            var codeCheck by remember { mutableStateOf("") }

                            JapCard {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Rounded.Devices, null, tint = accent)
                                    Text("Registered Devices & Backup Codes", style = MaterialTheme.typography.titleMedium)
                                }
                                sec.devices.forEach { d ->
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Column {
                                            Text(d.label, style = MaterialTheme.typography.titleSmall)
                                            Text("${d.kind.label} · ${d.status}", style = MaterialTheme.typography.bodySmall, color = if (d.status == "active") JapEmerald else JapRed)
                                        }
                                        if (d.status == "active") {
                                            TextButton(onClick = { onRevokeDevice(d.id) }) { Text("Revoke", color = JapRed) }
                                        }
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    SecurityDeviceKind.entries.forEach { k ->
                                        FilterChip(selected = devKind == k, onClick = { devKind = k }, label = { Text(k.label.split(" ").first()) })
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedTextField(value = devLabel, onValueChange = { devLabel = it }, label = { Text("Device Label") }, singleLine = true, modifier = Modifier.weight(1f))
                                    OutlinedButton(onClick = {
                                        onRegisterDevice(devLabel, devKind)
                                        devLabel = ""
                                    }) { Text("Add") }
                                }

                                HorizontalDivider(color = JapBorder)
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Rounded.Password, null, tint = accent)
                                    Text("Single-Use Backup Codes (${sec.backupCodes.remainingUnused} unused)", style = MaterialTheme.typography.titleSmall)
                                }
                                Button(
                                    onClick = onIssueBackupCodes,
                                    colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = JapObsidian),
                                    modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize()
                                ) { Text("Generate 8 Salted SHA-256 Backup Codes", fontWeight = FontWeight.SemiBold) }

                                if (state.lastGeneratedPlainBackupCodes.isNotEmpty()) {
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        state.lastGeneratedPlainBackupCodes.forEach { code ->
                                            JapBadge(text = code, color = JapAmber)
                                        }
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedTextField(value = codeCheck, onValueChange = { codeCheck = it }, label = { Text("Verify code (JAP-XXXX-YYYY)") }, singleLine = true, modifier = Modifier.weight(1f))
                                    OutlinedButton(onClick = { onVerifyBackupCode(codeCheck); codeCheck = "" }) { Text("Verify") }
                                }
                            }
                        }

                        // 3-of-5 Trusted Guardians & 48h Cooling-Off Recovery
                        item {
                            var gLabel by remember { mutableStateOf("") }
                            var gDid by remember { mutableStateOf("") }
                            var recoveryDev by remember { mutableStateOf("New Pixel 10 Pro") }

                            JapCard {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Rounded.Group, null, tint = accent)
                                    Text("3-of-5 Guardians & 48h Social Recovery", style = MaterialTheme.typography.titleMedium)
                                }
                                sec.guardians.forEach { g ->
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(g.label, style = MaterialTheme.typography.titleSmall)
                                            Text(g.guardianAddressOrDid, style = MonoSmallStyle, color = JapTextSecondary)
                                        }
                                        Row {
                                            if (sec.activeRecovery != null && sec.activeRecovery.status == RecoveryRequestStatus.COOLING_OFF) {
                                                TextButton(onClick = { onApproveRecovery(g.id) }) { Text("Approve", color = JapEmerald) }
                                            }
                                            TextButton(onClick = { onRemoveGuardian(g.id) }) { Text("Remove", color = JapRed) }
                                        }
                                    }
                                }
                                OutlinedTextField(value = gLabel, onValueChange = { gLabel = it }, label = { Text("Guardian Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                OutlinedTextField(value = gDid, onValueChange = { gDid = it }, label = { Text("Guardian DID or 0x Address") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                OutlinedButton(
                                    onClick = {
                                        onAddGuardian(gLabel, gDid, "Offline QR")
                                        gLabel = ""
                                        gDid = ""
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("Add Trusted Guardian (${sec.guardians.size}/5)") }

                                HorizontalDivider(color = JapBorder)
                                val activeRec = sec.activeRecovery
                                if (activeRec == null || activeRec.status == RecoveryRequestStatus.CANCELLED || activeRec.status == RecoveryRequestStatus.EXECUTED) {
                                    OutlinedTextField(value = recoveryDev, onValueChange = { recoveryDev = it }, label = { Text("Replacement Device Label") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                    OutlinedButton(onClick = { onInitiateRecovery(recoveryDev) }, modifier = Modifier.fillMaxWidth()) {
                                        Text("Simulate 48h Recovery Initiation")
                                    }
                                } else {
                                    Surface(color = JapAmber.copy(alpha = 0.14f), shape = RoundedCornerShape(10.dp)) {
                                        Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Text("Active Recovery · ${activeRec.status.label}", style = MaterialTheme.typography.titleSmall, color = JapAmber)
                                            Text("Device: ${activeRec.newDeviceLabel}", style = MaterialTheme.typography.bodySmall)
                                            Text("Approvals: ${activeRec.approvals.size}/${activeRec.thresholdRequired}", style = MaterialTheme.typography.bodySmall)
                                            Text(formatCoolingOffRemaining(activeRec.coolingOffEndsAtEpochSeconds), style = MonoSmallStyle, color = JapTextSecondary)
                                            TextButton(onClick = onCancelRecovery) {
                                                Text("Owner Cancel Recovery", color = JapRed)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Polygon Amoy Contracts Blueprint
                    item {
                        JapCard {
                            Text("Polygon Amoy Contracts Blueprint", style = MaterialTheme.typography.titleMedium)
                            POLYGON_AMOY_CONTRACTS_BLUEPRINT.forEach { spec ->
                                Column(modifier = Modifier.padding(vertical = 4.dp)) {
                                    Text(spec.name, style = MaterialTheme.typography.titleSmall, color = accent)
                                    Text(spec.responsibility, style = MaterialTheme.typography.bodySmall, color = JapTextSecondary)
                                    Text(spec.networkStage, style = MonoSmallStyle, color = JapTextMuted)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
