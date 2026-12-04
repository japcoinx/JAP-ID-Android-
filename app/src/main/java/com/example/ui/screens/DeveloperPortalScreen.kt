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
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.AppPlatform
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
fun DeveloperPortalScreen(
    state: JapIdUiState,
    onCreateApp: (String, AppPlatform, String, List<String>) -> Unit,
    onRotateAppKey: (String) -> Unit,
    onToggleRevokeApp: (String) -> Unit,
    onDeleteCustomApp: (String) -> Unit,
    onRunHandshakeTest: (String) -> Unit
) {
    val accent = state.resolvedTheme.accentColor
    var appName by remember { mutableStateOf("") }
    var primaryDomain by remember { mutableStateOf("") }
    var platform by remember { mutableStateOf(AppPlatform.ANDROID_APP) }
    var selectedScopes by remember { mutableStateOf(setOf("did:read", "challenge:verify", "vc:verify")) }
    var snippetTab by remember { mutableIntStateOf(0) }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.widthIn(max = 840.dp).fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                JapSectionHeader(
                    eyebrow = "JAP ID SDK & API PORTAL",
                    title = "Developer Portal",
                    subtitle = "Inspect core Ecosystem Pass integrations, mint client API keys for partner Android/Web apps, and test live EIP-191 handshakes."
                )
            }

            // One-time Revealed API Key Banner
            state.oneTimeRevealedApiKey?.let { apiKey ->
                item {
                    JapCard(highlighted = true, accentBorderColor = JapAmber) {
                        Text("Copy New One-Time Partner API Key", style = MaterialTheme.typography.titleSmall, color = JapAmber)
                        Text(
                            "Shown once. Store in your Secrets Manager or server environment.",
                            style = MaterialTheme.typography.bodySmall,
                            color = JapTextSecondary
                        )
                        CopyableMonoChip(value = apiKey)
                    }
                }
            }

            // Live Handshake Log
            state.developerHandshakeLog?.let { log ->
                item {
                    JapCard(highlighted = true, accentBorderColor = JapEmerald) {
                        Text("Live Challenge / Verify Handshake Result", style = MaterialTheme.typography.titleSmall, color = JapEmerald)
                        Surface(color = JapSurfaceMuted, shape = RoundedCornerShape(8.dp)) {
                            Text(log, style = MonoSmallStyle, color = JapTextPrimary, modifier = Modifier.padding(10.dp))
                        }
                    }
                }
            }

            // Register New App Form
            item {
                JapCard {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Code, null, tint = accent)
                        Text("Register Partner App & Mint Client ID", style = MaterialTheme.typography.titleMedium)
                    }
                    OutlinedTextField(
                        value = appName,
                        onValueChange = { appName = it },
                        label = { Text("Application Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("dev_app_name_input")
                    )
                    OutlinedTextField(
                        value = primaryDomain,
                        onValueChange = { primaryDomain = it },
                        label = { Text("Primary Domain / Android Package") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("dev_app_domain_input")
                    )
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AppPlatform.entries.forEach { p ->
                            FilterChip(selected = platform == p, onClick = { platform = p }, label = { Text(p.label) })
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("did:read", "challenge:verify", "vc:verify", "jap:resolve").forEach { sc ->
                            val active = sc in selectedScopes
                            FilterChip(
                                selected = active,
                                onClick = { selectedScopes = if (active) selectedScopes - sc else selectedScopes + sc },
                                label = { Text(sc) }
                            )
                        }
                    }
                    Button(
                        onClick = {
                            onCreateApp(appName, platform, primaryDomain, selectedScopes.toList())
                            appName = ""
                            primaryDomain = ""
                        },
                        modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("create_dev_app_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = JapObsidian)
                    ) {
                        Text("Generate Client ID & API Key", fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            // Registered Apps List
            items(state.developerApps, key = { it.id }) { app ->
                JapCard(highlighted = app.isEcosystemCore, accentBorderColor = accent) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(app.name, style = MaterialTheme.typography.titleMedium)
                            Text("${app.platform.label} · ${app.primaryDomain}", style = MaterialTheme.typography.bodySmall, color = JapTextSecondary)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (app.isEcosystemCore) JapBadge(text = "CORE", color = accent)
                            JapBadge(
                                text = app.status.uppercase(),
                                color = if (app.status == "active") JapEmerald else JapRed
                            )
                        }
                    }
                    CopyableMonoChip(value = app.clientId, displayValue = "Client: ${app.clientId}")
                    Text("Key Prefix: ${app.keyPrefix} · Requests: ${app.requestCount}", style = MonoSmallStyle, color = JapTextMuted)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        app.scopes.forEach { sc -> JapBadge(text = sc, color = JapSky) }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(onClick = { onRunHandshakeTest(app.id) }) {
                            Icon(Icons.Rounded.PlayArrow, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Test Handshake")
                        }
                        if (!app.isEcosystemCore) {
                            Row {
                                IconButton(onClick = { onRotateAppKey(app.id) }) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = "Rotate API Key", tint = accent)
                                }
                                TextButton(onClick = { onToggleRevokeApp(app.id) }) {
                                    Text(if (app.status == "active") "Revoke" else "Enable", color = JapAmber)
                                }
                                IconButton(onClick = { onDeleteCustomApp(app.id) }) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Delete app", tint = JapRed)
                                }
                            }
                        }
                    }
                }
            }

            // SDK Code Snippets
            item {
                val sampleClient = state.developerApps.firstOrNull()?.clientId ?: "japid_client_demo"
                val snippet = when (snippetTab) {
                    0 -> """
                        // Android Kotlin (JAP ID SDK)
                        val challenge = JapIdCryptoEngine.buildOwnershipChallenge(identity, "$sampleClient")
                        val proof = JapIdCryptoEngine.signAndVerifyChallenge(identity, challenge, hdAccount)
                        require(proof.isVerified)
                    """.trimIndent()
                    1 -> """
                        // Web TypeScript
                        const challenge = await japId.requestChallenge({ clientId: "$sampleClient", did });
                        const sig = await ethereum.request({ method: "personal_sign", params: [challenge.message, addr] });
                        const session = await japId.verify({ challengeId: challenge.challengeId, signature: sig });
                    """.trimIndent()
                    else -> """
                        // Node.js Backend Verification
                        import { verifyMessage } from "ethers";
                        const recovered = verifyMessage(challenge.message, signature).toLowerCase();
                        if (recovered !== expectedAddress) throw new Error("Invalid Polygon DID proof");
                    """.trimIndent()
                }
                JapCard {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Terminal, null, tint = accent)
                        Text("Integration Snippets", style = MaterialTheme.typography.titleMedium)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Android Kotlin", "Web TS", "Node.js").forEachIndexed { i, title ->
                            FilterChip(selected = snippetTab == i, onClick = { snippetTab = i }, label = { Text(title) })
                        }
                    }
                    HorizontalDivider(color = JapBorder)
                    CopyableMonoChip(value = snippet, displayValue = snippet.lines().first())
                    Surface(color = JapSurfaceMuted, shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, JapBorder)) {
                        Text(snippet, style = MonoSmallStyle, color = JapTextPrimary, modifier = Modifier.fillMaxWidth().padding(12.dp))
                    }
                }
            }
        }
    }
}
