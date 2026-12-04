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
import androidx.compose.material.icons.rounded.AlternateEmail
import androidx.compose.material.icons.rounded.CurrencyExchange
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.BillingCycle
import com.example.domain.JapDomainPricing
import com.example.domain.JapDomainSubscription
import com.example.domain.RenewalLifecycleState
import com.example.domain.SmartTransactionAlertSeverity
import com.example.domain.SubscriptionAlertSeverity
import com.example.domain.SubscriptionPaymentMethod
import com.example.domain.SubscriptionStatus
import com.example.ui.components.CopyableMonoChip
import com.example.ui.components.JapBadge
import com.example.ui.components.JapCard
import com.example.ui.components.JapSectionHeader
import com.example.ui.components.QrDisplayDialog
import com.example.ui.theme.JapAmber
import com.example.ui.theme.JapBorder
import com.example.ui.theme.JapEmerald
import com.example.ui.theme.JapObsidian
import com.example.ui.theme.JapRed
import com.example.ui.theme.JapSky
import com.example.ui.theme.JapSurface
import com.example.ui.theme.JapSurfaceMuted
import com.example.ui.theme.JapTextMuted
import com.example.ui.theme.JapTextPrimary
import com.example.ui.theme.JapTextSecondary
import com.example.ui.theme.MonoMetricStyle
import com.example.ui.theme.MonoSmallStyle
import com.example.viewmodel.JapIdUiState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DomainsScreen(
    state: JapIdUiState,
    initialTab: Int = 0,
    onSearchQueryChange: (String) -> Unit,
    onClaimDomain: (String, BillingCycle, SubscriptionPaymentMethod, String?) -> Unit,
    onToggleAutoRenew: (String) -> Unit,
    onRenewDomain: (String, BillingCycle) -> Unit,
    onSetSubscriptionStatus: (String, SubscriptionStatus) -> Unit,
    onTransferDomain: (String, String) -> Unit,
    onEvaluateTransferPreflight: (String, String, String) -> Unit,
    onSendCryptoTransfer: (String, String, String, String?) -> Unit
) {
    val accent = state.resolvedTheme.accentColor
    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab) }
    var billingCycle by remember { mutableStateOf(BillingCycle.ANNUAL) }
    var paymentMethod by remember { mutableStateOf(SubscriptionPaymentMethod.POL_WALLET) }
    var txHashInput by remember { mutableStateOf("") }

    var transferTargetSub by remember { mutableStateOf<JapDomainSubscription?>(null) }
    var transferRecipientInput by remember { mutableStateOf("") }

    var showSendReceiveDialog by remember { mutableStateOf(false) }
    var showReceiveQrDialog by remember { mutableStateOf(false) }

    val renewalsData = state.activeRenewalsResponse
    val ownedActive = renewalsData?.renewals.orEmpty().any {
        it.renewalState == RenewalLifecycleState.ACTIVE || it.renewalState == RenewalLifecycleState.EXPIRING_SOON
    }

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
                    eyebrow = ".JAP DOMAIN REGISTRAR & CRYPTO ROUTER",
                    title = ".jap Domains & Transfers",
                    subtitle = "Claim mnemonic-ranked .jap handles with free @jap E2E mail, manage renewals, and route POL/USDC via .jap handles."
                )
            }

            // Subscription Alert Banner
            state.subscriptionAlert?.let { alert ->
                item {
                    val col = when (alert.severity) {
                        SubscriptionAlertSeverity.CRITICAL -> JapRed
                        SubscriptionAlertSeverity.WARNING -> JapAmber
                        SubscriptionAlertSeverity.INFO -> JapSky
                    }
                    JapCard(highlighted = true, accentBorderColor = col) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.WarningAmber, null, tint = col)
                            Text(alert.title, style = MaterialTheme.typography.titleSmall, color = col)
                        }
                        Text(alert.message, style = MaterialTheme.typography.bodySmall, color = JapTextPrimary)
                    }
                }
            }

            // Tab Strip & Quick Crypto Transfer Button
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            label = { Text("Discover & Claim") },
                            modifier = Modifier.testTag("domains_discover_tab")
                        )
                        FilterChip(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            label = { Text("Renewals (${renewalsData?.summary?.totalDomains ?: 0})") },
                            modifier = Modifier.testTag("domains_renewals_tab")
                        )
                    }
                    if (ownedActive) {
                        OutlinedButton(
                            onClick = { showSendReceiveDialog = true },
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("open_send_receive_crypto_button"),
                            border = BorderStroke(1.dp, accent.copy(alpha = 0.6f))
                        ) {
                            Icon(Icons.Rounded.CurrencyExchange, null, Modifier.size(16.dp), tint = accent)
                            Spacer(Modifier.width(6.dp))
                            Text("Send / Receive", color = accent)
                        }
                    }
                }
            }

            if (selectedTab == 0) {
                item {
                    JapCard(highlighted = true, accentBorderColor = accent) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Dns, null, tint = accent)
                            Text("Search & Quote .jap Domain", style = MaterialTheme.typography.titleMedium)
                        }
                        OutlinedTextField(
                            value = state.domainSearchQuery,
                            onValueChange = onSearchQueryChange,
                            label = { Text("Enter desired handle (e.g. alex.jap)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("domain_search_input")
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            JapDomainPricing.SAMPLE_DOMAIN_SHOWCASE.forEach { sample ->
                                FilterChip(
                                    selected = state.domainQuote?.handle == sample,
                                    onClick = { onSearchQueryChange(sample) },
                                    label = { Text(sample) }
                                )
                            }
                        }

                        state.domainQuote?.let { quote ->
                            HorizontalDivider(color = JapBorder)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(quote.handle, style = MaterialTheme.typography.headlineSmall, color = accent)
                                    Text("${quote.tierName} · Memorability ${quote.memorabilityScore}/99", style = MaterialTheme.typography.bodySmall, color = JapTextSecondary)
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    val usd = if (billingCycle == BillingCycle.ANNUAL) quote.annualUsd else quote.monthlyUsd
                                    val pol = if (billingCycle == BillingCycle.ANNUAL) quote.annualPol else quote.monthlyPol
                                    Text("$${String.format("%.2f", usd)}", style = MonoMetricStyle, color = JapTextPrimary)
                                    Text("≈ $pol POL / ${if (billingCycle == BillingCycle.ANNUAL) "yr" else "mo"}", style = MonoSmallStyle, color = JapTextSecondary)
                                }
                            }

                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                quote.memorabilityFactors.forEach { factor ->
                                    JapBadge(text = factor, color = JapSky)
                                }
                            }

                            Surface(
                                color = JapEmerald.copy(alpha = 0.1f),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, JapEmerald.copy(alpha = 0.35f))
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Rounded.AlternateEmail, null, tint = JapEmerald, modifier = Modifier.size(18.dp))
                                    Text(
                                        "Includes free encrypted ${quote.stem}@jap E2E mail identity",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = JapEmerald
                                    )
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(
                                    selected = billingCycle == BillingCycle.ANNUAL,
                                    onClick = { billingCycle = BillingCycle.ANNUAL },
                                    label = { Text("Annual ($${quote.annualUsd})") }
                                )
                                FilterChip(
                                    selected = billingCycle == BillingCycle.MONTHLY,
                                    onClick = { billingCycle = BillingCycle.MONTHLY },
                                    label = { Text("Monthly ($${quote.monthlyUsd})") }
                                )
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(
                                    selected = paymentMethod == SubscriptionPaymentMethod.POL_WALLET,
                                    onClick = { paymentMethod = SubscriptionPaymentMethod.POL_WALLET },
                                    label = { Text("POL Wallet") }
                                )
                                FilterChip(
                                    selected = paymentMethod == SubscriptionPaymentMethod.USDC_SIGNED,
                                    onClick = { paymentMethod = SubscriptionPaymentMethod.USDC_SIGNED },
                                    label = { Text("USDC Signed") }
                                )
                            }

                            OutlinedTextField(
                                value = txHashInput,
                                onValueChange = { txHashInput = it },
                                label = { Text("Optional Polygon Tx Hash (0x... verified via RPC)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )

                            Button(
                                onClick = {
                                    onClaimDomain(quote.handle, billingCycle, paymentMethod, txHashInput)
                                    txHashInput = ""
                                },
                                enabled = state.identity != null && !state.isVerifyingTx,
                                modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("claim_domain_button"),
                                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = JapObsidian)
                            ) {
                                if (state.isVerifyingTx) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = JapObsidian)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Verifying on Polygon RPC...")
                                } else {
                                    Text(
                                        if (state.identity == null) "Connect Wallet to Claim" else "Claim ${quote.handle}",
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                // Renewal Center Tab
                val summary = renewalsData?.summary
                if (summary != null) {
                    item {
                        JapCard {
                            Text("Renewal Center Summary", style = MaterialTheme.typography.titleMedium)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text("${summary.activeCount}", style = MonoMetricStyle, color = JapEmerald)
                                    Text("Active", style = MaterialTheme.typography.bodySmall, color = JapTextSecondary)
                                }
                                Column {
                                    Text("${summary.expiringSoonCount}", style = MonoMetricStyle, color = JapAmber)
                                    Text("Expiring", style = MaterialTheme.typography.bodySmall, color = JapTextSecondary)
                                }
                                Column {
                                    Text("${summary.expiredOrCancelledCount}", style = MonoMetricStyle, color = JapRed)
                                    Text("Attention", style = MaterialTheme.typography.bodySmall, color = JapTextSecondary)
                                }
                                Column {
                                    Text("${summary.autoRenewEnabledCount}", style = MonoMetricStyle, color = accent)
                                    Text("Auto-Renew", style = MaterialTheme.typography.bodySmall, color = JapTextSecondary)
                                }
                            }
                        }
                    }
                }

                val list = renewalsData?.renewals.orEmpty()
                if (list.isEmpty()) {
                    item {
                        JapCard {
                            Text("No .jap Domains Claimed Yet", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Switch to Discover & Claim to search for a custom .jap domain and unlock free encrypted @jap mail + crypto routing.",
                                style = MaterialTheme.typography.bodySmall,
                                color = JapTextSecondary
                            )
                        }
                    }
                } else {
                    items(list, key = { it.subscription.id }) { item ->
                        val sub = item.subscription
                        val badgeColor = when (item.renewalState) {
                            RenewalLifecycleState.ACTIVE -> JapEmerald
                            RenewalLifecycleState.EXPIRING_SOON -> JapAmber
                            RenewalLifecycleState.EXPIRED, RenewalLifecycleState.LEGACY_UNVERIFIED -> JapRed
                            RenewalLifecycleState.CANCELLED -> JapTextMuted
                        }
                        JapCard(highlighted = item.renewalState != RenewalLifecycleState.ACTIVE, accentBorderColor = badgeColor) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(sub.handle, style = MaterialTheme.typography.titleLarge, color = accent)
                                    Text("${sub.freeMailEmail} · ${sub.tierName}", style = MaterialTheme.typography.bodySmall, color = JapTextSecondary)
                                }
                                JapBadge(text = "${item.renewalState.name} (${item.daysRemaining}d)", color = badgeColor)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Auto-Renew Subscription", style = MaterialTheme.typography.bodyMedium)
                                Switch(
                                    checked = sub.autoRenew,
                                    onCheckedChange = { onToggleAutoRenew(sub.id) }
                                )
                            }
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { onRenewDomain(sub.id, BillingCycle.ANNUAL) }) {
                                    Text("Renew 1Y ($${item.quote.annualUsd})")
                                }
                                OutlinedButton(onClick = { onRenewDomain(sub.id, BillingCycle.MONTHLY) }) {
                                    Text("Renew 1M ($${item.quote.monthlyUsd})")
                                }
                                OutlinedButton(onClick = { transferTargetSub = sub }) {
                                    Icon(Icons.Rounded.SwapHoriz, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Transfer")
                                }
                                if (sub.status == SubscriptionStatus.CANCELLED) {
                                    TextButton(onClick = { onSetSubscriptionStatus(sub.id, SubscriptionStatus.ACTIVE) }) {
                                        Text("Reactivate", color = JapEmerald)
                                    }
                                } else {
                                    TextButton(onClick = { onSetSubscriptionStatus(sub.id, SubscriptionStatus.CANCELLED) }) {
                                        Text("Cancel", color = JapRed)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Recent Crypto Transfers Log
            if (state.transfers.isNotEmpty()) {
                item {
                    JapCard {
                        Text("Recent Signed Crypto Transfers", style = MaterialTheme.typography.titleMedium)
                        state.transfers.take(6).forEach { tx ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text("${tx.amount} ${tx.asset} -> ${tx.toHandle ?: tx.toAddress.take(10)}", style = MaterialTheme.typography.bodyMedium)
                                    tx.memo?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = JapTextMuted) }
                                }
                                JapBadge(text = tx.settlementMode.replace('_', ' '), color = JapEmerald)
                            }
                        }
                    }
                }
            }
        }
    }

    // Transfer Ownership Dialog
    transferTargetSub?.let { sub ->
        AlertDialog(
            onDismissRequest = { transferTargetSub = null },
            containerColor = JapSurface,
            title = { Text("Transfer Ownership of ${sub.handle}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Authorize an EIP-191 Polygon domain transfer signature moving ${sub.handle} + its DID binding to a new recipient address or .jap handle.",
                        style = MaterialTheme.typography.bodySmall,
                        color = JapTextSecondary
                    )
                    OutlinedTextField(
                        value = transferRecipientInput,
                        onValueChange = { transferRecipientInput = it },
                        label = { Text("Recipient 0x address or .jap handle") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onTransferDomain(sub.id, transferRecipientInput)
                        transferRecipientInput = ""
                        transferTargetSub = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = JapObsidian)
                ) {
                    Text("Sign Transfer")
                }
            },
            dismissButton = {
                TextButton(onClick = { transferTargetSub = null }) { Text("Cancel") }
            }
        )
    }

    // Send & Receive Crypto Dialog
    if (showSendReceiveDialog && state.identity != null) {
        var toInput by remember { mutableStateOf("") }
        var asset by remember { mutableStateOf("POL") }
        var amount by remember { mutableStateOf("25") }
        var memo by remember { mutableStateOf("") }

        LaunchedEffect(toInput, asset, amount) {
            if (toInput.isNotBlank()) {
                onEvaluateTransferPreflight(toInput, asset, amount)
            }
        }

        AlertDialog(
            onDismissRequest = { showSendReceiveDialog = false },
            containerColor = JapSurface,
            title = { Text("Send & Receive .jap Crypto") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    CopyableMonoChip(
                        value = state.identity.checksumAddress,
                        displayValue = "Receive: ${state.identity.japHandle ?: state.identity.checksumAddress.take(14)}"
                    )
                    OutlinedButton(
                        onClick = { showReceiveQrDialog = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.QrCode2, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Show EIP-681 Receive QR")
                    }
                    HorizontalDivider(color = JapBorder)
                    OutlinedTextField(
                        value = toInput,
                        onValueChange = { toInput = it },
                        label = { Text("To (.jap handle or 0x address)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("POL", "USDC", "USDT").forEach { sym ->
                            FilterChip(
                                selected = asset == sym,
                                onClick = { asset = sym },
                                label = { Text(sym) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = amount,
                        onValueChange = { amount = it },
                        label = { Text("Amount ($asset)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = memo,
                        onValueChange = { memo = it },
                        label = { Text("Optional encrypted note / memo") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (state.preflightTransferAlerts.isNotEmpty()) {
                        state.preflightTransferAlerts.forEach { al ->
                            val col = if (al.severity == SmartTransactionAlertSeverity.CRITICAL) JapRed else JapAmber
                            Surface(color = col.copy(alpha = 0.14f), shape = RoundedCornerShape(8.dp)) {
                                Text(
                                    "${al.severity.label}: ${al.title}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = col,
                                    modifier = Modifier.padding(8.dp)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSendCryptoTransfer(toInput, asset, amount, memo)
                        showSendReceiveDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = JapObsidian)
                ) {
                    Icon(Icons.Rounded.Send, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Sign & Send")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSendReceiveDialog = false }) { Text("Close") }
            }
        )
    }

    if (showReceiveQrDialog && state.identity != null) {
        QrDisplayDialog(
            title = "Receive Polygon Assets",
            subtitle = "EIP-681 Polygon payment request for ${state.identity.japHandle ?: state.identity.checksumAddress.take(10)}",
            payload = "ethereum:${state.identity.checksumAddress}@137",
            theme = state.resolvedTheme,
            onDismiss = { showReceiveQrDialog = false }
        )
    }
}
