package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Business
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.AccountCategory
import com.example.domain.ActivityFilter
import com.example.domain.ActivityHeatmapBuilder
import com.example.domain.BUSINESS_SECTOR_OPTIONS
import com.example.domain.BusinessProfileDetails
import com.example.domain.DailyActivityBucket
import com.example.domain.ECOSYSTEM_SITES
import com.example.domain.INDIVIDUAL_ROLE_OPTIONS
import com.example.domain.IndividualProfileDetails
import com.example.ui.components.CopyableMonoChip
import com.example.ui.components.JapBadge
import com.example.ui.components.JapCard
import com.example.ui.components.JapSectionHeader
import com.example.ui.components.sharePlainText
import com.example.ui.theme.JapBorder
import com.example.ui.theme.JapEmerald
import com.example.ui.theme.JapObsidian
import com.example.ui.theme.JapSky
import com.example.ui.theme.JapSurfaceElevated
import com.example.ui.theme.JapSurfaceMuted
import com.example.ui.theme.JapTextMuted
import com.example.ui.theme.JapTextPrimary
import com.example.ui.theme.JapTextSecondary
import com.example.ui.theme.MonoBodyStyle
import com.example.ui.theme.MonoMetricStyle
import com.example.ui.theme.MonoSmallStyle
import com.example.viewmodel.JapIdUiState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OverviewScreen(
    state: JapIdUiState,
    onCreateWallet: () -> Unit,
    onNavigateToIdentity: () -> Unit,
    onNavigateToDomains: (String) -> Unit,
    onSelectEcosystemSite: (String) -> Unit,
    onSimulateEcosystemSso: (String) -> Unit,
    onSaveProfile: (AccountCategory, IndividualProfileDetails, BusinessProfileDetails) -> Unit,
    onRefreshPortfolio: () -> Unit,
    onToggleMaskBalances: () -> Unit,
    onSetActivityFilter: (ActivityFilter) -> Unit,
    onSetActivityWindowDays: (Int) -> Unit,
    onBuildExportJson: () -> String
) {
    val context = LocalContext.current
    val accent = state.resolvedTheme.accentColor
    var editingProfile by remember { mutableStateOf(false) }
    var selectedDay by remember { mutableStateOf<DailyActivityBucket?>(null) }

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
                    eyebrow = "SELF-SOVEREIGN POLYGON IDENTITY",
                    title = if (state.identity == null) "Welcome to JAP ID" else "JAP ID Command Overview",
                    subtitle = "One non-custodial Polygon DID across Japcoinx, JapcoinPay, Japlink, and japX — keys never leave your device."
                )
            }

            // 1. Identity Quick Status / Onboarding CTA
            item {
                val id = state.identity
                if (id == null) {
                    JapCard(highlighted = true, accentBorderColor = accent) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Rounded.Key, contentDescription = null, tint = accent)
                            Text("Create or Import Your Polygon DID", style = MaterialTheme.typography.titleMedium)
                        }
                        Text(
                            "Generate a local BIP-39 12-word HD wallet (`did:pkh:eip155:137:...`) or connect an existing Polygon address to unlock `.jap` domains, encrypted `@jap` mail, and Verifiable Credentials.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = JapTextSecondary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = onCreateWallet,
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("overview_create_wallet_button"),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = accent,
                                    contentColor = JapObsidian
                                )
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Create DID", fontWeight = FontWeight.SemiBold)
                            }
                            OutlinedButton(
                                onClick = onNavigateToIdentity,
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("overview_import_wallet_button")
                            ) {
                                Text("Import / Watch")
                            }
                        }
                    }
                } else {
                    JapCard(highlighted = true, accentBorderColor = accent) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                JapBadge(
                                    text = if (id.proof?.isVerified == true) "DID VERIFIED" else "DID ACTIVE",
                                    color = if (id.proof?.isVerified == true) JapEmerald else accent
                                )
                                id.japHandle?.let { handle ->
                                    JapBadge(text = handle, color = accent)
                                }
                            }
                            TextButton(
                                onClick = onNavigateToIdentity,
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Text("Manage ID", color = accent)
                            }
                        }
                        CopyableMonoChip(
                            value = id.did,
                            displayValue = id.did,
                            testTag = "overview_did_chip"
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Signer: ${id.connectionMode.name.replace('_', ' ')}",
                                style = MaterialTheme.typography.bodySmall,
                                color = JapTextSecondary
                            )
                            Text(
                                text = "${state.credentialSummaries.count { it.isVerified }} verified VCs · ${state.subscriptions.size} .jap",
                                style = MaterialTheme.typography.bodySmall,
                                color = JapTextSecondary
                            )
                        }
                    }
                }
            }

            // 2. Account Profile Card (Individual / Business)
            if (state.identity != null) {
                item {
                    val prof = state.activeProfile
                    var editCat by remember(prof) { mutableStateOf(prof?.category ?: AccountCategory.INDIVIDUAL) }
                    var indDetails by remember(prof) { mutableStateOf(prof?.individual ?: IndividualProfileDetails()) }
                    var bizDetails by remember(prof) { mutableStateOf(prof?.business ?: BusinessProfileDetails()) }

                    JapCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(accent.copy(alpha = 0.18f))
                                        .border(1.dp, accent.copy(alpha = 0.5f), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = prof?.getInitials() ?: "JP",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = accent
                                    )
                                }
                                Column {
                                    Text(
                                        text = prof?.getDisplayName() ?: "Sovereign Profile",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(
                                        text = if ((prof?.category ?: AccountCategory.INDIVIDUAL) == AccountCategory.BUSINESS) {
                                            "Business · ${prof?.business?.industrySector ?: "Merchant"}"
                                        } else {
                                            "Individual · ${prof?.individual?.preferredRole ?: "Sovereign Holder"}"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = JapTextSecondary
                                    )
                                }
                            }
                            IconButton(
                                onClick = { editingProfile = !editingProfile },
                                modifier = Modifier.testTag("edit_profile_toggle_button")
                            ) {
                                Icon(Icons.Rounded.Edit, contentDescription = "Edit account profile", tint = accent)
                            }
                        }

                        AnimatedVisibility(visible = editingProfile) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                HorizontalDivider(color = JapBorder)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(
                                        selected = editCat == AccountCategory.INDIVIDUAL,
                                        onClick = { editCat = AccountCategory.INDIVIDUAL },
                                        leadingIcon = { Icon(Icons.Rounded.Person, null, Modifier.size(16.dp)) },
                                        label = { Text("Individual") },
                                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = accent.copy(alpha = 0.2f))
                                    )
                                    FilterChip(
                                        selected = editCat == AccountCategory.BUSINESS,
                                        onClick = { editCat = AccountCategory.BUSINESS },
                                        leadingIcon = { Icon(Icons.Rounded.Business, null, Modifier.size(16.dp)) },
                                        label = { Text("Business") },
                                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = accent.copy(alpha = 0.2f))
                                    )
                                }
                                if (editCat == AccountCategory.INDIVIDUAL) {
                                    OutlinedTextField(
                                        value = indDetails.fullName,
                                        onValueChange = { indDetails = indDetails.copy(fullName = it) },
                                        label = { Text("Display Name") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Row(
                                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        INDIVIDUAL_ROLE_OPTIONS.forEach { role ->
                                            FilterChip(
                                                selected = indDetails.preferredRole == role,
                                                onClick = { indDetails = indDetails.copy(preferredRole = role) },
                                                label = { Text(role) }
                                            )
                                        }
                                    }
                                    OutlinedTextField(
                                        value = indDetails.jurisdiction,
                                        onValueChange = { indDetails = indDetails.copy(jurisdiction = it) },
                                        label = { Text("Jurisdiction / Region") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    OutlinedTextField(
                                        value = indDetails.bio,
                                        onValueChange = { indDetails = indDetails.copy(bio = it) },
                                        label = { Text("Public Bio") },
                                        minLines = 2,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                } else {
                                    OutlinedTextField(
                                        value = bizDetails.organizationName,
                                        onValueChange = { bizDetails = bizDetails.copy(organizationName = it) },
                                        label = { Text("Organization Name") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    OutlinedTextField(
                                        value = bizDetails.legalEntityName,
                                        onValueChange = { bizDetails = bizDetails.copy(legalEntityName = it) },
                                        label = { Text("Legal Entity Name") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Row(
                                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        BUSINESS_SECTOR_OPTIONS.forEach { sector ->
                                            FilterChip(
                                                selected = bizDetails.industrySector == sector,
                                                onClick = { bizDetails = bizDetails.copy(industrySector = sector) },
                                                label = { Text(sector) }
                                            )
                                        }
                                    }
                                    OutlinedTextField(
                                        value = bizDetails.websiteUrl,
                                        onValueChange = { bizDetails = bizDetails.copy(websiteUrl = it) },
                                        label = { Text("Website Domain") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                Button(
                                    onClick = {
                                        onSaveProfile(editCat, indDetails, bizDetails)
                                        editingProfile = false
                                    },
                                    modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize(),
                                    colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = JapObsidian)
                                ) {
                                    Text("Save Account Profile", fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }

            // 3. Polygon Total Assets Balance Panel
            if (state.identity != null) {
                item {
                    val portfolio = state.portfolio
                    JapCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Rounded.AccountBalanceWallet, contentDescription = null, tint = accent)
                                Text("Polygon Total Assets", style = MaterialTheme.typography.titleMedium)
                            }
                            Row {
                                IconButton(onClick = onToggleMaskBalances) {
                                    Icon(
                                        imageVector = if (state.maskUsdBalances) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = "Toggle balance visibility",
                                        tint = JapTextSecondary
                                    )
                                }
                                IconButton(
                                    onClick = onRefreshPortfolio,
                                    modifier = Modifier.testTag("refresh_portfolio_button")
                                ) {
                                    if (state.isPortfolioLoading) {
                                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = accent)
                                    } else {
                                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh Polygon assets", tint = accent)
                                    }
                                }
                            }
                        }

                        val totals = portfolio?.totals
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom
                        ) {
                            Column {
                                Text("NET PORTFOLIO ESTIMATE", style = MaterialTheme.typography.labelSmall, color = JapTextMuted)
                                Text(
                                    text = ActivityHeatmapBuilder.formatUsd(totals?.totalUsd ?: 0.0, state.maskUsdBalances),
                                    style = MonoMetricStyle,
                                    color = JapTextPrimary
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "Crypto: ${ActivityHeatmapBuilder.formatUsd(totals?.cryptoUsd ?: 0.0, state.maskUsdBalances)}",
                                    style = MonoSmallStyle,
                                    color = JapTextSecondary
                                )
                                Text(
                                    text = "NFTs & .jap: ${ActivityHeatmapBuilder.formatUsd(totals?.nftUsd ?: 0.0, state.maskUsdBalances)}",
                                    style = MonoSmallStyle,
                                    color = accent
                                )
                            }
                        }

                        if (!portfolio?.rpcError.isNullOrBlank()) {
                            Text(
                                text = portfolio?.rpcError.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = JapTextMuted
                            )
                        }

                        val nonZero = portfolio?.cryptoTokens.orEmpty().filter { it.balanceNumeric > 0.0 || it.symbol == "POL" }
                        if (nonZero.isNotEmpty()) {
                            HorizontalDivider(color = JapBorder)
                            nonZero.forEach { tok ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text("${tok.symbol} · ${tok.name}", style = MaterialTheme.typography.bodyMedium, color = JapTextPrimary)
                                        Text(
                                            text = if (tok.usdPrice != null) "$${String.format("%.4f", tok.usdPrice)} / token" else "Polygon Mainnet",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = JapTextMuted
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = if (state.maskUsdBalances) "•••• ${tok.symbol}" else "${tok.balanceFormatted} ${tok.symbol}",
                                            style = MonoBodyStyle,
                                            color = JapTextPrimary
                                        )
                                        Text(
                                            text = ActivityHeatmapBuilder.formatUsd(tok.usdValue, state.maskUsdBalances),
                                            style = MonoSmallStyle,
                                            color = JapTextSecondary
                                        )
                                    }
                                }
                            }
                        }

                        val nfts = portfolio?.nfts.orEmpty()
                        if (nfts.isNotEmpty()) {
                            HorizontalDivider(color = JapBorder)
                            Text("Verified .jap Domains & Polygon Collectibles (${nfts.size})", style = MaterialTheme.typography.labelLarge)
                            nfts.take(4).forEach { nft ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("${nft.name} (${nft.collectionName})", style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                    JapBadge(text = nft.tierLabel ?: nft.tokenId, color = accent)
                                }
                            }
                        } else {
                            OutlinedButton(
                                onClick = { onNavigateToDomains("discover") },
                                modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize()
                            ) {
                                Text("Claim a .jap Domain Handle + Free @jap Email")
                            }
                        }
                    }
                }
            }

            // 4. Unified Ecosystem Pass Simulator
            item {
                val activeSite = ECOSYSTEM_SITES.firstOrNull { it.id == state.selectedEcosystemSiteId } ?: ECOSYSTEM_SITES.first()
                JapCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.VerifiedUser, contentDescription = null, tint = accent)
                        Text("Unified .jap Ecosystem Pass", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        "One signed Polygon DID login unlocks Japcoinx, JapcoinPay, Japlink, and japX.",
                        style = MaterialTheme.typography.bodySmall,
                        color = JapTextSecondary
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ECOSYSTEM_SITES.forEach { site ->
                            FilterChip(
                                selected = site.id == activeSite.id,
                                onClick = { onSelectEcosystemSite(site.id) },
                                label = { Text(site.domain) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = accent.copy(alpha = 0.2f),
                                    selectedLabelColor = accent
                                )
                            )
                        }
                    }

                    Surface(
                        color = JapSurfaceMuted,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, JapBorder)
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(activeSite.name, style = MaterialTheme.typography.titleSmall, color = JapTextPrimary)
                            Text(activeSite.description, style = MaterialTheme.typography.bodySmall, color = JapTextSecondary)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                activeSite.scopes.forEach { sc -> JapBadge(text = sc, color = JapSky) }
                            }
                        }
                    }

                    Button(
                        onClick = { onSimulateEcosystemSso(activeSite.id) },
                        enabled = state.identity != null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("simulate_ecosystem_sso_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = JapObsidian)
                    ) {
                        Text(activeSite.actionTitle, fontWeight = FontWeight.SemiBold)
                    }

                    state.ecosystemSimResult?.takeIf { it.siteId == activeSite.id }?.let { sim ->
                        Surface(
                            color = JapEmerald.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, JapEmerald.copy(alpha = 0.45f))
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Rounded.CheckCircle, null, tint = JapEmerald, modifier = Modifier.size(16.dp))
                                    Text(sim.statusText, style = MaterialTheme.typography.labelLarge, color = JapEmerald)
                                }
                                Text("Sig: ${sim.signatureHex.take(26)}...", style = MonoSmallStyle, color = JapTextSecondary)
                            }
                        }
                    }
                }
            }

            // 5. Activity Heatmap & JSON Export
            item {
                val heatmap = state.activityHeatmap
                JapCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Identity Activity Heatmap", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${heatmap.summary.totalEvents} events · ${heatmap.summary.activeDays} active days · ${heatmap.summary.longestStreakDays}d streak",
                                style = MaterialTheme.typography.bodySmall,
                                color = JapTextSecondary
                            )
                        }
                        IconButton(
                            onClick = {
                                sharePlainText(context, "JAP ID Activity Log", onBuildExportJson())
                            },
                            modifier = Modifier.testTag("export_activity_json_button")
                        ) {
                            Icon(Icons.Rounded.FileDownload, contentDescription = "Export activity JSON", tint = accent)
                        }
                    }

                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ActivityFilter.entries.forEach { fl ->
                            FilterChip(
                                selected = state.activityFilter == fl,
                                onClick = { onSetActivityFilter(fl) },
                                label = { Text(fl.name) }
                            )
                        }
                        listOf(42, 84, 168).forEach { w ->
                            FilterChip(
                                selected = state.activityWindowDays == w,
                                onClick = { onSetActivityWindowDays(w) },
                                label = { Text("${w / 7}w") }
                            )
                        }
                    }

                    // Matrix Grid (7 rows x N weeks)
                    val weekCount = heatmap.totalWeeks.coerceAtLeast(1)
                    val byCoord = remember(heatmap) {
                        heatmap.days.associateBy { it.weekIndex to it.dayOfWeek }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        for (w in 0 until weekCount) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                for (d in 0..6) {
                                    val bucket = byCoord[w to d]
                                    val count = bucket?.visibleCount ?: 0
                                    val cellColor = when {
                                        bucket == null -> JapSurfaceMuted.copy(alpha = 0.4f)
                                        count == 0 -> JapSurfaceElevated
                                        count == 1 -> accent.copy(alpha = 0.35f)
                                        count == 2 -> accent.copy(alpha = 0.65f)
                                        else -> accent
                                    }
                                    val isSelected = selectedDay?.dateKey != null && selectedDay?.dateKey == bucket?.dateKey
                                    Box(
                                        modifier = Modifier
                                            .size(13.dp)
                                            .clip(RoundedCornerShape(3.dp))
                                            .background(cellColor)
                                            .then(
                                                if (isSelected) Modifier.border(1.5.dp, JapTextPrimary, RoundedCornerShape(3.dp))
                                                else Modifier.border(0.5.dp, JapBorder, RoundedCornerShape(3.dp))
                                            )
                                            .clickable(enabled = bucket != null) { selectedDay = bucket }
                                    )
                                }
                            }
                        }
                    }

                    selectedDay?.let { day ->
                        Surface(
                            color = JapSurfaceMuted,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, JapBorder)
                        ) {
                            Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("${day.dateKey} · ${day.visibleCount} event(s)", style = MaterialTheme.typography.labelLarge, color = accent)
                                if (day.events.isEmpty()) {
                                    Text("No activity logged on this day.", style = MaterialTheme.typography.bodySmall, color = JapTextMuted)
                                } else {
                                    day.events.take(4).forEach { ev ->
                                        Text("• ${ev.action}: ${ev.detail}", style = MaterialTheme.typography.bodySmall, color = JapTextPrimary)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 6. Architecture Overview
            item {
                JapCard {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Security, contentDescription = null, tint = accent)
                        Text("Zero-Custody Three-Layer Architecture", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        "1. Cryptographic Keys: Stored inside Android Keystore / PBKDF2-wrapped AES-256-GCM vaults.\n2. Off-Chain Verifiable Credentials: Personal claims remain locally signed JSON, never posted on-chain.\n3. Selective Disclosure: Share only requested attributes (`Jap Verify`) with EIP-191 holder proofs.",
                        style = MaterialTheme.typography.bodySmall,
                        color = JapTextSecondary
                    )
                }
            }
        }
    }
}
