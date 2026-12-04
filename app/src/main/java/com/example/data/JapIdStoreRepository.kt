package com.example.data

import android.content.Context
import com.example.crypto.EncryptedVaultEnvelope
import com.example.crypto.JapMailCryptoEngine
import com.example.crypto.KeccakAndAddress
import com.example.crypto.LocalMailKeypair
import com.example.crypto.VaultCryptoManager
import com.example.domain.AccountCategory
import com.example.domain.AccountSecurityState
import com.example.domain.ActivityCategory
import com.example.domain.AppPlatform
import com.example.domain.BackupCodeSummary
import com.example.domain.BillingCycle
import com.example.domain.BusinessProfileDetails
import com.example.domain.ContactGroupCategory
import com.example.domain.CredentialIssuer
import com.example.domain.CredentialProof
import com.example.domain.CredentialSubject
import com.example.domain.CryptoTransferRecord
import com.example.domain.DeveloperApp
import com.example.domain.EncryptedMailEnvelope
import com.example.domain.GuardianApprovalRecord
import com.example.domain.GuardianMember
import com.example.domain.IndividualProfileDetails
import com.example.domain.JapAccountProfile
import com.example.domain.JapActivityEvent
import com.example.domain.JapDomainSubscription
import com.example.domain.JapIdIdentity
import com.example.domain.MailBodyTemplate
import com.example.domain.MailDirectoryEntry
import com.example.domain.MailEmailSignatureConfig
import com.example.domain.MailPublicKeyJwk
import com.example.domain.MultisigConfirmation
import com.example.domain.MultisigOwner
import com.example.domain.MultisigOwnerRole
import com.example.domain.MultisigProposalStatus
import com.example.domain.MultisigTransactionKind
import com.example.domain.MultisigTransactionProposal
import com.example.domain.MultisigVaultConfig
import com.example.domain.OwnershipProof
import com.example.domain.RecoveryRequestRecord
import com.example.domain.RecoveryRequestStatus
import com.example.domain.RegisteredSecurityDevice
import com.example.domain.SavedMailContact
import com.example.domain.SecurityDeviceKind
import com.example.domain.SecurityEventLogEntry
import com.example.domain.SmartTransactionAlertItem
import com.example.domain.SmartTransactionAlertRule
import com.example.domain.SmartTransactionAlertSettings
import com.example.domain.SmartTransactionAlertSeverity
import com.example.domain.SubscriptionPaymentMethod
import com.example.domain.SubscriptionStatus
import com.example.domain.TrustedIssuer
import com.example.domain.VerifiableCredentialDocument
import com.example.domain.WalletConnectionMode
import com.example.domain.WrappedAesKeyBox
import com.example.domain.LiveSmartTransactionAlertRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Local device persistence store enforcing the JAP ID security invariant:
 * NEVER stores unencrypted private keys, mnemonics, or seed phrases in plain files.
 * Sensitive cryptographic secrets live strictly inside `EncryptedVaultEnvelope` (AES-256-GCM).
 */
data class PersistedAppState(
    val identity: JapIdIdentity? = null,
    val encryptedVault: EncryptedVaultEnvelope? = null,
    val autoLockMinutes: Int = 5,
    val identityThemeSelection: String = "gold",
    val seedBackupTimestamps: Map<String, Long> = emptyMap(),
    val lastRecoveryTestByDid: Map<String, Long> = emptyMap(),
    val accountProfiles: Map<String, JapAccountProfile> = emptyMap(),
    val credentials: List<VerifiableCredentialDocument> = emptyList(),
    val revokedCredentialIds: List<String> = emptyList(),
    val trustedIssuers: List<TrustedIssuer> = emptyList(),
    val subscriptions: List<JapDomainSubscription> = emptyList(),
    val transfers: List<CryptoTransferRecord> = emptyList(),
    val mailDirectory: List<MailDirectoryEntry> = emptyList(),
    val mailEnvelopes: List<EncryptedMailEnvelope> = emptyList(),
    val savedContacts: List<SavedMailContact> = emptyList(),
    val mailTemplates: List<MailBodyTemplate> = emptyList(),
    val mailSignatures: List<MailEmailSignatureConfig> = emptyList(),
    val multisigVaults: Map<String, MultisigVaultConfig> = emptyMap(),
    val securityStates: Map<String, AccountSecurityState> = emptyMap(),
    val backupCodeHashesByAddress: Map<String, List<Pair<String, String>>> = emptyMap(), // id -> sha256
    val activityEvents: List<JapActivityEvent> = emptyList(),
    val developerApps: List<DeveloperApp> = emptyList()
)

class JapIdStoreRepository(private val context: Context) {
    private val storeFile = File(context.filesDir, "japid_standalone_store_v2.json")

    suspend fun loadState(): PersistedAppState = withContext(Dispatchers.IO) {
        if (!storeFile.exists()) {
            return@withContext defaultSeededState()
        }
        runCatching {
            val json = JSONObject(storeFile.readText(Charsets.UTF_8))
            decodeState(json)
        }.getOrElse { defaultSeededState() }
    }

    suspend fun saveState(state: PersistedAppState) = withContext(Dispatchers.IO) {
        val json = encodeState(state)
        // Security invariant guard: fail-closed if plaintext private key / mnemonic field ever leaked
        val raw = json.toString()
        check(!raw.contains("\"privateKeyBytes\"") && !raw.contains("\"privateKey\":")) {
            "Security invariant violation: raw private keys cannot be written unencrypted."
        }
        storeFile.writeText(raw, Charsets.UTF_8)
    }

    suspend fun wipeAll() = withContext(Dispatchers.IO) {
        VaultCryptoManager.deleteKeystoreKey()
        if (storeFile.exists()) storeFile.delete()
    }

