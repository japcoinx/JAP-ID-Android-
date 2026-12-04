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
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Reply
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Verified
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.ContactFilterCategory
import com.example.domain.ContactGroupCategory
import com.example.domain.DecryptedMailMessage
import com.example.ui.components.CopyableMonoChip
import com.example.ui.components.JapBadge
import com.example.ui.components.JapCard
import com.example.ui.components.JapSectionHeader
import com.example.ui.components.sharePlainText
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
fun JapMailScreen(
    state: JapIdUiState,
    onGenerateMailKeypair: (String?) -> Unit,
    onSendMail: (String, String, String, String?, Boolean) -> Unit,
    onMarkRead: (String) -> Unit,
    onSaveContact: (String, String, String, ContactGroupCategory) -> Unit,
    onDeleteContact: (String) -> Unit,
    onSaveTemplate: (String, String?, String) -> Unit,
    onDeleteTemplate: (String) -> Unit,
    onSaveEmailSignature: (String, String, String, Boolean, Boolean, Boolean, Boolean) -> Unit,
    onExportRecoveryBundle: (String) -> Unit,
    onRestoreRecoveryBundle: (String, String) -> Unit
) {
    val context = LocalContext.current
    val accent = state.resolvedTheme.accentColor
    var subTab by remember { mutableIntStateOf(0) } // 0=Inbox, 1=Sent, 2=Compose, 3=Contacts, 4=Settings, 5=Keys
    var customAlias by remember { mutableStateOf("") }

    // Compose state
    var composeRecipient by remember { mutableStateOf("") }
    var composeSubject by remember { mutableStateOf("") }
    var composeBody by remember { mutableStateOf("") }
    var composeReplyToId by remember { mutableStateOf<String?>(null) }
    var composeIncludeSig by remember { mutableStateOf(true) }

    val ownEntry = state.identity?.address?.let { addr ->
        state.mailDirectory.firstOrNull { it.address.equals(addr, ignoreCase = true) }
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
                    eyebrow = "END-TO-END ENCRYPTED @JAP MAIL · ECDH P-256",
                    title = "Jap Mail",
                    subtitle = "Zero-server-readability E2E messaging using ECDH P-256 + HKDF-SHA256 + AES-256-GCM + EIP-191 envelope attestation."
                )
            }

            // Activation Card if no keypair loaded
            if (state.localMailKeypair == null) {
                item {
                    JapCard(highlighted = true, accentBorderColor = accent) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Lock, null, tint = accent)
                            Text("Activate @jap Mail Keypair", style = MaterialTheme.typography.titleMedium)
                        }
                        Text(
                            "Generates an on-device NIST P-256 ECDH encryption keypair and registers your `@jap` email alias signed with your Polygon wallet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = JapTextSecondary
                        )
                        OutlinedTextField(
                            value = customAlias,
                            onValueChange = { customAlias = it },
                            label = { Text("Optional alias (defaults to claimed .jap stem)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = { onGenerateMailKeypair(customAlias) },
                            enabled = state.identity != null && state.hasUnlockedSigner,
                            modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("activate_jap_mail_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = JapObsidian)
                        ) {
                            Icon(Icons.Rounded.Key, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Generate P-256 Key & Register @jap", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            } else if (ownEntry != null) {
                item {
                    JapCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.AlternateEmail, null, tint = accent)
                                Text(ownEntry.japEmail, style = MaterialTheme.typography.titleMedium, color = accent)
                            }
                            JapBadge(text = "P-256 ACTIVE", color = JapEmerald)
                        }
                        CopyableMonoChip(
                            value = ownEntry.keyFingerprint,
                            displayValue = "Fingerprint: ${ownEntry.keyFingerprint.take(24)}..."
                        )
                    }
                }
            }

            // Mail Sub-Navigation Chips
            item {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        "Inbox (${state.unreadMailCount})",
                        "Sent (${state.decryptedSent.size})",
                        "Compose",
                        "Contacts (${state.savedContacts.size})",
                        "Signature & Templates",
                        "Keys & Recovery"
                    ).forEachIndexed { idx, label ->
                        FilterChip(
                            selected = subTab == idx,
                            onClick = { subTab = idx },
                            label = { Text(label) },
                            modifier = Modifier.testTag("mail_subtab_$idx")
                        )
                    }
                }
            }

            when (subTab) {
                0, 1 -> {
                    val messages = if (subTab == 0) state.decryptedInbox else state.decryptedSent
                    if (messages.isEmpty()) {
                        item {
                            JapCard {
                                Icon(Icons.Rounded.Inbox, null, tint = JapTextMuted, modifier = Modifier.size(28.dp))
                                Text(
                                    if (subTab == 0) "Your Encrypted @jap Inbox is Empty" else "No Sent @jap Messages",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    "Send an encrypted self-test email or compose to a directory contact using the Compose tab.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = JapTextSecondary
                                )
                                if (ownEntry != null) {
                                    OutlinedButton(
                                        onClick = {
                                            composeRecipient = ownEntry.japEmail
                                            composeSubject = "Encrypted @jap Self-Check"
                                            composeBody = "End-to-end ECDH P-256 + AES-256-GCM verification payload."
                                            subTab = 2
                                        }
                                    ) {
                                        Text("Compose Encrypted Test Message")
                                    }
                                }
                            }
                        }
                    } else {
                        items(messages, key = { it.envelope.id }) { msg ->
                            MailEnvelopeCard(
                                message = msg,
                                isInbox = (subTab == 0),
                                accent = accent,
                                onMarkRead = { onMarkRead(msg.envelope.id) },
                                onReply = {
                                    composeRecipient = if (subTab == 0) msg.envelope.senderHandle else msg.envelope.recipientHandle
                                    composeSubject = "Re: ${msg.payload?.subject ?: "Encrypted Message"}"
                                    composeReplyToId = msg.envelope.id
                                    subTab = 2
                                }
                            )
                        }
                    }
                }

                2 -> {
                    // Compose E2E Mail
                    item {
                        JapCard(highlighted = true, accentBorderColor = accent) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.Send, null, tint = accent)
                                Text("Compose E2E Encrypted Mail", style = MaterialTheme.typography.titleMedium)
                            }
                            if (state.mailDirectory.isNotEmpty()) {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    state.mailDirectory.forEach { dir ->
                                        FilterChip(
                                            selected = composeRecipient.equals(dir.japEmail, ignoreCase = true),
                                            onClick = { composeRecipient = dir.japEmail },
                                            label = { Text(dir.japEmail) }
                                        )
                                    }
                                }
                            }
                            OutlinedTextField(
                                value = composeRecipient,
                                onValueChange = { composeRecipient = it },
                                label = { Text("Recipient (@jap, .jap, or 0x address)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("mail_compose_recipient")
                            )
                            OutlinedTextField(
                                value = composeSubject,
                                onValueChange = { composeSubject = it },
                                label = { Text("Encrypted Subject") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("mail_compose_subject")
                            )
                            if (state.mailTemplates.isNotEmpty()) {
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    state.mailTemplates.forEach { tpl ->
                                        OutlinedButton(onClick = {
                                            if (!tpl.subject.isNullOrBlank() && composeSubject.isBlank()) composeSubject = tpl.subject
                                            composeBody = tpl.body
                                        }) {
                                            Text("Insert: ${tpl.title}")
                                        }
                                    }
                                }
                            }
                            OutlinedTextField(
                                value = composeBody,
                                onValueChange = { composeBody = it },
                                label = { Text("Encrypted Message Body") },
                                minLines = 5,
                                modifier = Modifier.fillMaxWidth().testTag("mail_compose_body")
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Attach Wallet-Signed Signature", style = MaterialTheme.typography.bodySmall)
                                Switch(checked = composeIncludeSig, onCheckedChange = { composeIncludeSig = it })
                            }
                            Button(
                                onClick = {
                                    onSendMail(composeRecipient, composeSubject, composeBody, composeReplyToId, composeIncludeSig)
                                    composeSubject = ""
                                    composeBody = ""
                                    composeReplyToId = null
                                    subTab = 1
                                },
                                enabled = state.localMailKeypair != null,
                                modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("send_encrypted_mail_button"),
                                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = JapObsidian)
                            ) {
                                Icon(Icons.Rounded.Lock, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Encrypt AES-256-GCM & Sign Envelope", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }

                3 -> {
                    // Contacts Tab
                    item {
                        var filter by remember { mutableStateOf(ContactFilterCategory.ALL) }
                        var newHandle by remember { mutableStateOf("") }
                        var newAddress by remember { mutableStateOf("") }
                        var newName by remember { mutableStateOf("") }
                        var newGroup by remember { mutableStateOf(ContactGroupCategory.PERSONAL) }

                        JapCard {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.Contacts, null, tint = accent)
                                Text("Add @jap Directory Contact", style = MaterialTheme.typography.titleMedium)
                            }
                            OutlinedTextField(
                                value = newHandle,
                                onValueChange = { newHandle = it },
                                label = { Text("Handle or Email (e.g. satoshi.jap)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = newAddress,
                                onValueChange = { newAddress = it },
                                label = { Text("0x Polygon Address") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = newName,
                                onValueChange = { newName = it },
                                label = { Text("Display Name") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ContactGroupCategory.entries.forEach { grp ->
                                    FilterChip(
                                        selected = newGroup == grp,
                                        onClick = { newGroup = grp },
                                        label = { Text(grp.label) }
                                    )
                                }
                            }
                            Button(
                                onClick = {
                                    onSaveContact(newHandle, newAddress, newName, newGroup)
                                    newHandle = ""
                                    newAddress = ""
                                    newName = ""
                                },
                                modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize(),
                                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = JapObsidian)
                            ) {
                                Text("Save Contact", fontWeight = FontWeight.SemiBold)
                            }

                            HorizontalDivider(color = JapBorder)
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                ContactFilterCategory.entries.forEach { cat ->
                                    FilterChip(
                                        selected = filter == cat,
                                        onClick = { filter = cat },
                                        label = { Text(cat.label) }
                                    )
                                }
                            }
                            val shown = state.savedContacts.filter { c ->
                                when (filter) {
                                    ContactFilterCategory.ALL, ContactFilterCategory.SAVED -> true
                                    ContactFilterCategory.PERSONAL -> c.category == ContactGroupCategory.PERSONAL
                                    ContactFilterCategory.WORK -> c.category == ContactGroupCategory.WORK
                                    ContactFilterCategory.VIP -> c.category == ContactGroupCategory.VIP
                                }
                            }
                            if (shown.isEmpty()) {
                                Text("No saved contacts in this group.", style = MaterialTheme.typography.bodySmall, color = JapTextMuted)
                            } else {
                                shown.forEach { c ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("${c.displayName} (${c.category.label})", style = MaterialTheme.typography.titleSmall)
                                            Text("${c.japEmail} · ${c.address.take(12)}...", style = MonoSmallStyle, color = JapTextSecondary)
                                        }
                                        Row {
                                            TextButton(onClick = {
                                                composeRecipient = c.japEmail
                                                subTab = 2
                                            }) { Text("Mail", color = accent) }
                                            IconButton(onClick = { onDeleteContact(c.address) }) {
                                                Icon(Icons.Rounded.Delete, contentDescription = "Remove contact", tint = JapRed)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                4 -> {
                    // Settings: Email Signature & Templates
                    item {
                        val existingSig = state.activeMailSignature
                        var displayName by remember(existingSig) { mutableStateOf(existingSig?.displayName.orEmpty()) }
                        var tagline by remember(existingSig) { mutableStateOf(existingSig?.roleOrTagline.orEmpty()) }
                        var sigBody by remember(existingSig) { mutableStateOf(existingSig?.bodyText ?: "Sent via JAP ID E2E @jap Mail") }
                        var incDid by remember(existingSig) { mutableStateOf(existingSig?.includeDidFooter ?: true) }
                        var incFp by remember(existingSig) { mutableStateOf(existingSig?.includeFingerprintFooter ?: true) }

                        var tplTitle by remember { mutableStateOf("") }
                        var tplSubject by remember { mutableStateOf("") }
                        var tplBody by remember { mutableStateOf("") }

                        JapCard {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.Draw, null, tint = accent)
                                Text("Wallet-Signed Email Signature", style = MaterialTheme.typography.titleMedium)
                            }
                            OutlinedTextField(
                                value = displayName,
                                onValueChange = { displayName = it },
                                label = { Text("Display Name") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = tagline,
                                onValueChange = { tagline = it },
                                label = { Text("Role / Organization") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = sigBody,
                                onValueChange = { sigBody = it },
                                label = { Text("Signature Text") },
                                minLines = 2,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Include Polygon DID in footer", style = MaterialTheme.typography.bodySmall)
                                Switch(checked = incDid, onCheckedChange = { incDid = it })
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Include P-256 Key Fingerprint", style = MaterialTheme.typography.bodySmall)
                                Switch(checked = incFp, onCheckedChange = { incFp = it })
                            }
                            Button(
                                onClick = {
                                    onSaveEmailSignature(displayName, tagline, sigBody, incDid, incFp, true, true)
                                },
                                modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize(),
                                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = JapObsidian)
                            ) {
                                Text("Sign & Save @jap Email Signature", fontWeight = FontWeight.SemiBold)
                            }
                        }

                        Spacer(Modifier.size(12.dp))

                        JapCard {
                            Text("Reusable Message Templates", style = MaterialTheme.typography.titleMedium)
                            OutlinedTextField(
                                value = tplTitle,
                                onValueChange = { tplTitle = it },
                                label = { Text("Template Title") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = tplSubject,
                                onValueChange = { tplSubject = it },
                                label = { Text("Default Subject (Optional)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = tplBody,
                                onValueChange = { tplBody = it },
                                label = { Text("Template Body") },
                                minLines = 3,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedButton(
                                onClick = {
                                    onSaveTemplate(tplTitle, tplSubject, tplBody)
                                    tplTitle = ""
                                    tplSubject = ""
                                    tplBody = ""
                                },
                                modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize()
                            ) {
                                Text("Save Template")
                            }
                            state.mailTemplates.forEach { tpl ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(tpl.title, style = MaterialTheme.typography.titleSmall)
                                        Text(tpl.body, style = MaterialTheme.typography.bodySmall, color = JapTextSecondary, maxLines = 2)
                                    }
                                    IconButton(onClick = { onDeleteTemplate(tpl.id) }) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Delete template", tint = JapRed)
                                    }
                                }
                            }
                        }
                    }
                }

                else -> {
                    // Keys & Recovery Tab
                    item {
                        var exportPass by remember { mutableStateOf("") }
                        var restoreJson by remember { mutableStateOf("") }
                        var restorePass by remember { mutableStateOf("") }

                        JapCard {
                            Text("Export Encrypted P-256 Recovery Bundle", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Protects your @jap P-256 private decryption key using PBKDF2-SHA256 (310,000 iterations) + AES-256-GCM.",
                                style = MaterialTheme.typography.bodySmall,
                                color = JapTextSecondary
                            )
                            OutlinedTextField(
                                value = exportPass,
                                onValueChange = { exportPass = it },
                                label = { Text("Passphrase (min 8 chars)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(
                                onClick = { onExportRecoveryBundle(exportPass) },
                                enabled = state.localMailKeypair != null,
                                modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize(),
                                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = JapObsidian)
                            ) {
                                Text("Generate Encrypted Bundle", fontWeight = FontWeight.SemiBold)
                            }
                            state.exportedRecoveryBundleJson?.let { json ->
                                CopyableMonoChip(value = json, displayValue = "Encrypted Key Bundle (${json.length} bytes)")
                                OutlinedButton(
                                    onClick = { sharePlainText(context, "@jap Encrypted Key Backup", json) },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Rounded.Share, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Share Key Recovery JSON")
                                }
                            }

                            HorizontalDivider(color = JapBorder)
                            Text("Restore P-256 Key from Backup JSON", style = MaterialTheme.typography.titleMedium)
                            OutlinedTextField(
                                value = restoreJson,
                                onValueChange = { restoreJson = it },
                                label = { Text("Paste Encrypted Bundle JSON") },
                                minLines = 3,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = restorePass,
                                onValueChange = { restorePass = it },
                                label = { Text("Decryption Passphrase") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedButton(
                                onClick = { onRestoreRecoveryBundle(restoreJson, restorePass) },
                                modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize()
                            ) {
                                Text("Decrypt & Restore @jap Key")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MailEnvelopeCard(
    message: DecryptedMailMessage,
    isInbox: Boolean,
    accent: androidx.compose.ui.graphics.Color,
    onMarkRead: () -> Unit,
    onReply: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val env = message.envelope
    val payload = message.payload
    JapCard(
        highlighted = isInbox && !env.readByRecipient,
        accentBorderColor = accent
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = payload?.subject ?: "Encrypted Message (Key Locked)",
                    style = MaterialTheme.typography.titleMedium,
                    color = JapTextPrimary
                )
                Text(
                    text = if (isInbox) "From: ${env.senderHandle}" else "To: ${env.recipientHandle}",
                    style = MonoSmallStyle,
                    color = accent
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (message.signatureVerified) {
                    JapBadge(text = "EIP-191 VERIFIED", color = JapEmerald)
                }
                if (isInbox && !env.readByRecipient) {
                    JapBadge(text = "UNREAD", color = JapAmber)
                }
            }
        }

        if (payload != null) {
            Text(
                text = payload.body,
                style = MaterialTheme.typography.bodyMedium,
                color = JapTextPrimary,
                maxLines = if (expanded) 50 else 3
            )
            payload.signatureBlock?.let { sig ->
                Surface(
                    color = JapSurfaceMuted,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, if (message.emailSignatureVerified) JapEmerald.copy(alpha = 0.4f) else JapBorder)
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (message.emailSignatureVerified) {
                                Icon(Icons.Rounded.Verified, null, tint = JapEmerald, modifier = Modifier.size(14.dp))
                            }
                            Text(
                                text = sig.displayName ?: sig.japEmail,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (message.emailSignatureVerified) JapEmerald else JapTextSecondary
                            )
                        }
                        if (!sig.roleOrTagline.isNullOrBlank()) {
                            Text(sig.roleOrTagline, style = MaterialTheme.typography.bodySmall, color = JapTextSecondary)
                        }
                        Text(sig.bodyText, style = MaterialTheme.typography.bodySmall, color = JapTextMuted)
                    }
                }
            }
        } else {
            Text(
                text = message.decryptError ?: "Unable to decrypt envelope.",
                style = MaterialTheme.typography.bodySmall,
                color = JapRed
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            TextButton(onClick = {
                expanded = !expanded
                if (isInbox && !env.readByRecipient) onMarkRead()
            }) {
                Text(if (expanded) "Collapse" else "Read Full", color = JapSky)
            }
            TextButton(onClick = onReply) {
                Icon(Icons.Rounded.Reply, null, Modifier.size(16.dp), tint = accent)
                Spacer(Modifier.width(4.dp))
                Text("Reply", color = accent)
            }
        }
    }
}
