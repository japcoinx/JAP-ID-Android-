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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.VERIFIER_PRESETS
import com.example.domain.VerifiablePresentation
import com.example.ui.components.CopyableMonoChip
import com.example.ui.components.JapBadge
import com.example.ui.components.JapCard
import com.example.ui.components.JapSectionHeader
import com.example.ui.components.QrDisplayDialog
import com.example.ui.components.QrScannerDialog
import com.example.ui.components.sharePlainText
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
fun CredentialsScreen(
    state: JapIdUiState,
    onImportVcPayload: (String) -> Unit,
    onIssueLocalVc: (String) -> Unit,
    onToggleRevokeVc: (String) -> Unit,
    onSimulateTamperVc: (String) -> Unit,
    onDeleteVc: (String) -> Unit,
    onAddTrustedIssuer: (String, String, String) -> Unit,
    onToggleIssuerTrust: (String) -> Unit
) {
    val accent = state.resolvedTheme.accentColor
    var showScanner by remember { mutableStateOf(false) }
    var issuerName by remember { mutableStateOf("") }
    var issuerAddr by remember { mutableStateOf("") }
    var issuerRole by remember { mutableStateOf("KYB / Compliance Authority") }

    val summaryMap = remember(state.credentialSummaries) {
        state.credentialSummaries.associateBy { it.id }
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.widthIn(max = 840.dp).fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                JapSectionHeader(
                    eyebrow = "OFF-CHAIN W3C VERIFIABLE CREDENTIALS",
                    title = "Credential Vault & Verifier",
                    subtitle = "5-check cryptographic verification (ECDSA signature, issuer trust, DID binding, expiry, revocation) performed strictly on-device."
                )
            }

            item {
                JapCard(highlighted = true, accentBorderColor = accent) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { showScanner = true },
                            modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("credentials_scan_qr_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = JapObsidian)
                        ) {
                            Icon(Icons.Rounded.QrCodeScanner, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Scan / Import VC", fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Text("Issue Signed Credential (Fresh Local Authority Key)", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(onClick = { onIssueLocalVc("polygon_defi") }, enabled = state.identity != null) {
                            Icon(Icons.Rounded.Add, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("KYC-Lite VC")
                        }
                        OutlinedButton(onClick = { onIssueLocalVc("builders_dao") }, enabled = state.identity != null) {
                            Icon(Icons.Rounded.Add, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Builders DAO VC")
                        }
                        OutlinedButton(onClick = { onIssueLocalVc("summit_checkin") }, enabled = state.identity != null) {
                            Icon(Icons.Rounded.Add, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Summit Ticket VC")
                        }
                    }
                }
            }

            if (state.credentials.isEmpty()) {
                item {
                    JapCard {
                        Icon(Icons.Rounded.Badge, null, tint = JapTextMuted, modifier = Modifier.size(28.dp))
                        Text("No Credentials in Local Vault", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Scan a W3C Verifiable Credential QR code or issue a fresh KYC-Lite / DAO / Summit credential above to inspect the 5-check verifier.",
                            style = MaterialTheme.typography.bodySmall,
                            color = JapTextSecondary
                        )
                    }
                }
            } else {
                items(state.credentials, key = { it.id }) { doc ->
                    val summary = summaryMap[doc.id]
                    val verified = summary?.isVerified == true
                    JapCard(highlighted = verified, accentBorderColor = if (verified) JapEmerald else JapRed) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(summary?.credentialType ?: doc.type.last(), style = MaterialTheme.typography.titleMedium)
                                Text("Issuer: ${doc.issuer.name}", style = MaterialTheme.typography.bodySmall, color = JapTextSecondary)
                            }
                            JapBadge(
                                text = if (verified) "5/5 VERIFIED" else "FAILED CHECK",
                                color = if (verified) JapEmerald else JapRed
                            )
                        }

                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            doc.credentialSubject.claims.forEach { (k, v) ->
                                JapBadge(text = "$k: $v", color = JapSky)
                            }
                        }

                        HorizontalDivider(color = JapBorder)
                        summary?.verificationDetails?.forEach { chk ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (chk.passed) Icons.Rounded.CheckCircle else Icons.Rounded.Cancel,
                                    contentDescription = null,
                                    tint = if (chk.passed) JapEmerald else JapRed,
                                    modifier = Modifier.size(16.dp)
                                )
                                Column {
                                    Text(chk.label, style = MaterialTheme.typography.labelLarge, color = if (chk.passed) JapTextPrimary else JapRed)
                                    Text(chk.reason, style = MaterialTheme.typography.bodySmall, color = JapTextSecondary)
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row {
                                TextButton(onClick = { onToggleRevokeVc(doc.id) }) {
                                    Text(if (doc.id in state.revokedCredentialIds) "Unrevoke" else "Test Revoke", color = accent)
                                }
                                TextButton(onClick = { onSimulateTamperVc(doc.id) }) {
                                    Text("Test Tamper", color = JapRed)
                                }
                            }
                            IconButton(onClick = { onDeleteVc(doc.id) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Remove credential", tint = JapTextMuted)
                            }
                        }
                    }
                }
            }

            // Trusted Issuer Registry
            item {
                JapCard {
                    Text("Trusted Issuer Registry", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Deprecated public V1 test keys are automatically blocked.",
                        style = MaterialTheme.typography.bodySmall,
                        color = JapTextSecondary
                    )
                    state.trustedIssuers.forEach { iss ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(iss.name, style = MaterialTheme.typography.titleSmall)
                                Text("${iss.role} · ${iss.address.take(12)}...", style = MonoSmallStyle, color = JapTextSecondary)
                            }
                            Switch(checked = iss.trusted, onCheckedChange = { onToggleIssuerTrust(iss.id) })
                        }
                    }
                    HorizontalDivider(color = JapBorder)
                    OutlinedTextField(
                        value = issuerName,
                        onValueChange = { issuerName = it },
                        label = { Text("Issuer Organization Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = issuerAddr,
                        onValueChange = { issuerAddr = it },
                        label = { Text("Issuer Polygon 0x Address") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = issuerRole,
                        onValueChange = { issuerRole = it },
                        label = { Text("Authority Role") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedButton(
                        onClick = {
                            onAddTrustedIssuer(issuerName, issuerAddr, issuerRole)
                            issuerName = ""
                            issuerAddr = ""
                        },
                        modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize()
                    ) {
                        Text("Add Trusted Issuer")
                    }
                }
            }
        }
    }

    if (showScanner) {
        QrScannerDialog(
            title = "Import Verifiable Credential",
            onPayloadScanned = onImportVcPayload,
            onDismiss = { showScanner = false }
        )
    }
}

