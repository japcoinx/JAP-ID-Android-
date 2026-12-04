package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.IDENTITY_THEME_PRESETS
import com.example.domain.IdentityThemeHelper
import com.example.domain.SeedBackupReminderReason
import com.example.domain.WalletConnectionMode
import com.example.ui.components.CopyableMonoChip
import com.example.ui.components.JapBadge
import com.example.ui.components.JapCard
import com.example.ui.components.JapSectionHeader
import com.example.ui.components.QrDisplayDialog
import com.example.ui.components.QrScannerDialog
import com.example.ui.theme.JapAmber
import com.example.ui.theme.JapBorder
import com.example.ui.theme.JapEmerald
import com.example.ui.theme.JapObsidian
import com.example.ui.theme.JapSurfaceMuted
import com.example.ui.theme.JapTextMuted
import com.example.ui.theme.JapTextPrimary
import com.example.ui.theme.JapTextSecondary
import com.example.ui.theme.MonoSmallStyle
import com.example.viewmodel.JapIdUiState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IdentityScreen(
    state: JapIdUiState,
    onCreateHdIdentity: (Int) -> Unit,
    onImportMnemonic: (String) -> Unit,
    onImportWatchOnly: (String, String) -> Unit,
    onSignOwnershipProof: () -> Unit,
    onBindPreferredHandle: (String) -> Unit,
    onSelectTheme: (String) -> Unit,
    onDismissNewMnemonic: () -> Unit,
    onConfirmSeedBackup: () -> Unit,
    onImportVcPayload: (String) -> Unit
) {
    val accent = state.resolvedTheme.accentColor
    var importModeTab by remember { mutableIntStateOf(0) } // 0=Create, 1=Import Mnemonic, 2=Watch-Only
    var wordCountChoice by remember { mutableIntStateOf(12) }
    var mnemonicInput by remember { mutableStateOf("") }
    var watchAddressInput by remember { mutableStateOf("") }
    var watchLabelInput by remember { mutableStateOf("Polygon Cold Vault") }
    var handleInput by remember(state.identity?.japHandle) { mutableStateOf(state.identity?.japHandle.orEmpty()) }
    var customHexInput by remember { mutableStateOf(state.resolvedTheme.accentHex) }

    var showShareQr by remember { mutableStateOf(false) }
    var showScanVcQr by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 840.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                JapSectionHeader(
                    eyebrow = "POLYGON DID CONTROLLER · EIP155:137",
                    title = "Polygon Identity & Wallet",
                    subtitle = "Create a local BIP-39 HD wallet, verify ownership via EIP-191 personal_sign, customize your Identity Pass theme, or share/scan QRs."
                )
            }

            // Seed Backup Reminder Alert (30-day rule)
            if (state.seedBackupStatus.shouldShowAlert) {
                item {
                    JapCard(highlighted = true, accentBorderColor = JapAmber) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = JapAmber)
                            Text(
                                text = if (state.seedBackupStatus.reason == SeedBackupReminderReason.NEVER_BACKED_UP) {
                                    "Seed Phrase Backup Recommended"
                                } else {
                                    "30-Day Seed Backup Check Due (${state.seedBackupStatus.daysSinceBackup}d ago)"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                color = JapAmber
                            )
                        }
                        Text(
                            "Ensure your 12/24-word recovery phrase is stored safely offline. Reveal it anytime in Security Center.",
                            style = MaterialTheme.typography.bodySmall,
                            color = JapTextSecondary
                        )
                        OutlinedButton(
                            onClick = onConfirmSeedBackup,
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("confirm_seed_backup_button"),
                            border = BorderStroke(1.dp, JapAmber.copy(alpha = 0.6f))
                        ) {
                            Text("Mark Offline Backup Verified", color = JapAmber)
                        }
                    }
                }
            }

            // Newly Created Mnemonic Banner
            if (!state.newlyCreatedMnemonic.isNullOrBlank()) {
                item {
                    val words = state.newlyCreatedMnemonic.split(" ")
                    JapCard(highlighted = true, accentBorderColor = JapAmber) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Back Up Your New Recovery Phrase", style = MaterialTheme.typography.titleMedium, color = JapAmber)
                            TextButton(onClick = onDismissNewMnemonic) { Text("Hide") }
                        }
                        Text(
                            "Write these ${words.size} words down offline. JAP ID never sends or stores plaintext seed phrases on external servers.",
                            style = MaterialTheme.typography.bodySmall,
                            color = JapTextSecondary
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            words.forEachIndexed { idx, word ->
                                Surface(
                                    color = JapSurfaceMuted,
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, JapBorder)
                                ) {
                                    Text(
                                        text = "${idx + 1}. $word",
                                        style = MonoSmallStyle,
                                        color = JapTextPrimary,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    onConfirmSeedBackup()
                                    onDismissNewMnemonic()
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = JapAmber, contentColor = JapObsidian),
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Text("I Saved My Phrase", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }

            // Active Polygon DID Summary Card
            state.identity?.let { id ->
                item {
                    JapCard(highlighted = true, accentBorderColor = accent) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                JapBadge(
                                    text = if (id.connectionMode == WalletConnectionMode.WATCH_ONLY) "WATCH-ONLY" else "NON-CUSTODIAL HD",
                                    color = if (id.connectionMode == WalletConnectionMode.WATCH_ONLY) JapAmber else JapEmerald
                                )
                                if (id.proof?.isVerified == true) {
                                    JapBadge(text = "EIP-191 VERIFIED", color = JapEmerald)
                                }
                            }
                            if (!state.livePolBalance.isNullOrBlank()) {
                                Text("${state.livePolBalance} POL", style = MonoSmallStyle, color = accent)
                            }
                        }

                        Text("Polygon DID", style = MaterialTheme.typography.labelMedium, color = JapTextMuted)
                        CopyableMonoChip(value = id.did, testTag = "identity_did_copy_chip")

                        Text("EIP-55 Checksum Address", style = MaterialTheme.typography.labelMedium, color = JapTextMuted)
                        CopyableMonoChip(value = id.checksumAddress, testTag = "identity_address_copy_chip")

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { showShareQr = true },
                                modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("share_identity_qr_button"),
                                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = JapObsidian)
                            ) {
                                Icon(Icons.Rounded.QrCode2, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Share QR", fontWeight = FontWeight.SemiBold)
                            }
                            OutlinedButton(
                                onClick = { showScanVcQr = true },
                                modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("scan_vc_qr_button")
                            ) {
                                Icon(Icons.Rounded.QrCodeScanner, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Scan VC QR")
                            }
                        }
                    }
                }

                // Ownership Challenge & Proof Verification
                item {
                    JapCard {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Verified, null, tint = accent)
                            Text("Proof of Wallet Ownership (EIP-191)", style = MaterialTheme.typography.titleMedium)
                        }
                        Text(
                            "Generates a single-use cryptographic nonce challenge, signs via secp256k1 personal_sign, and verifies address recovery locally.",
                            style = MaterialTheme.typography.bodySmall,
                            color = JapTextSecondary
                        )
                        Button(
                            onClick = onSignOwnershipProof,
                            enabled = id.connectionMode == WalletConnectionMode.LOCAL_HD_KEY && state.hasUnlockedSigner,
                            modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("sign_ownership_proof_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = JapObsidian)
                        ) {
                            Icon(Icons.Rounded.Fingerprint, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Generate & Sign Ownership Proof", fontWeight = FontWeight.SemiBold)
                        }
                        id.proof?.let { proof ->
                            Surface(
                                color = JapSurfaceMuted,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, JapEmerald.copy(alpha = 0.45f))
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Icon(Icons.Rounded.CheckCircle, null, tint = JapEmerald, modifier = Modifier.size(16.dp))
                                        Text("ecrecover Matched Active Address", style = MaterialTheme.typography.labelLarge, color = JapEmerald)
                                    }
                                    Text("Challenge: ${proof.challengeId}", style = MonoSmallStyle, color = JapTextSecondary)
                                    Text("Recovered: ${proof.recoveredAddress}", style = MonoSmallStyle, color = JapTextPrimary)
                                    Text("Signature: ${proof.signature.take(36)}...", style = MonoSmallStyle, color = JapTextMuted)
                                }
                            }
                        }
                    }
                }

                // Preferred Handle & Identity Theme Picker
                item {
                    JapCard {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.ColorLens, null, tint = accent)
                            Text("Identity Pass Handle & Theme", style = MaterialTheme.typography.titleMedium)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = handleInput,
                                onValueChange = { handleInput = it },
                                label = { Text("Preferred .jap handle") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = { onBindPreferredHandle(handleInput) },
                                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = JapObsidian),
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Text("Bind", fontWeight = FontWeight.SemiBold)
                            }
                        }

                        Text("Identity Accent & QR Tint", style = MaterialTheme.typography.labelLarge)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            IDENTITY_THEME_PRESETS.forEach { preset ->
                                val col = IdentityThemeHelper.resolveIdentityTheme(preset.id).accentColor
                                val selected = state.resolvedTheme.selection.equals(preset.id, ignoreCase = true)
                                Surface(
                                    onClick = { onSelectTheme(preset.id) },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (selected) col.copy(alpha = 0.16f) else JapSurfaceMuted,
                                    border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) col else JapBorder)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(14.dp)
                                                .clip(CircleShape)
                                                .background(col)
                                        )
                                        Text(preset.label, style = MaterialTheme.typography.labelMedium, color = JapTextPrimary)
                                    }
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = customHexInput,
                                onValueChange = { customHexInput = it },
                                label = { Text("Custom #RRGGBB Accent") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedButton(
                                onClick = { onSelectTheme(customHexInput) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Text("Apply")
                            }
                        }
                    }
                }
            }

            // Wallet Create / Import / Watch-Only Switcher
            item {
                JapCard {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Shield, null, tint = accent)
                        Text(
                            if (state.identity == null) "Connect or Create Wallet" else "Switch / Re-Import Wallet",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("New HD", "Import Seed", "Watch-Only").forEachIndexed { index, title ->
                            FilterChip(
                                selected = importModeTab == index,
                                onClick = { importModeTab = index },
                                label = { Text(title) }
                            )
                        }
                    }

                    when (importModeTab) {
                        0 -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(12, 24).forEach { wc ->
                                    FilterChip(
                                        selected = wordCountChoice == wc,
                                        onClick = { wordCountChoice = wc },
                                        label = { Text("$wc Words") }
                                    )
                                }
                            }
                            Button(
                                onClick = { onCreateHdIdentity(wordCountChoice) },
                                modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("create_hd_wallet_button"),
                                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = JapObsidian)
                            ) {
                                Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Generate $wordCountChoice-Word Polygon HD Identity", fontWeight = FontWeight.SemiBold)
                            }
                        }
                        1 -> {
                            OutlinedTextField(
                                value = mnemonicInput,
                                onValueChange = { mnemonicInput = it },
                                label = { Text("Enter 12 or 24 BIP-39 recovery words") },
                                minLines = 3,
                                modifier = Modifier.fillMaxWidth().testTag("import_mnemonic_input")
                            )
                            Button(
                                onClick = {
                                    onImportMnemonic(mnemonicInput)
                                    mnemonicInput = ""
                                },
                                modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("import_mnemonic_button"),
                                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = JapObsidian)
                            ) {
                                Text("Derive m/44'/60'/0'/0/0 & Unlock Signer", fontWeight = FontWeight.SemiBold)
                            }
                        }
                        else -> {
                            OutlinedTextField(
                                value = watchAddressInput,
                                onValueChange = { watchAddressInput = it },
                                label = { Text("0x Polygon Address (42 hex chars)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("watch_only_address_input")
                            )
                            OutlinedTextField(
                                value = watchLabelInput,
                                onValueChange = { watchLabelInput = it },
                                label = { Text("Wallet Label") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedButton(
                                onClick = { onImportWatchOnly(watchAddressInput, watchLabelInput) },
                                modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("connect_watch_only_button")
                            ) {
                                Icon(Icons.Rounded.Visibility, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Connect Watch-Only Polygon DID")
                            }
                        }
                    }

                    if (state.identity == null) {
                        OutlinedButton(
                            onClick = { showScanVcQr = true },
                            modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Rounded.QrCodeScanner, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Scan Off-Chain Verifiable Credential QR")
                        }
                    }
                }
            }
        }
    }

    if (showShareQr && state.identity != null) {
        val qrPayload = buildString {
            append("""{"did":"${state.identity.did}","address":"${state.identity.checksumAddress}","chainId":137""")
            state.identity.japHandle?.let { append(""","handle":"$it"""") }
            append("}")
        }
        QrDisplayDialog(
            title = state.identity.japHandle ?: "Polygon DID Pass",
            subtitle = "Share your CAIP-10 Polygon DID identifier for verification across JAP ID ecosystem apps.",
            payload = qrPayload,
            theme = state.resolvedTheme,
            onDismiss = { showShareQr = false }
        )
    }

    if (showScanVcQr) {
        QrScannerDialog(
            title = "Scan Verifiable Credential QR",
            onPayloadScanned = onImportVcPayload,
            onDismiss = { showScanVcQr = false }
        )
    }
}