    private fun defaultSeededState(): PersistedAppState {
        val now = System.currentTimeMillis() / 1000L
        val seededApps = listOf(
            DeveloperApp(
                id = "app_japcoinx",
                clientId = "japid_client_japcoinx",
                name = "Japcoinx Exchange",
                platform = AppPlatform.WEB_APP,
                primaryDomain = "Japcoinx.com",
                allowedOrigins = listOf("https://japcoinx.com", "https://www.japcoinx.com"),
                scopes = listOf("did:read", "challenge:verify", "vc:verify", "jap:resolve"),
                keyPrefix = "japid_live_core_x9...8a2f",
                status = "active",
                isEcosystemCore = true,
                ownerAddress = null,
                createdAtEpochSeconds = now,
                lastUsedAtEpochSeconds = null,
                requestCount = 0
            ),
            DeveloperApp(
                id = "app_japcoinpay",
                clientId = "japid_client_japcoinpay",
                name = "JapcoinPay Checkout",
                platform = AppPlatform.WEBSITE,
                primaryDomain = "JapcoinPay.com",
                allowedOrigins = listOf("https://japcoinpay.com", "https://checkout.japcoinpay.com"),
                scopes = listOf("did:read", "challenge:verify", "vc:verify", "jap:resolve"),
                keyPrefix = "japid_live_core_p4...11c0",
                status = "active",
                isEcosystemCore = true,
                ownerAddress = null,
                createdAtEpochSeconds = now,
                lastUsedAtEpochSeconds = null,
                requestCount = 0
            ),
            DeveloperApp(
                id = "app_japlink",
                clientId = "japid_client_japlink",
                name = "Japlink Identity Router",
                platform = AppPlatform.WEBSITE,
                primaryDomain = "Japlink.com",
                allowedOrigins = listOf("https://japlink.com", "https://www.japlink.com"),
                scopes = listOf("did:read", "challenge:verify", "jap:resolve"),
                keyPrefix = "japid_live_core_l2...7e41",
                status = "active",
                isEcosystemCore = true,
                ownerAddress = null,
                createdAtEpochSeconds = now,
                lastUsedAtEpochSeconds = null,
                requestCount = 0
            ),
            DeveloperApp(
                id = "app_japx",
                clientId = "japid_client_japx",
                name = "japX Web3 Suite",
                platform = AppPlatform.WEB_APP,
                primaryDomain = "japX.app",
                allowedOrigins = listOf("https://japx.app", "https://app.japx.app"),
                scopes = listOf("did:read", "challenge:verify", "vc:verify", "jap:resolve"),
                keyPrefix = "japid_live_core_w7...9d03",
                status = "active",
                isEcosystemCore = true,
                ownerAddress = null,
                createdAtEpochSeconds = now,
                lastUsedAtEpochSeconds = null,
                requestCount = 0
            )
        )
        return PersistedAppState(developerApps = seededApps)
    }

    private fun encodeState(state: PersistedAppState): JSONObject {
        val root = JSONObject()
        state.identity?.let { root.put("identity", encodeIdentity(it)) }
        state.encryptedVault?.let {
            root.put("encryptedVault", JSONObject(VaultCryptoManager.serializeEnvelope(it)))
        }
        root.put("autoLockMinutes", state.autoLockMinutes)
        root.put("identityThemeSelection", state.identityThemeSelection)
        root.put("seedBackupTimestamps", JSONObject(state.seedBackupTimestamps))
        root.put("lastRecoveryTestByDid", JSONObject(state.lastRecoveryTestByDid))

        val profilesObj = JSONObject()
        state.accountProfiles.forEach { (k, v) -> profilesObj.put(k, encodeProfile(v)) }
        root.put("accountProfiles", profilesObj)

        root.put("credentials", JSONArray().apply { state.credentials.forEach { put(encodeCredential(it)) } })
        root.put("revokedCredentialIds", JSONArray(state.revokedCredentialIds))
        root.put("trustedIssuers", JSONArray().apply { state.trustedIssuers.forEach { put(encodeIssuer(it)) } })
        root.put("subscriptions", JSONArray().apply { state.subscriptions.forEach { put(encodeSubscription(it)) } })
        root.put("transfers", JSONArray().apply { state.transfers.forEach { put(encodeTransfer(it)) } })
        root.put("mailDirectory", JSONArray().apply { state.mailDirectory.forEach { put(encodeDirectoryEntry(it)) } })
        root.put("mailEnvelopes", JSONArray().apply { state.mailEnvelopes.forEach { put(encodeMailEnvelope(it)) } })
        root.put("savedContacts", JSONArray().apply { state.savedContacts.forEach { put(encodeContact(it)) } })
        root.put("mailTemplates", JSONArray().apply { state.mailTemplates.forEach { put(encodeTemplate(it)) } })
        root.put("mailSignatures", JSONArray().apply { state.mailSignatures.forEach { put(encodeMailSignature(it)) } })

        val multisigObj = JSONObject()
        state.multisigVaults.forEach { (k, v) -> multisigObj.put(k, encodeMultisigVault(v)) }
        root.put("multisigVaults", multisigObj)

        val secObj = JSONObject()
        state.securityStates.forEach { (k, v) -> secObj.put(k, encodeSecurityState(v)) }
        root.put("securityStates", secObj)

        val bcObj = JSONObject()
        state.backupCodeHashesByAddress.forEach { (k, list) ->
            bcObj.put(k, JSONArray().apply {
                list.forEach { (id, hash) -> put(JSONObject().put("id", id).put("hash", hash)) }
            })
        }
        root.put("backupCodeHashesByAddress", bcObj)

        root.put("activityEvents", JSONArray().apply { state.activityEvents.forEach { put(encodeActivity(it)) } })
        root.put("developerApps", JSONArray().apply { state.developerApps.forEach { put(encodeDeveloperApp(it)) } })
        return root
    }

    private fun decodeState(root: JSONObject): PersistedAppState {
        val identity = root.optJSONObject("identity")?.let(::decodeIdentity)
        val encryptedVault = root.optJSONObject("encryptedVault")?.toString()?.let {
            VaultCryptoManager.deserializeEnvelope(it)
        }
        val seedMap = mutableMapOf<String, Long>()
        root.optJSONObject("seedBackupTimestamps")?.let { obj ->
            obj.keys().forEach { k -> seedMap[k] = obj.optLong(k) }
        }
        val recTestMap = mutableMapOf<String, Long>()
        root.optJSONObject("lastRecoveryTestByDid")?.let { obj ->
            obj.keys().forEach { k -> recTestMap[k] = obj.optLong(k) }
        }
        val profiles = mutableMapOf<String, JapAccountProfile>()
        root.optJSONObject("accountProfiles")?.let { obj ->
            obj.keys().forEach { k -> profiles[k] = decodeProfile(obj.getJSONObject(k)) }
        }
        val creds = decodeArray(root.optJSONArray("credentials"), ::decodeCredential)
        val revoked = mutableListOf<String>().apply {
            root.optJSONArray("revokedCredentialIds")?.let { arr ->
                for (i in 0 until arr.length()) add(arr.getString(i))
            }
        }
        val issuers = decodeArray(root.optJSONArray("trustedIssuers"), ::decodeIssuer)
        val subs = decodeArray(root.optJSONArray("subscriptions"), ::decodeSubscription)
        val transfers = decodeArray(root.optJSONArray("transfers"), ::decodeTransfer)
        val mailDir = decodeArray(root.optJSONArray("mailDirectory"), ::decodeDirectoryEntry)
        val mailEnvs = decodeArray(root.optJSONArray("mailEnvelopes"), ::decodeMailEnvelope)
        val contacts = decodeArray(root.optJSONArray("savedContacts"), ::decodeContact)
        val templates = decodeArray(root.optJSONArray("mailTemplates"), ::decodeTemplate)
        val sigs = decodeArray(root.optJSONArray("mailSignatures"), ::decodeMailSignature)

        val vaults = mutableMapOf<String, MultisigVaultConfig>()
        root.optJSONObject("multisigVaults")?.let { obj ->
            obj.keys().forEach { k -> vaults[k] = decodeMultisigVault(obj.getJSONObject(k)) }
        }
        val secStates = mutableMapOf<String, AccountSecurityState>()
        root.optJSONObject("securityStates")?.let { obj ->
            obj.keys().forEach { k -> secStates[k] = decodeSecurityState(obj.getJSONObject(k)) }
        }
        val bcMap = mutableMapOf<String, List<Pair<String, String>>>()
        root.optJSONObject("backupCodeHashesByAddress")?.let { obj ->
            obj.keys().forEach { k ->
                val arr = obj.optJSONArray(k) ?: JSONArray()
                bcMap[k] = (0 until arr.length()).map { i ->
                    val o = arr.getJSONObject(i)
                    o.getString("id") to o.getString("hash")
                }
            }
        }
        val activities = decodeArray(root.optJSONArray("activityEvents"), ::decodeActivity)
        val devApps = decodeArray(root.optJSONArray("developerApps"), ::decodeDeveloperApp)
            .ifEmpty { defaultSeededState().developerApps }

        return PersistedAppState(
            identity = identity,
            encryptedVault = encryptedVault,
            autoLockMinutes = root.optInt("autoLockMinutes", 5),
            identityThemeSelection = root.optString("identityThemeSelection", "gold"),
            seedBackupTimestamps = seedMap,
            lastRecoveryTestByDid = recTestMap,
            accountProfiles = profiles,
            credentials = creds,
            revokedCredentialIds = revoked,
            trustedIssuers = issuers,
            subscriptions = subs,
            transfers = transfers,
            mailDirectory = mailDir,
            mailEnvelopes = mailEnvs,
            savedContacts = contacts,
            mailTemplates = templates,
            mailSignatures = sigs,
            multisigVaults = vaults,
            securityStates = secStates,
            backupCodeHashesByAddress = bcMap,
            activityEvents = activities,
            developerApps = devApps
        )
    }