@Composable
fun JapVerifyScreen(
    state: JapIdUiState,
    onCreatePresentation: (String, Set<String>) -> Unit,
    onSerializePresentation: (VerifiablePresentation) -> String
) {
    val context = LocalContext.current
    val accent = state.resolvedTheme.accentColor
    var selectedPresetId by remember { mutableStateOf(VERIFIER_PRESETS.first().id) }
    var customDomain by remember { mutableStateOf(VERIFIER_PRESETS.first().verifierDomain) }
    var selectedClaims by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showVpQr by remember { mutableStateOf(false) }

    val availableClaims = remember(state.credentials, state.credentialSummaries) {
        val verifiedIds = state.credentialSummaries.filter { it.isVerified }.map { it.id }.toSet()
        val pairs = linkedMapOf<String, String>()
        state.credentials.filter { it.id in verifiedIds }.forEach { doc ->
            doc.credentialSubject.claims.forEach { (k, v) ->
                if (!pairs.containsKey(k)) pairs[k] = v
            }
        }
        pairs
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.widthIn(max = 840.dp).fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                JapSectionHeader(
                    eyebrow = "SELECTIVE DISCLOSURE · JAP VERIFY",
                    title = "Jap Verify Presentations",
                    subtitle = "Disclose only the exact claims requested by a verifier — cryptographically bound to your Polygon DID via EIP-191."
                )
            }

            item {
                JapCard(highlighted = true, accentBorderColor = accent) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.VerifiedUser, null, tint = accent)
                        Text("1. Select Verifier Request Preset", style = MaterialTheme.typography.titleMedium)
                    }
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        VERIFIER_PRESETS.forEach { preset ->
                            FilterChip(
                                selected = selectedPresetId == preset.id,
                                onClick = {
                                    selectedPresetId = preset.id
                                    customDomain = preset.verifierDomain
                                    selectedClaims = preset.requestedClaims.filter { it in availableClaims.keys }.toSet()
                                },
                                label = { Text(preset.verifierName) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = customDomain,
                        onValueChange = { customDomain = it },
                        label = { Text("Verifier Domain") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    HorizontalDivider(color = JapBorder)
                    Text("2. Pick Claims to Disclose (${availableClaims.size} verified available)", style = MaterialTheme.typography.titleSmall)
                    if (availableClaims.isEmpty()) {
                        Text(
                            "No verified credentials currently available. Issue or import a VC in the Credentials tab first.",
                            style = MaterialTheme.typography.bodySmall,
                            color = JapTextSecondary
                        )
                    } else {
                        availableClaims.forEach { (key, value) ->
                            val checked = key in selectedClaims
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { isChecked ->
                                        selectedClaims = if (isChecked) selectedClaims + key else selectedClaims - key
                                    }
                                )
                                Column {
                                    Text(key, style = MaterialTheme.typography.labelLarge)
                                    Text(value, style = MonoSmallStyle, color = JapTextSecondary)
                                }
                            }
                        }
                    }

                    Button(
                        onClick = { onCreatePresentation(customDomain, selectedClaims) },
                        enabled = state.identity != null && selectedClaims.isNotEmpty() && state.hasUnlockedSigner,
                        modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("sign_vp_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = JapObsidian)
                    ) {
                        Text("Sign Selective Disclosure Presentation", fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            state.generatedPresentation?.let { vp ->
                val audit = state.presentationAuditResult
                val json = onSerializePresentation(vp)
                item {
                    JapCard(highlighted = true, accentBorderColor = if (audit?.isValid == true) JapEmerald else JapRed) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Independent Verifier Audit", style = MaterialTheme.typography.titleMedium)
                            JapBadge(
                                text = if (audit?.isValid == true) "AUDIT PASSED" else "FAILED",
                                color = if (audit?.isValid == true) JapEmerald else JapRed
                            )
                        }
                        audit?.checks?.forEach { chk ->
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(
                                    imageVector = if (chk.passed) Icons.Rounded.CheckCircle else Icons.Rounded.Cancel,
                                    contentDescription = null,
                                    tint = if (chk.passed) JapEmerald else JapRed,
                                    modifier = Modifier.size(16.dp)
                                )
                                Column {
                                    Text(chk.label, style = MaterialTheme.typography.labelLarge)
                                    Text(chk.detail, style = MaterialTheme.typography.bodySmall, color = JapTextSecondary)
                                }
                            }
                        }
                        CopyableMonoChip(value = json, displayValue = "VP JSON (${vp.disclosedClaims.size} claims · ${json.length}B)")
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { showVpQr = true },
                                modifier = Modifier.weight(1f).minimumInteractiveComponentSize()
                            ) {
                                Icon(Icons.Rounded.QrCode2, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Show VP QR")
                            }
                            Button(
                                onClick = { sharePlainText(context, "JAP Verify Presentation", json) },
                                modifier = Modifier.weight(1f).minimumInteractiveComponentSize(),
                                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = JapObsidian)
                            ) {
                                Icon(Icons.Rounded.Share, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Share JSON", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showVpQr && state.generatedPresentation != null) {
        QrDisplayDialog(
            title = "Jap Verify Selective Proof",
            subtitle = "Present to ${state.generatedPresentation.verifierDomain} for instant holder ecrecover verification.",
            payload = onSerializePresentation(state.generatedPresentation),
            theme = state.resolvedTheme,
            onDismiss = { showVpQr = false }
        )
    }
}