    private fun <T> decodeArray(arr: JSONArray?, mapper: (JSONObject) -> T): List<T> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            runCatching { mapper(arr.getJSONObject(i)) }.getOrNull()
        }
    }

    private fun encodeIdentity(id: JapIdIdentity) = JSONObject().apply {
        put("chainId", id.chainId)
        put("address", id.address)
        put("checksumAddress", id.checksumAddress)
        put("did", id.did)
        id.japHandle?.let { put("japHandle", it) }
        id.walletName?.let { put("walletName", it) }
        put("connectionMode", id.connectionMode.name)
        id.proof?.let { p ->
            put("proof", JSONObject().apply {
                put("challengeId", p.challengeId)
                put("nonce", p.nonce)
                put("message", p.message)
                put("signature", p.signature)
                put("recoveredAddress", p.recoveredAddress)
                put("verifiedAtEpochSeconds", p.verifiedAtEpochSeconds)
                put("expiresAtEpochSeconds", p.expiresAtEpochSeconds)
                put("isVerified", p.isVerified)
            })
        }
        put("connectedAtEpochSeconds", id.connectedAtEpochSeconds)
    }

    private fun decodeIdentity(obj: JSONObject): JapIdIdentity {
        val proofObj = obj.optJSONObject("proof")
        val proof = proofObj?.let {
            OwnershipProof(
                challengeId = it.getString("challengeId"),
                nonce = it.getString("nonce"),
                message = it.getString("message"),
                signature = it.getString("signature"),
                recoveredAddress = it.getString("recoveredAddress"),
                verifiedAtEpochSeconds = it.getLong("verifiedAtEpochSeconds"),
                expiresAtEpochSeconds = it.getLong("expiresAtEpochSeconds"),
                isVerified = it.getBoolean("isVerified")
            )
        }
        return JapIdIdentity(
            chainId = obj.optInt("chainId", 137),
            address = obj.getString("address"),
            checksumAddress = obj.getString("checksumAddress"),
            did = obj.getString("did"),
            japHandle = obj.optString("japHandle").takeIf { it.isNotEmpty() },
            walletName = obj.optString("walletName").takeIf { it.isNotEmpty() },
            connectionMode = runCatching { WalletConnectionMode.valueOf(obj.getString("connectionMode")) }
                .getOrDefault(WalletConnectionMode.LOCAL_HD_KEY),
            proof = proof,
            connectedAtEpochSeconds = obj.optLong("connectedAtEpochSeconds")
        )
    }

    private fun encodeProfile(p: JapAccountProfile) = JSONObject().apply {
        put("id", p.id)
        put("category", p.category.name)
        p.address?.let { put("address", it) }
        p.did?.let { put("did", it) }
        p.japHandle?.let { put("japHandle", it) }
        put("verifiedOwner", p.verifiedOwner)
        put("createdAtEpochSeconds", p.createdAtEpochSeconds)
        put("updatedAtEpochSeconds", p.updatedAtEpochSeconds)
        put("individual", JSONObject().apply {
            put("fullName", p.individual.fullName)
            put("preferredRole", p.individual.preferredRole)
            put("jurisdiction", p.individual.jurisdiction)
            put("bio", p.individual.bio)
            put("privacyTier", p.individual.privacyTier)
            put("personalEmail", p.individual.personalEmail)
        })
        put("business", JSONObject().apply {
            put("organizationName", p.business.organizationName)
            put("legalEntityName", p.business.legalEntityName)
            put("registrationId", p.business.registrationId)
            put("industrySector", p.business.industrySector)
            put("jurisdiction", p.business.jurisdiction)
            put("websiteUrl", p.business.websiteUrl)
            put("supportEmail", p.business.supportEmail)
            put("authorizedSignersCount", p.business.authorizedSignersCount)
            put("complianceTier", p.business.complianceTier)
        })
    }

    private fun decodeProfile(o: JSONObject): JapAccountProfile {
        val ind = o.optJSONObject("individual")
        val biz = o.optJSONObject("business")
        return JapAccountProfile(
            id = o.getString("id"),
            category = runCatching { AccountCategory.valueOf(o.getString("category")) }
                .getOrDefault(AccountCategory.INDIVIDUAL),
            address = o.optString("address").takeIf { it.isNotEmpty() },
            did = o.optString("did").takeIf { it.isNotEmpty() },
            japHandle = o.optString("japHandle").takeIf { it.isNotEmpty() },
            verifiedOwner = o.optBoolean("verifiedOwner", false),
            createdAtEpochSeconds = o.optLong("createdAtEpochSeconds"),
            updatedAtEpochSeconds = o.optLong("updatedAtEpochSeconds"),
            individual = if (ind != null) IndividualProfileDetails(
                fullName = ind.optString("fullName"),
                preferredRole = ind.optString("preferredRole", "Sovereign Holder"),
                jurisdiction = ind.optString("jurisdiction"),
                bio = ind.optString("bio"),
                privacyTier = ind.optString("privacyTier", "selective_disclosure"),
                personalEmail = ind.optString("personalEmail")
            ) else IndividualProfileDetails(),
            business = if (biz != null) BusinessProfileDetails(
                organizationName = biz.optString("organizationName"),
                legalEntityName = biz.optString("legalEntityName"),
                registrationId = biz.optString("registrationId"),
                industrySector = biz.optString("industrySector"),
                jurisdiction = biz.optString("jurisdiction"),
                websiteUrl = biz.optString("websiteUrl"),
                supportEmail = biz.optString("supportEmail"),
                authorizedSignersCount = biz.optInt("authorizedSignersCount", 1),
                complianceTier = biz.optString("complianceTier", "kyb_verified_merchant")
            ) else BusinessProfileDetails()
        )
    }

    private fun encodeCredential(c: VerifiableCredentialDocument) = JSONObject().apply {
        put("id", c.id)
        put("type", JSONArray(c.type))
        put("issuer", JSONObject().apply {
            put("id", c.issuer.id)
            put("name", c.issuer.name)
            put("address", c.issuer.address)
        })
        put("issuanceDate", c.issuanceDate)
        c.expirationDate?.let { put("expirationDate", it) }
        put("issuedAtEpochSeconds", c.issuedAtEpochSeconds)
        c.expiresAtEpochSeconds?.let { put("expiresAtEpochSeconds", it) }
        put("credentialSubject", JSONObject().apply {
            put("id", c.credentialSubject.id)
            put("claims", JSONObject(c.credentialSubject.claims))
        })
        put("proof", JSONObject().apply {
            put("type", c.proof.type)
            put("created", c.proof.created)
            put("verificationMethod", c.proof.verificationMethod)
            put("proofPurpose", c.proof.proofPurpose)
            put("jwsOrSignature", c.proof.jwsOrSignature)
        })
    }

    private fun decodeCredential(o: JSONObject): VerifiableCredentialDocument {
        val typeArr = o.getJSONArray("type")
        val iss = o.getJSONObject("issuer")
        val sub = o.getJSONObject("credentialSubject")
        val claimsObj = sub.getJSONObject("claims")
        val claims = mutableMapOf<String, String>()
        claimsObj.keys().forEach { k -> claims[k] = claimsObj.optString(k) }
        val pr = o.getJSONObject("proof")
        return VerifiableCredentialDocument(
            id = o.getString("id"),
            type = (0 until typeArr.length()).map { typeArr.getString(it) },
            issuer = CredentialIssuer(iss.getString("id"), iss.getString("name"), iss.getString("address")),
            issuanceDate = o.getString("issuanceDate"),
            expirationDate = o.optString("expirationDate").takeIf { it.isNotEmpty() && it != "null" },
            issuedAtEpochSeconds = o.getLong("issuedAtEpochSeconds"),
            expiresAtEpochSeconds = if (o.has("expiresAtEpochSeconds") && !o.isNull("expiresAtEpochSeconds")) o.getLong("expiresAtEpochSeconds") else null,
            credentialSubject = CredentialSubject(sub.getString("id"), claims),
            proof = CredentialProof(
                type = pr.getString("type"),
                created = pr.getString("created"),
                verificationMethod = pr.getString("verificationMethod"),
                proofPurpose = pr.getString("proofPurpose"),
                jwsOrSignature = pr.getString("jwsOrSignature")
            )
        )
    }

    private fun encodeIssuer(i: TrustedIssuer) = JSONObject().apply {
        put("id", i.id); put("name", i.name); put("did", i.did); put("address", i.address); put("role", i.role); put("trusted", i.trusted)
    }

    private fun decodeIssuer(o: JSONObject) = TrustedIssuer(
        id = o.getString("id"), name = o.getString("name"), did = o.getString("did"),
        address = o.getString("address"), role = o.getString("role"), trusted = o.optBoolean("trusted", true)
    )

    private fun encodeSubscription(s: JapDomainSubscription) = JSONObject().apply {
        put("id", s.id); put("handle", s.handle); put("stem", s.stem); put("ownerAddress", s.ownerAddress)
        put("ownerDid", s.ownerDid); put("tierName", s.tierName); put("billingCycle", s.billingCycle.name)
        put("paymentMethod", s.paymentMethod.name); put("priceUsd", s.priceUsd); put("pricePol", s.pricePol)
        put("status", s.status.name); put("autoRenew", s.autoRenew); put("claimedAtEpochSeconds", s.claimedAtEpochSeconds)
        put("renewsAtEpochSeconds", s.renewsAtEpochSeconds); s.txHash?.let { put("txHash", it) }
        put("receiptSignature", s.receiptSignature); put("paymentVerificationStatus", s.paymentVerificationStatus)
        put("memorabilityFactors", JSONArray(s.memorabilityFactors)); put("freeMailEmail", s.freeMailEmail)
        put("freeMailIncluded", s.freeMailIncluded); s.freeMailKeyFingerprint?.let { put("freeMailKeyFingerprint", it) }
    }

    private fun decodeSubscription(o: JSONObject): JapDomainSubscription {
        val factorsArr = o.optJSONArray("memorabilityFactors") ?: JSONArray()
        return JapDomainSubscription(
            id = o.getString("id"),
            handle = o.getString("handle"),
            stem = o.getString("stem"),
            ownerAddress = o.getString("ownerAddress"),
            ownerDid = o.getString("ownerDid"),
            tierName = o.getString("tierName"),
            billingCycle = BillingCycle.valueOf(o.getString("billingCycle")),
            paymentMethod = SubscriptionPaymentMethod.valueOf(o.getString("paymentMethod")),
            priceUsd = o.getDouble("priceUsd"),
            pricePol = o.getDouble("pricePol"),
            status = SubscriptionStatus.valueOf(o.getString("status")),
            autoRenew = o.getBoolean("autoRenew"),
            claimedAtEpochSeconds = o.getLong("claimedAtEpochSeconds"),
            renewsAtEpochSeconds = o.getLong("renewsAtEpochSeconds"),
            txHash = o.optString("txHash").takeIf { it.isNotEmpty() },
            receiptSignature = o.getString("receiptSignature"),
            paymentVerificationStatus = o.optString("paymentVerificationStatus", "verified"),
            memorabilityFactors = (0 until factorsArr.length()).map { factorsArr.getString(it) },
            freeMailEmail = o.getString("freeMailEmail"),
            freeMailIncluded = o.optBoolean("freeMailIncluded", true),
            freeMailKeyFingerprint = o.optString("freeMailKeyFingerprint").takeIf { it.isNotEmpty() }
        )
    }

    private fun encodeTransfer(t: CryptoTransferRecord) = JSONObject().apply {
        put("id", t.id); put("direction", t.direction); put("fromAddress", t.fromAddress)
        t.fromHandle?.let { put("fromHandle", it) }; put("toAddress", t.toAddress)
        t.toHandle?.let { put("toHandle", it) }; put("asset", t.asset); put("amount", t.amount)
        t.memo?.let { put("memo", it) }; put("settlementMode", t.settlementMode)
        t.txHash?.let { put("txHash", it) }; put("signature", t.signature); put("createdAtEpochSeconds", t.createdAtEpochSeconds)
    }

    private fun decodeTransfer(o: JSONObject) = CryptoTransferRecord(
        id = o.getString("id"), direction = o.getString("direction"), fromAddress = o.getString("fromAddress"),
        fromHandle = o.optString("fromHandle").takeIf { it.isNotEmpty() },
        toAddress = o.getString("toAddress"),
        toHandle = o.optString("toHandle").takeIf { it.isNotEmpty() },
        asset = o.getString("asset"), amount = o.getString("amount"),
        memo = o.optString("memo").takeIf { it.isNotEmpty() },
        settlementMode = o.getString("settlementMode"),
        txHash = o.optString("txHash").takeIf { it.isNotEmpty() },
        signature = o.getString("signature"), createdAtEpochSeconds = o.getLong("createdAtEpochSeconds")
    )

    private fun encodeJwk(jwk: MailPublicKeyJwk) = JSONObject().apply {
        put("kty", jwk.kty); put("crv", jwk.crv); put("x", jwk.x); put("y", jwk.y); put("ext", jwk.ext)
    }

    private fun decodeJwk(o: JSONObject) = MailPublicKeyJwk(
        kty = o.optString("kty", "EC"), crv = o.optString("crv", "P-256"),
        x = o.getString("x"), y = o.getString("y"), ext = o.optBoolean("ext", true)
    )

    private fun encodeDirectoryEntry(e: MailDirectoryEntry) = JSONObject().apply {
        put("address", e.address); put("did", e.did); put("mailHandle", e.mailHandle)
        put("mailAlias", e.mailAlias); put("japEmail", e.japEmail); e.label?.let { put("label", it) }
        put("publicKeyJwk", encodeJwk(e.publicKeyJwk)); put("keyFingerprint", e.keyFingerprint)
        put("registeredAtEpochSeconds", e.registeredAtEpochSeconds); put("registrationSignature", e.registrationSignature)
    }

    private fun decodeDirectoryEntry(o: JSONObject) = MailDirectoryEntry(
        address = o.getString("address"), did = o.getString("did"), mailHandle = o.getString("mailHandle"),
        mailAlias = o.getString("mailAlias"), japEmail = o.getString("japEmail"),
        label = o.optString("label").takeIf { it.isNotEmpty() },
        publicKeyJwk = decodeJwk(o.getJSONObject("publicKeyJwk")), keyFingerprint = o.getString("keyFingerprint"),
        registeredAtEpochSeconds = o.getLong("registeredAtEpochSeconds"), registrationSignature = o.getString("registrationSignature")
    )

    private fun encodeKeyBox(b: WrappedAesKeyBox) = JSONObject().apply {
        put("ephemeralPublicKeyJwk", encodeJwk(b.ephemeralPublicKeyJwk))
        put("ivB64", b.ivB64); put("wrappedKeyB64", b.wrappedKeyB64)
    }

    private fun decodeKeyBox(o: JSONObject) = WrappedAesKeyBox(
        ephemeralPublicKeyJwk = decodeJwk(o.getJSONObject("ephemeralPublicKeyJwk")),
        ivB64 = o.getString("ivB64"), wrappedKeyB64 = o.getString("wrappedKeyB64")
    )

    private fun encodeMailEnvelope(m: EncryptedMailEnvelope) = JSONObject().apply {
        put("id", m.id); put("threadId", m.threadId); put("senderAddress", m.senderAddress)
        put("senderDid", m.senderDid); put("senderHandle", m.senderHandle)
        put("recipientAddress", m.recipientAddress); put("recipientDid", m.recipientDid)
        put("recipientHandle", m.recipientHandle); put("ciphertextB64", m.ciphertextB64)
        put("ivB64", m.ivB64); put("recipientKeyBox", encodeKeyBox(m.recipientKeyBox))
        put("senderKeyBox", encodeKeyBox(m.senderKeyBox)); put("ciphertextSha256", m.ciphertextSha256)
        put("senderSignature", m.senderSignature); put("readByRecipient", m.readByRecipient)
        put("deletedBySender", m.deletedBySender); put("deletedByRecipient", m.deletedByRecipient)
        put("createdAtEpochSeconds", m.createdAtEpochSeconds)
    }

    private fun decodeMailEnvelope(o: JSONObject) = EncryptedMailEnvelope(
        id = o.getString("id"), threadId = o.getString("threadId"), senderAddress = o.getString("senderAddress"),
        senderDid = o.getString("senderDid"), senderHandle = o.getString("senderHandle"),
        recipientAddress = o.getString("recipientAddress"), recipientDid = o.getString("recipientDid"),
        recipientHandle = o.getString("recipientHandle"), ciphertextB64 = o.getString("ciphertextB64"),
        ivB64 = o.getString("ivB64"), recipientKeyBox = decodeKeyBox(o.getJSONObject("recipientKeyBox")),
        senderKeyBox = decodeKeyBox(o.getJSONObject("senderKeyBox")), ciphertextSha256 = o.getString("ciphertextSha256"),
        senderSignature = o.getString("senderSignature"), readByRecipient = o.optBoolean("readByRecipient", false),
        deletedBySender = o.optBoolean("deletedBySender", false), deletedByRecipient = o.optBoolean("deletedByRecipient", false),
        createdAtEpochSeconds = o.getLong("createdAtEpochSeconds")
    )

    private fun encodeContact(c: SavedMailContact) = JSONObject().apply {
        put("address", c.address); put("did", c.did); put("mailHandle", c.mailHandle)
        put("japEmail", c.japEmail); put("displayName", c.displayName); put("keyFingerprint", c.keyFingerprint)
        put("category", c.category.name); put("addedAtEpochSeconds", c.addedAtEpochSeconds)
    }

    private fun decodeContact(o: JSONObject) = SavedMailContact(
        address = o.getString("address"), did = o.getString("did"), mailHandle = o.getString("mailHandle"),
        japEmail = o.getString("japEmail"), displayName = o.getString("displayName"),
        keyFingerprint = o.getString("keyFingerprint"),
        category = runCatching { ContactGroupCategory.valueOf(o.getString("category")) }.getOrDefault(ContactGroupCategory.PERSONAL),
        addedAtEpochSeconds = o.optLong("addedAtEpochSeconds")
    )

    private fun encodeTemplate(t: MailBodyTemplate) = JSONObject().apply {
        put("id", t.id); put("title", t.title); t.subject?.let { put("subject", it) }
        put("body", t.body); put("createdAtEpochSeconds", t.createdAtEpochSeconds); put("updatedAtEpochSeconds", t.updatedAtEpochSeconds)
    }

    private fun decodeTemplate(o: JSONObject) = MailBodyTemplate(
        id = o.getString("id"), title = o.getString("title"),
        subject = o.optString("subject").takeIf { it.isNotEmpty() },
        body = o.getString("body"), createdAtEpochSeconds = o.optLong("createdAtEpochSeconds"),
        updatedAtEpochSeconds = o.optLong("updatedAtEpochSeconds")
    )

    private fun encodeMailSignature(s: MailEmailSignatureConfig) = JSONObject().apply {
        put("id", s.id); put("address", s.address); put("japEmail", s.japEmail); put("mailHandle", s.mailHandle)
        put("displayName", s.displayName); put("roleOrTagline", s.roleOrTagline); put("bodyText", s.bodyText)
        put("includeDidFooter", s.includeDidFooter); put("includeFingerprintFooter", s.includeFingerprintFooter)
        put("autoAppendCompose", s.autoAppendCompose); put("autoAppendQuickReply", s.autoAppendQuickReply)
        s.walletSignature?.let { put("walletSignature", it) }; s.signatureDigestSha256?.let { put("signatureDigestSha256", it) }
        put("updatedAtEpochSeconds", s.updatedAtEpochSeconds)
    }

    private fun decodeMailSignature(o: JSONObject) = MailEmailSignatureConfig(
        id = o.getString("id"), address = o.getString("address"), japEmail = o.getString("japEmail"),
        mailHandle = o.getString("mailHandle"), displayName = o.optString("displayName"),
        roleOrTagline = o.optString("roleOrTagline"), bodyText = o.optString("bodyText"),
        includeDidFooter = o.optBoolean("includeDidFooter", true),
        includeFingerprintFooter = o.optBoolean("includeFingerprintFooter", true),
        autoAppendCompose = o.optBoolean("autoAppendCompose", true),
        autoAppendQuickReply = o.optBoolean("autoAppendQuickReply", true),
        walletSignature = o.optString("walletSignature").takeIf { it.isNotEmpty() },
        signatureDigestSha256 = o.optString("signatureDigestSha256").takeIf { it.isNotEmpty() },
        updatedAtEpochSeconds = o.optLong("updatedAtEpochSeconds")
    )

    private fun encodeMultisigVault(v: MultisigVaultConfig) = JSONObject().apply {
        put("accountAddress", v.accountAddress); put("safeAddress", v.safeAddress); put("chainId", v.chainId)
        put("vaultName", v.vaultName); put("threshold", v.threshold); put("nextNonce", v.nextNonce)
        put("updatedAtEpochSeconds", v.updatedAtEpochSeconds)
        put("owners", JSONArray().apply {
            v.owners.forEach { ow ->
                put(JSONObject().put("address", ow.address).put("label", ow.label).put("role", ow.role.name).put("addedAtEpochSeconds", ow.addedAtEpochSeconds))
            }
        })
        put("alertSettings", JSONObject().apply {
            put("enabled", v.alertSettings.enabled)
            put("largeTransferUsdThreshold", v.alertSettings.largeTransferUsdThreshold)
            put("largeTransferPolThreshold", v.alertSettings.largeTransferPolThreshold)
            put("alertOnNewRecipient", v.alertSettings.alertOnNewRecipient)
            put("alertOnOwnerOrThresholdChange", v.alertSettings.alertOnOwnerOrThresholdChange)
            put("alertOnUnlimitedApprovalOrCalldata", v.alertSettings.alertOnUnlimitedApprovalOrCalldata)
            put("alertOnRapidBurst", v.alertSettings.alertOnRapidBurst)
        })
        put("proposals", JSONArray().apply {
            v.proposals.forEach { p ->
                put(JSONObject().apply {
                    put("id", p.id); put("safeAddress", p.safeAddress); put("nonce", p.nonce)
                    put("safeTxHash", p.safeTxHash); put("kind", p.kind.name); put("title", p.title)
                    put("toAddress", p.toAddress); put("assetSymbol", p.assetSymbol); put("amountDisplay", p.amountDisplay)
                    put("estimatedUsdValue", p.estimatedUsdValue); put("dataHex", p.dataHex); put("operation", p.operation)
                    put("thresholdRequired", p.thresholdRequired); put("proposerAddress", p.proposerAddress)
                    put("status", p.status.name); put("highestRiskSeverity", p.highestRiskSeverity.name)
                    put("createdAtEpochSeconds", p.createdAtEpochSeconds)
                    p.executedAtEpochSeconds?.let { put("executedAtEpochSeconds", it) }
                    p.executionTxHash?.let { put("executionTxHash", it) }
                    put("rejections", JSONArray(p.rejections))
                    put("confirmations", JSONArray().apply {
                        p.confirmations.forEach { c ->
                            put(JSONObject().put("ownerAddress", c.ownerAddress).put("ownerLabel", c.ownerLabel)
                                .put("signature", c.signature).put("signedAtEpochSeconds", c.signedAtEpochSeconds))
                        }
                    })
                    put("smartAlerts", JSONArray().apply {
                        p.smartAlerts.forEach { a ->
                            put(JSONObject().put("id", a.id).put("ruleCode", a.ruleCode.name)
                                .put("severity", a.severity.name).put("title", a.title)
                                .put("description", a.description).put("recommendation", a.recommendation))
                        }
                    })
                })
            }
        })
        put("liveAlertsFeed", JSONArray().apply {
            v.liveAlertsFeed.forEach { al ->
                put(JSONObject().put("id", al.id).put("source", al.source).put("severity", al.severity.name)
                    .put("ruleCode", al.ruleCode.name).put("title", al.title).put("message", al.message)
                    .put("toAddress", al.toAddress).put("createdAtEpochSeconds", al.createdAtEpochSeconds)
                    .put("acknowledged", al.acknowledged).apply { al.txHash?.let { put("txHash", it) } })
            }
        })
    }

    private fun decodeMultisigVault(o: JSONObject): MultisigVaultConfig {
        val ownersArr = o.optJSONArray("owners") ?: JSONArray()
        val owners = (0 until ownersArr.length()).map { i ->
            val ow = ownersArr.getJSONObject(i)
            MultisigOwner(
                address = ow.getString("address"),
                label = ow.getString("label"),
                role = MultisigOwnerRole.valueOf(ow.getString("role")),
                addedAtEpochSeconds = ow.optLong("addedAtEpochSeconds")
            )
        }
        val asObj = o.optJSONObject("alertSettings")
        val settings = if (asObj != null) SmartTransactionAlertSettings(
            enabled = asObj.optBoolean("enabled", true),
            largeTransferUsdThreshold = asObj.optDouble("largeTransferUsdThreshold", 250.0),
            largeTransferPolThreshold = asObj.optDouble("largeTransferPolThreshold", 500.0),
            alertOnNewRecipient = asObj.optBoolean("alertOnNewRecipient", true),
            alertOnOwnerOrThresholdChange = asObj.optBoolean("alertOnOwnerOrThresholdChange", true),
            alertOnUnlimitedApprovalOrCalldata = asObj.optBoolean("alertOnUnlimitedApprovalOrCalldata", true),
            alertOnRapidBurst = asObj.optBoolean("alertOnRapidBurst", true)
        ) else SmartTransactionAlertSettings()

        val propArr = o.optJSONArray("proposals") ?: JSONArray()
        val proposals = (0 until propArr.length()).map { i ->
            val po = propArr.getJSONObject(i)
            val confArr = po.optJSONArray("confirmations") ?: JSONArray()
            val rejArr = po.optJSONArray("rejections") ?: JSONArray()
            val saArr = po.optJSONArray("smartAlerts") ?: JSONArray()
            MultisigTransactionProposal(
                id = po.getString("id"),
                safeAddress = po.getString("safeAddress"),
                nonce = po.getInt("nonce"),
                safeTxHash = po.getString("safeTxHash"),
                kind = MultisigTransactionKind.valueOf(po.getString("kind")),
                title = po.getString("title"),
                toAddress = po.getString("toAddress"),
                assetSymbol = po.getString("assetSymbol"),
                amountDisplay = po.getString("amountDisplay"),
                estimatedUsdValue = po.getDouble("estimatedUsdValue"),
                dataHex = po.getString("dataHex"),
                operation = po.optInt("operation", 0),
                thresholdRequired = po.getInt("thresholdRequired"),
                proposerAddress = po.getString("proposerAddress"),
                status = MultisigProposalStatus.valueOf(po.getString("status")),
                confirmations = (0 until confArr.length()).map { ci ->
                    val c = confArr.getJSONObject(ci)
                    MultisigConfirmation(c.getString("ownerAddress"), c.getString("ownerLabel"), c.getString("signature"), c.getLong("signedAtEpochSeconds"))
                },
                rejections = (0 until rejArr.length()).map { ri -> rejArr.getString(ri) },
                smartAlerts = (0 until saArr.length()).map { si ->
                    val a = saArr.getJSONObject(si)
                    SmartTransactionAlertItem(
                        a.getString("id"),
                        SmartTransactionAlertRule.valueOf(a.getString("ruleCode")),
                        SmartTransactionAlertSeverity.valueOf(a.getString("severity")),
                        a.getString("title"), a.getString("description"), a.getString("recommendation")
                    )
                },
                highestRiskSeverity = SmartTransactionAlertSeverity.valueOf(po.getString("highestRiskSeverity")),
                createdAtEpochSeconds = po.getLong("createdAtEpochSeconds"),
                executedAtEpochSeconds = if (po.has("executedAtEpochSeconds") && !po.isNull("executedAtEpochSeconds")) po.getLong("executedAtEpochSeconds") else null,
                executionTxHash = po.optString("executionTxHash").takeIf { it.isNotEmpty() }
            )
        }
        val feedArr = o.optJSONArray("liveAlertsFeed") ?: JSONArray()
        val feed = (0 until feedArr.length()).map { i ->
            val al = feedArr.getJSONObject(i)
            LiveSmartTransactionAlertRecord(
                id = al.getString("id"), source = al.getString("source"),
                severity = SmartTransactionAlertSeverity.valueOf(al.getString("severity")),
                ruleCode = SmartTransactionAlertRule.valueOf(al.getString("ruleCode")),
                title = al.getString("title"), message = al.getString("message"),
                toAddress = al.getString("toAddress"),
                txHash = al.optString("txHash").takeIf { it.isNotEmpty() },
                createdAtEpochSeconds = al.getLong("createdAtEpochSeconds"),
                acknowledged = al.optBoolean("acknowledged", false)
            )
        }

        return MultisigVaultConfig(
            accountAddress = o.getString("accountAddress"),
            safeAddress = o.getString("safeAddress"),
            chainId = o.optInt("chainId", 137),
            vaultName = o.optString("vaultName", "JAP ID Multi-Sig Safe"),
            owners = owners,
            threshold = o.getInt("threshold"),
            nextNonce = o.getInt("nextNonce"),
            alertSettings = settings,
            proposals = proposals,
            liveAlertsFeed = feed,
            updatedAtEpochSeconds = o.optLong("updatedAtEpochSeconds")
        )
    }

    private fun encodeSecurityState(s: AccountSecurityState) = JSONObject().apply {
        put("address", s.address); put("guardianThreshold", s.guardianThreshold); put("coolingOffSeconds", s.coolingOffSeconds)
        put("devices", JSONArray().apply {
            s.devices.forEach { d ->
                put(JSONObject().put("id", d.id).put("label", d.label).put("kind", d.kind.name)
                    .put("status", d.status).put("addedAtEpochSeconds", d.addedAtEpochSeconds)
                    .apply { d.revokedAtEpochSeconds?.let { put("revokedAtEpochSeconds", it) } })
            }
        })
        put("guardians", JSONArray().apply {
            s.guardians.forEach { g ->
                put(JSONObject().put("id", g.id).put("label", g.label).put("guardianAddressOrDid", g.guardianAddressOrDid)
                    .put("notifyChannel", g.notifyChannel).put("status", g.status).put("addedAtEpochSeconds", g.addedAtEpochSeconds))
            }
        })
        put("backupCodes", JSONObject().put("totalIssued", s.backupCodes.totalIssued)
            .put("remainingUnused", s.backupCodes.remainingUnused)
            .apply { s.backupCodes.lastIssuedAtEpochSeconds?.let { put("lastIssuedAtEpochSeconds", it) } })
        s.activeRecovery?.let { r ->
            put("activeRecovery", JSONObject().apply {
                put("id", r.id); put("address", r.address); put("newDeviceLabel", r.newDeviceLabel)
                r.replacementSignerAddress?.let { put("replacementSignerAddress", it) }
                put("status", r.status.name); r.provenFactor?.let { put("provenFactor", it) }
                put("thresholdRequired", r.thresholdRequired); put("coolingOffSeconds", r.coolingOffSeconds)
                put("initiatedAtEpochSeconds", r.initiatedAtEpochSeconds)
                r.coolingOffEndsAtEpochSeconds?.let { put("coolingOffEndsAtEpochSeconds", it) }
                r.closedAtEpochSeconds?.let { put("closedAtEpochSeconds", it) }
                r.cancelledByDeviceLabel?.let { put("cancelledByDeviceLabel", it) }
                put("approvals", JSONArray().apply {
                    r.approvals.forEach { a ->
                        put(JSONObject().put("guardianId", a.guardianId).put("guardianLabel", a.guardianLabel)
                            .put("approvedAtEpochSeconds", a.approvedAtEpochSeconds).put("attestationNote", a.attestationNote))
                    }
                })
            })
        }
        put("recentEvents", JSONArray().apply {
            s.recentEvents.forEach { e ->
                put(JSONObject().put("id", e.id).put("category", e.category).put("severity", e.severity)
                    .put("message", e.message).put("createdAtEpochSeconds", e.createdAtEpochSeconds))
            }
        })
    }

    private fun decodeSecurityState(o: JSONObject): AccountSecurityState {
        val devArr = o.optJSONArray("devices") ?: JSONArray()
        val guardArr = o.optJSONArray("guardians") ?: JSONArray()
        val bcObj = o.optJSONObject("backupCodes")
        val recObj = o.optJSONObject("activeRecovery")
        val evArr = o.optJSONArray("recentEvents") ?: JSONArray()
        return AccountSecurityState(
            address = o.getString("address"),
            guardianThreshold = o.optInt("guardianThreshold", 3),
            coolingOffSeconds = o.optLong("coolingOffSeconds", 48L * 3600L),
            devices = (0 until devArr.length()).map { i ->
                val d = devArr.getJSONObject(i)
                RegisteredSecurityDevice(
                    id = d.getString("id"), label = d.getString("label"),
                    kind = SecurityDeviceKind.valueOf(d.getString("kind")),
                    status = d.getString("status"), addedAtEpochSeconds = d.getLong("addedAtEpochSeconds"),
                    revokedAtEpochSeconds = if (d.has("revokedAtEpochSeconds") && !d.isNull("revokedAtEpochSeconds")) d.getLong("revokedAtEpochSeconds") else null
                )
            },
            guardians = (0 until guardArr.length()).map { i ->
                val g = guardArr.getJSONObject(i)
                GuardianMember(g.getString("id"), g.getString("label"), g.getString("guardianAddressOrDid"),
                    g.getString("notifyChannel"), g.getString("status"), g.getLong("addedAtEpochSeconds"))
            },
            backupCodes = if (bcObj != null) BackupCodeSummary(
                bcObj.optInt("totalIssued"), bcObj.optInt("remainingUnused"),
                if (bcObj.has("lastIssuedAtEpochSeconds") && !bcObj.isNull("lastIssuedAtEpochSeconds")) bcObj.getLong("lastIssuedAtEpochSeconds") else null
            ) else BackupCodeSummary(),
            activeRecovery = recObj?.let { r ->
                val appArr = r.optJSONArray("approvals") ?: JSONArray()
                RecoveryRequestRecord(
                    id = r.getString("id"), address = r.getString("address"), newDeviceLabel = r.getString("newDeviceLabel"),
                    replacementSignerAddress = r.optString("replacementSignerAddress").takeIf { it.isNotEmpty() },
                    status = RecoveryRequestStatus.valueOf(r.getString("status")),
                    provenFactor = r.optString("provenFactor").takeIf { it.isNotEmpty() },
                    thresholdRequired = r.getInt("thresholdRequired"), coolingOffSeconds = r.getLong("coolingOffSeconds"),
                    initiatedAtEpochSeconds = r.getLong("initiatedAtEpochSeconds"),
                    coolingOffEndsAtEpochSeconds = if (r.has("coolingOffEndsAtEpochSeconds") && !r.isNull("coolingOffEndsAtEpochSeconds")) r.getLong("coolingOffEndsAtEpochSeconds") else null,
                    closedAtEpochSeconds = if (r.has("closedAtEpochSeconds") && !r.isNull("closedAtEpochSeconds")) r.getLong("closedAtEpochSeconds") else null,
                    cancelledByDeviceLabel = r.optString("cancelledByDeviceLabel").takeIf { it.isNotEmpty() },
                    approvals = (0 until appArr.length()).map { ai ->
                        val a = appArr.getJSONObject(ai)
                        GuardianApprovalRecord(a.getString("guardianId"), a.getString("guardianLabel"), a.getLong("approvedAtEpochSeconds"), a.getString("attestationNote"))
                    }
                )
            },
            recentEvents = (0 until evArr.length()).map { i ->
                val e = evArr.getJSONObject(i)
                SecurityEventLogEntry(e.getString("id"), e.getString("category"), e.getString("severity"), e.getString("message"), e.getLong("createdAtEpochSeconds"))
            }
        )
    }

    private fun encodeActivity(a: JapActivityEvent) = JSONObject().apply {
        put("id", a.id); put("category", a.category.name); put("action", a.action)
        put("detail", a.detail); put("timestampEpochSeconds", a.timestampEpochSeconds)
    }

    private fun decodeActivity(o: JSONObject) = JapActivityEvent(
        id = o.getString("id"),
        category = runCatching { ActivityCategory.valueOf(o.getString("category")) }.getOrDefault(ActivityCategory.CREDENTIAL),
        action = o.getString("action"), detail = o.getString("detail"), timestampEpochSeconds = o.getLong("timestampEpochSeconds")
    )

    private fun encodeDeveloperApp(d: DeveloperApp) = JSONObject().apply {
        put("id", d.id); put("clientId", d.clientId); put("name", d.name)
        put("platform", d.platform.name); put("primaryDomain", d.primaryDomain)
        put("allowedOrigins", JSONArray(d.allowedOrigins)); put("scopes", JSONArray(d.scopes))
        put("keyPrefix", d.keyPrefix); put("status", d.status); put("isEcosystemCore", d.isEcosystemCore)
        d.ownerAddress?.let { put("ownerAddress", it) }; put("createdAtEpochSeconds", d.createdAtEpochSeconds)
        d.lastUsedAtEpochSeconds?.let { put("lastUsedAtEpochSeconds", it) }; put("requestCount", d.requestCount)
    }

    private fun decodeDeveloperApp(o: JSONObject): DeveloperApp {
        val originsArr = o.optJSONArray("allowedOrigins") ?: JSONArray()
        val scopesArr = o.optJSONArray("scopes") ?: JSONArray()
        return DeveloperApp(
            id = o.getString("id"), clientId = o.getString("clientId"), name = o.getString("name"),
            platform = runCatching { AppPlatform.valueOf(o.getString("platform")) }.getOrDefault(AppPlatform.WEBSITE),
            primaryDomain = o.getString("primaryDomain"),
            allowedOrigins = (0 until originsArr.length()).map { originsArr.getString(it) },
            scopes = (0 until scopesArr.length()).map { scopesArr.getString(it) },
            keyPrefix = o.getString("keyPrefix"), status = o.getString("status"),
            isEcosystemCore = o.optBoolean("isEcosystemCore", false),
            ownerAddress = o.optString("ownerAddress").takeIf { it.isNotEmpty() },
            createdAtEpochSeconds = o.getLong("createdAtEpochSeconds"),
            lastUsedAtEpochSeconds = if (o.has("lastUsedAtEpochSeconds") && !o.isNull("lastUsedAtEpochSeconds")) o.getLong("lastUsedAtEpochSeconds") else null,
            requestCount = o.optInt("requestCount", 0)
        )
    }
}
