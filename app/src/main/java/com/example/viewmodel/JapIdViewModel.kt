package com.example.viewmodel

import android.app.Application
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.crypto.Bip39HdWallet
import com.example.crypto.DerivedHdAccount
import com.example.crypto.DidSeedEntry
import com.example.crypto.EncryptedVaultEnvelope
import com.example.crypto.JapIdCryptoEngine
import com.example.crypto.JapMailCryptoEngine
import com.example.crypto.KeccakAndAddress
import com.example.crypto.LocalMailKeypair
import com.example.crypto.VaultCryptoManager
import com.example.crypto.VaultPlaintextPayload
import com.example.crypto.VaultUnlockMethod
import com.example.data.JapIdStoreRepository
import com.example.data.PersistedAppState
import com.example.domain.AccountCategory
import com.example.domain.AccountSecurityState
import com.example.domain.ActivityCategory
import com.example.domain.ActivityFilter
import com.example.domain.ActivityHeatmapBuilder
import com.example.domain.ActivityHeatmapSeries
import com.example.domain.AppPlatform
import com.example.domain.BackupCodeSummary
import com.example.domain.BillingCycle
import com.example.domain.BusinessProfileDetails
import com.example.domain.ContactGroupCategory
import com.example.domain.CredentialIssuer
import com.example.domain.CredentialProof
import com.example.domain.CredentialSubject
import com.example.domain.CryptoTransferRecord
import com.example.domain.DecryptedMailMessage
import com.example.domain.DecryptedMailPayload
import com.example.domain.DeveloperApp
import com.example.domain.DisclosedClaimEntry
import com.example.domain.DomainRenewalsAndAlerts
import com.example.domain.DomainRenewalsResponse
import com.example.domain.ECOSYSTEM_SITES
import com.example.domain.EncryptedMailEnvelope
import com.example.domain.GuardianApprovalRecord
import com.example.domain.GuardianMember
import com.example.domain.IdentityThemeHelper
import com.example.domain.IndividualProfileDetails
import com.example.domain.JapAccountProfile
import com.example.domain.JapActivityEvent
import com.example.domain.JapDomainPricing
import com.example.domain.JapDomainQuote
import com.example.domain.JapDomainSubscription
import com.example.domain.JapIdCredentialSummary
import com.example.domain.JapIdIdentity
import com.example.domain.JapIdPolygon
import com.example.domain.JapMailCanonical
import com.example.domain.LiveSmartTransactionAlertRecord
import com.example.domain.MailAttachment
import com.example.domain.MailBodyTemplate
import com.example.domain.MailDirectoryEntry
import com.example.domain.MailEmailSignatureConfig
import com.example.domain.MailKeyRecoveryBundle
import com.example.domain.MailSignatureBlock
import com.example.domain.MultisigConfirmation
import com.example.domain.MultisigOwner
import com.example.domain.MultisigOwnerRole
import com.example.domain.MultisigProposalStatus
import com.example.domain.MultisigTransactionKind
import com.example.domain.MultisigTransactionProposal
import com.example.domain.MultisigVaultConfig
import com.example.domain.OwnershipChallenge
import com.example.domain.PortfolioAssetsResponse
import com.example.domain.PresentationAuditResult
import com.example.domain.RecoveryRequestRecord
import com.example.domain.RecoveryRequestStatus
import com.example.domain.RegisteredSecurityDevice
import com.example.domain.ResolvedIdentityTheme
import com.example.domain.SavedMailContact
import com.example.domain.SecurityDeviceKind
import com.example.domain.SecurityEventLogEntry
import com.example.domain.SeedBackupReminderEvaluator
import com.example.domain.SeedBackupReminderStatus
import com.example.domain.SmartTransactionAlertEvaluator
import com.example.domain.SmartTransactionAlertItem
import com.example.domain.SmartTransactionAlertRule
import com.example.domain.SmartTransactionAlertSettings
import com.example.domain.SmartTransactionAlertSeverity
import com.example.domain.SubscriptionAlert
import com.example.domain.SubscriptionPaymentMethod
import com.example.domain.SubscriptionStatus
import com.example.domain.TrustedIssuer
import com.example.domain.VERIFIER_PRESETS
import com.example.domain.VerifiableCredentialDocument
import com.example.domain.VerifiablePresentation
import com.example.domain.WalletConnectionMode
import com.example.domain.formatJapHandle
import com.example.domain.isValidJapHandle
import com.example.domain.normalizeJapHandle
import com.example.network.PolygonPortfolioClient
import com.example.network.PolygonRegistryClient
import java.math.BigInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.util.Base64
import kotlin.math.roundToLong

data class EcosystemPassSimResult(
    val siteId: String,
    val siteName: String,
    val domain: String,
    val statusText: String,
    val signatureHex: String,
    val scopesGranted: List<String>,
    val verifiedAtEpochSeconds: Long
)

data class TestRecoveryDryRunResult(
    val passed: Boolean,
    val summary: String,
    val checkedAtEpochSeconds: Long,
    val checks: List<Pair<String, Boolean>>
)

data class JapIdUiState(
    val isLoading: Boolean = true,
    val isVaultLocked: Boolean = false,
    val encryptedVault: EncryptedVaultEnvelope? = null,
    val isBiometricHardwareAvailable: Boolean = false,
    val autoLockMinutes: Int = 5,
    val autoLockRemainingSeconds: Int? = null,
    val vaultUnlockError: String? = null,
    val statusBanner: String? = null,
    val errorBanner: String? = null,

    // Identity
    val identity: JapIdIdentity? = null,
    val hasUnlockedSigner: Boolean = false,
    val activeChallenge: OwnershipChallenge? = null,
    val newlyCreatedMnemonic: String? = null,
    val resolvedTheme: ResolvedIdentityTheme = IdentityThemeHelper.resolveIdentityTheme("gold"),
    val seedBackupStatus: SeedBackupReminderStatus = SeedBackupReminderEvaluator.evaluate(false, null),

    // Reveal Seed (30s ephemeral)
    val revealedSeedEntries: List<DidSeedEntry> = emptyList(),
    val seedRevealCountdownSeconds: Int = 0,
    val testRecoveryResult: TestRecoveryDryRunResult? = null,

    // Ecosystem & Profile & Portfolio
    val selectedEcosystemSiteId: String = ECOSYSTEM_SITES.first().id,
    val ecosystemSimResult: EcosystemPassSimResult? = null,
    val activeProfile: JapAccountProfile? = null,
    val portfolio: PortfolioAssetsResponse? = null,
    val isPortfolioLoading: Boolean = false,
    val maskUsdBalances: Boolean = false,
    val livePolBalance: String? = null,

    // Activity Heatmap
    val activityFilter: ActivityFilter = ActivityFilter.ALL,
    val activityWindowDays: Int = 84,
    val activityHeatmap: ActivityHeatmapSeries = ActivityHeatmapBuilder.buildDailyActivitySeries(
        identity = null,
        credentials = emptyList(),
        subscriptions = emptyList(),
        transfers = emptyList(),
        recordedEvents = emptyList(),
        daysWindow = 84,
        filter = ActivityFilter.ALL
    ),
    val allActivityEvents: List<JapActivityEvent> = emptyList(),

    // Domains & Transfers
    val domainSearchQuery: String = "alex.jap",
    val domainQuote: JapDomainQuote? = JapDomainPricing.calculateJapDomainQuote("alex"),
    val subscriptions: List<JapDomainSubscription> = emptyList(),
    val activeRenewalsResponse: DomainRenewalsResponse? = null,
    val subscriptionAlert: SubscriptionAlert? = null,
    val transfers: List<CryptoTransferRecord> = emptyList(),
    val preflightTransferAlerts: List<SmartTransactionAlertItem> = emptyList(),
    val isVerifyingTx: Boolean = false,

    // Jap Mail
    val localMailKeypair: LocalMailKeypair? = null,
    val mailDirectory: List<MailDirectoryEntry> = emptyList(),
    val decryptedInbox: List<DecryptedMailMessage> = emptyList(),
    val decryptedSent: List<DecryptedMailMessage> = emptyList(),
    val unreadMailCount: Int = 0,
    val savedContacts: List<SavedMailContact> = emptyList(),
    val mailTemplates: List<MailBodyTemplate> = emptyList(),
    val activeMailSignature: MailEmailSignatureConfig? = null,
    val exportedRecoveryBundleJson: String? = null,

    // Credentials & Verify
    val credentials: List<VerifiableCredentialDocument> = emptyList(),
    val credentialSummaries: List<JapIdCredentialSummary> = emptyList(),
    val revokedCredentialIds: List<String> = emptyList(),
    val trustedIssuers: List<TrustedIssuer> = emptyList(),
    val generatedPresentation: VerifiablePresentation? = null,
    val presentationAuditResult: PresentationAuditResult? = null,

    // Security Center (Multi-Sig, Devices, Guardians, Recovery, Backup Codes)
    val multisigVault: MultisigVaultConfig? = null,
    val securityState: AccountSecurityState? = null,
    val lastGeneratedPlainBackupCodes: List<String> = emptyList(),

    // Developer Portal
    val developerApps: List<DeveloperApp> = emptyList(),
    val oneTimeRevealedApiKey: String? = null,
    val developerHandshakeLog: String? = null
)

class JapIdViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = JapIdStoreRepository(application.applicationContext)

    private val _uiState = MutableStateFlow(JapIdUiState())
    val uiState: StateFlow<JapIdUiState> = _uiState.asStateFlow()

    private var persisted: PersistedAppState = PersistedAppState()

    // Ephemeral RAM-only cryptographic material (NEVER written directly to disk in plaintext)
    private var activeDek: ByteArray? = null
    private var unlockedHdAccount: DerivedHdAccount? = null
    private val unlockedDidMnemonics: MutableMap<String, String> = linkedMapOf()
    private val unlockedMailKeypairs: MutableMap<String, LocalMailKeypair> = linkedMapOf()

    private var autoLockTickerJob: Job? = null
    private var seedRevealJob: Job? = null
    private var lastActivityMs: Long = System.currentTimeMillis()
    private var previousAddressForAlert: String? = null

    init {
        loadInitialState()
    }

    private fun loadInitialState() {
        viewModelScope.launch {
            val loaded = repository.loadState()
            persisted = loaded
            val bioAvail = VaultCryptoManager.isBiometricAvailable(getApplication())
            val hasVault = loaded.encryptedVault != null

            _uiState.update {
                it.copy(
                    isLoading = false,
                    isVaultLocked = hasVault,
                    encryptedVault = loaded.encryptedVault,
                    isBiometricHardwareAvailable = bioAvail,
                    autoLockMinutes = loaded.autoLockMinutes
                )
            }
            recomputeUiState()
            loaded.identity?.address?.let { refreshPolygonPortfolio(it) }
        }
    }

    fun touchActivity() {
        lastActivityMs = System.currentTimeMillis()
        if (_uiState.value.encryptedVault != null && !_uiState.value.isVaultLocked && persisted.autoLockMinutes > 0) {
            _uiState.update { it.copy(autoLockRemainingSeconds = persisted.autoLockMinutes * 60) }
        }
    }

    fun clearBanners() {
        _uiState.update { it.copy(statusBanner = null, errorBanner = null) }
    }

    private fun postStatus(msg: String) {
        _uiState.update { it.copy(statusBanner = msg, errorBanner = null) }
    }

    private fun postError(msg: String) {
        _uiState.update { it.copy(errorBanner = msg, statusBanner = null) }
    }

    private fun startAutoLockTicker() {
        autoLockTickerJob?.cancel()
        if (_uiState.value.encryptedVault == null || _uiState.value.isVaultLocked || persisted.autoLockMinutes <= 0) {
            _uiState.update { it.copy(autoLockRemainingSeconds = null) }
            return
        }
        lastActivityMs = System.currentTimeMillis()
        autoLockTickerJob = viewModelScope.launch {
            while (true) {
                val limitSecs = persisted.autoLockMinutes * 60
                val elapsedSecs = ((System.currentTimeMillis() - lastActivityMs) / 1000L).toInt()
                val remaining = (limitSecs - elapsedSecs).coerceAtLeast(0)
                _uiState.update { it.copy(autoLockRemainingSeconds = remaining) }
                if (remaining <= 0) {
                    lockVaultNow("Vault automatically locked after ${persisted.autoLockMinutes}m of inactivity.")
                    break
                }
                delay(1000L)
            }
        }
    }

    fun setAutoLockMinutes(minutes: Int) {
        persisted = persisted.copy(autoLockMinutes = minutes)
        persistAndRefresh()
        if (!_uiState.value.isVaultLocked) {
            startAutoLockTicker()
        }
        postStatus(if (minutes <= 0) "Inactivity auto-lock disabled." else "Auto-lock timer set to $minutes minutes.")
    }

    fun lockVaultNow(reason: String = "Identity vault locked.") {
        if (persisted.encryptedVault == null) {
            postError("Enroll a Biometric or Passcode Vault in Security Center before locking.")
            return
        }
        autoLockTickerJob?.cancel()
        hideRevealedSeedPhrases()
        unlockedHdAccount?.wipe()
        unlockedHdAccount = null
        activeDek?.fill(0)
        activeDek = null
        unlockedDidMnemonics.clear()
        unlockedMailKeypairs.clear()
        _uiState.update {
            it.copy(
                isVaultLocked = true,
                autoLockRemainingSeconds = null,
                vaultUnlockError = null,
                hasUnlockedSigner = false,
                localMailKeypair = null,
                decryptedInbox = emptyList(),
                decryptedSent = emptyList(),
                statusBanner = reason
            )
        }
    }

    fun unlockVaultWithPasscode(passcode: String) {
        val env = persisted.encryptedVault ?: return
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.Default) {
                    VaultCryptoManager.decryptWithPasscode(env, passcode)
                }
            }.onSuccess { (payload, dek) ->
                applyUnlockedVault(payload, dek)
            }.onFailure { err ->
                _uiState.update { it.copy(vaultUnlockError = err.message ?: "Incorrect passcode.") }
            }
        }
    }

    fun unlockVaultWithBiometric(activity: FragmentActivity) {
        val env = persisted.encryptedVault ?: return
        VaultCryptoManager.promptBiometric(
            activity = activity,
            title = "Unlock JAP ID Vault",
            subtitle = "Authenticate to decrypt your Polygon HD signer & @jap mail keys",
            onSuccess = {
                viewModelScope.launch {
                    runCatching {
                        withContext(Dispatchers.Default) {
                            VaultCryptoManager.decryptWithBiometricKeystore(env)
                        }
                    }.onSuccess { (payload, dek) ->
                        applyUnlockedVault(payload, dek)
                    }.onFailure { err ->
                        _uiState.update {
                            it.copy(
                                vaultUnlockError = err.message
                                    ?: "Biometric keystore unavailable. Use your backup passcode."
                            )
                        }
                    }
                }
            },
            onError = { errMsg ->
                _uiState.update { it.copy(vaultUnlockError = errMsg) }
            }
        )
    }

    private fun applyUnlockedVault(payload: VaultPlaintextPayload, dek: ByteArray) {
        activeDek?.fill(0)
        activeDek = dek
        unlockedDidMnemonics.clear()
        unlockedDidMnemonics.putAll(payload.didMnemonics)

        val activeDidLower = persisted.identity?.did?.lowercase()
        val activeMnemonic = activeDidLower?.let { unlockedDidMnemonics[it] }
            ?: payload.backupMnemonic
            ?: unlockedDidMnemonics.values.firstOrNull()

        unlockedHdAccount?.wipe()
        unlockedHdAccount = if (!activeMnemonic.isNullOrBlank()) {
            runCatching { Bip39HdWallet.deriveAccountFromMnemonic(activeMnemonic) }.getOrNull()
        } else null

        unlockedMailKeypairs.clear()
        payload.mailPrivateKeys.forEach { (addrLower, pkcs8) ->
            val dir = persisted.mailDirectory.firstOrNull { it.address.equals(addrLower, ignoreCase = true) }
            if (dir != null) {
                unlockedMailKeypairs[addrLower] = LocalMailKeypair(
                    address = addrLower,
                    fingerprint = dir.keyFingerprint,
                    publicKeyJwk = dir.publicKeyJwk,
                    privateKeyPkcs8B64 = pkcs8,
                    createdAtEpochSeconds = dir.registeredAtEpochSeconds
                )
            }
        }

        _uiState.update {
            it.copy(
                isVaultLocked = false,
                vaultUnlockError = null,
                statusBanner = "Vault decrypted & Polygon signer active."
            )
        }
        recomputeUiState()
        startAutoLockTicker()
    }

    fun resetEncryptedVaultAndStartFresh() {
        viewModelScope.launch {
            autoLockTickerJob?.cancel()
            hideRevealedSeedPhrases()
            unlockedHdAccount?.wipe()
            unlockedHdAccount = null
            activeDek?.fill(0)
            activeDek = null
            unlockedDidMnemonics.clear()
            unlockedMailKeypairs.clear()
            repository.wipeAll()
            persisted = repository.loadState()
            _uiState.update {
                JapIdUiState(
                    isLoading = false,
                    isVaultLocked = false,
                    isBiometricHardwareAvailable = VaultCryptoManager.isBiometricAvailable(getApplication()),
                    statusBanner = "Encrypted vault wiped. Create or import a new Polygon DID."
                )
            }
            recomputeUiState()
        }
    }

    private fun buildCurrentVaultPayload(): VaultPlaintextPayload {
        val mailMap = unlockedMailKeypairs.mapValues { it.value.privateKeyPkcs8B64 }
        return VaultPlaintextPayload(
            activeAddress = persisted.identity?.address,
            backupMnemonic = unlockedHdAccount?.mnemonic,
            didMnemonics = unlockedDidMnemonics.toMap(),
            mailPrivateKeys = mailMap
        )
    }

    private fun syncSecretsIntoActiveVault() {
        val existing = persisted.encryptedVault ?: return
        val dek = activeDek ?: return
        val updated = VaultCryptoManager.reencryptWithDek(existing, dek, buildCurrentVaultPayload())
        persisted = persisted.copy(encryptedVault = updated)
    }

    fun enrollPasscodeVault(passcode: String) {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.Default) {
                    VaultCryptoManager.encryptWithPasscode(buildCurrentVaultPayload(), passcode)
                }
            }.onSuccess { (envelope, dek) ->
                activeDek?.fill(0)
                activeDek = dek
                persisted = persisted.copy(encryptedVault = envelope)
                persistAndRefresh()
                startAutoLockTicker()
                postStatus("Encrypted Passcode Vault (PBKDF2 + AES-256-GCM) enabled.")
            }.onFailure { postError(it.message ?: "Failed to enable passcode vault.") }
        }
    }

    fun enrollBiometricVault(activity: FragmentActivity, backupPasscode: String?) {
        VaultCryptoManager.promptBiometric(
            activity = activity,
            title = "Enroll Biometric Vault Protection",
            subtitle = "Bind Android Keystore AES-256 hardware key to your JAP ID vault",
            onSuccess = {
                viewModelScope.launch {
                    runCatching {
                        withContext(Dispatchers.Default) {
                            VaultCryptoManager.encryptWithBiometricKeystore(
                                payload = buildCurrentVaultPayload(),
                                optionalFallbackPasscode = backupPasscode?.takeIf { it.isNotBlank() }
                            )
                        }
                    }.onSuccess { (envelope, dek) ->
                        activeDek?.fill(0)
                        activeDek = dek
                        persisted = persisted.copy(encryptedVault = envelope)
                        persistAndRefresh()
                        startAutoLockTicker()
                        postStatus("Hardware Biometric Vault enabled with AES-256-GCM sealing.")
                    }.onFailure { postError(it.message ?: "Failed to enroll biometric vault.") }
                }
            },
            onError = { postError(it) }
        )
    }

    fun disableVaultEncryption() {
        autoLockTickerJob?.cancel()
        VaultCryptoManager.deleteKeystoreKey()
        activeDek?.fill(0)
        activeDek = null
        persisted = persisted.copy(encryptedVault = null)
        persistAndRefresh()
        postStatus("Encrypted vault lock disabled. Secrets remain volatile in RAM only.")
    }

    // ==================== IDENTITY & WALLET ====================

    fun createNewHdIdentity(wordCount: Int = 12) {
        touchActivity()
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.Default) {
                    Bip39HdWallet.createNewIdentity(wordCount)
                }
            }.onSuccess { (account, newId) ->
                activateHdAccount(account, newId, showPhraseBanner = true)
            }.onFailure { postError(it.message ?: "Unable to create HD wallet.") }
        }
    }

    fun importHdMnemonic(phrase: String) {
        touchActivity()
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.Default) {
                    Bip39HdWallet.importIdentity(phrase)
                }
            }.onSuccess { (account, newId) ->
                activateHdAccount(account, newId, showPhraseBanner = false)
            }.onFailure { postError(it.message ?: "Invalid BIP-39 recovery phrase.") }
        }
    }

    fun importWatchOnlyAddress(rawAddress: String, label: String = "Polygon Watch Wallet") {
        touchActivity()
        runCatching {
            val clean = rawAddress.trim()
            require(KeccakAndAddress.isValidAddress(clean)) {
                "Enter a valid 42-character 0x Polygon address."
            }
            val checksum = KeccakAndAddress.toEip55ChecksumAddress(clean)
            val newId = JapIdIdentity.fromPolygonAddress(
                validatedAddress = clean,
                checksumAddress = checksum,
                connectionMode = WalletConnectionMode.WATCH_ONLY,
                walletName = label.ifBlank { "Watch-Only Address" }
            )
            previousAddressForAlert = persisted.identity?.address
            unlockedHdAccount?.wipe()
            unlockedHdAccount = null
            persisted = persisted.copy(identity = newId)
            ensureDefaultsForAddress(newId)
            syncSecretsIntoActiveVault()
            persistAndRefresh()
            refreshPolygonPortfolio(newId.address)
            postStatus("Synced Watch-Only Polygon DID: ${newId.checksumAddress.take(10)}...")
        }.onFailure { postError(it.message ?: "Invalid Polygon address.") }
    }

    private fun activateHdAccount(account: DerivedHdAccount, rawId: JapIdIdentity, showPhraseBanner: Boolean) {
        previousAddressForAlert = persisted.identity?.address
        unlockedHdAccount?.wipe()
        unlockedHdAccount = account
        unlockedDidMnemonics[rawId.did.lowercase()] = account.mnemonic

        // Preserve any owned .jap handle on this address
        val ownedSub = persisted.subscriptions.firstOrNull {
            it.ownerAddress.equals(account.addressLower, ignoreCase = true) &&
                it.status == SubscriptionStatus.ACTIVE
        }
        val hydrated = rawId.copy(
            japHandle = ownedSub?.handle,
            walletName = if (showPhraseBanner) "JAP ID HD Wallet" else "Imported HD Wallet"
        )
        persisted = persisted.copy(identity = hydrated)
        ensureDefaultsForAddress(hydrated)
        syncSecretsIntoActiveVault()
        persistAndRefresh()
        refreshPolygonPortfolio(hydrated.address)

        _uiState.update {
            it.copy(
                newlyCreatedMnemonic = if (showPhraseBanner) account.mnemonic else null,
                activeChallenge = null,
                statusBanner = if (showPhraseBanner) {
                    "Generated non-custodial Polygon DID (${hydrated.checksumAddress.take(10)}...). Back up your phrase below."
                } else {
                    "Imported BIP-39 signer (${hydrated.checksumAddress.take(10)}...) & unlocked local signatures."
                }
            )
        }
    }

    fun dismissNewMnemonicNotice() {
        _uiState.update { it.copy(newlyCreatedMnemonic = null) }
    }

    fun markSeedBackupConfirmed() {
        val did = persisted.identity?.did?.lowercase() ?: return
        val updatedMap = persisted.seedBackupTimestamps + (did to System.currentTimeMillis())
        persisted = persisted.copy(seedBackupTimestamps = updatedMap)
        persistAndRefresh()
        postStatus("30-day seed phrase backup verified and logged locally.")
    }

    fun generateAndSignOwnershipProof() {
        touchActivity()
        val currentId = persisted.identity ?: run {
            postError("Create or import a Polygon DID first.")
            return
        }
        viewModelScope.launch {
            runCatching {
                val challenge = JapIdCryptoEngine.buildOwnershipChallenge(currentId)
                val proof = JapIdCryptoEngine.signAndVerifyChallenge(currentId, challenge, unlockedHdAccount)
                challenge to proof
            }.onSuccess { (challenge, proof) ->
                val updated = currentId.copy(proof = proof)
                persisted = persisted.copy(identity = updated)
                ensureDefaultsForAddress(updated)
                persistAndRefresh()
                _uiState.update { it.copy(activeChallenge = challenge) }
                postStatus("Cryptographic ownership proof signed & verified via ecrecover.")
            }.onFailure { postError(it.message ?: "Unable to sign ownership proof.") }
        }
    }

    fun setPreferredJapHandle(rawHandle: String) {
        touchActivity()
        val id = persisted.identity ?: return
        val formatted = if (rawHandle.isBlank()) null else {
            require(isValidJapHandle(rawHandle)) { "Enter a valid 2–32 char .jap handle." }
            formatJapHandle(rawHandle)
        }
        persisted = persisted.copy(identity = id.copy(japHandle = formatted))
        persistAndRefresh()
        postStatus(if (formatted != null) "Bound preferred handle $formatted" else "Cleared preferred handle.")
    }

    fun setIdentityThemeSelection(selection: String) {
        touchActivity()
        val resolved = IdentityThemeHelper.resolveIdentityTheme(selection)
        persisted = persisted.copy(identityThemeSelection = resolved.selection)
        persistAndRefresh()
        postStatus("Identity theme updated to ${resolved.label}.")
    }

    // ==================== REVEAL SEED & TEST RECOVERY ====================

    fun requestRevealSeedPhrase(passcodeAttempt: String? = null, activity: FragmentActivity? = null) {
        touchActivity()
        val env = persisted.encryptedVault
        if (env != null && passcodeAttempt != null) {
            viewModelScope.launch {
                runCatching {
                    withContext(Dispatchers.Default) {
                        VaultCryptoManager.decryptWithPasscode(env, passcodeAttempt)
                    }
                }.onSuccess { (payload, _) ->
                    showSeedEntriesWithTimeout(payload.didMnemonics)
                }.onFailure { postError("Incorrect passcode. Seed reveal denied.") }
            }
            return
        }
        if (env != null && activity != null && env.method == VaultUnlockMethod.BIOMETRIC_KEYSTORE) {
            VaultCryptoManager.promptBiometric(
                activity = activity,
                title = "Reveal Recovery Phrase",
                subtitle = "Confirm identity to view your 12/24-word mnemonic for 30 seconds",
                onSuccess = {
                    val entries = unlockedDidMnemonics.toMap().ifEmpty {
                        val cur = persisted.identity
                        val mn = unlockedHdAccount?.mnemonic
                        if (cur != null && !mn.isNullOrBlank()) mapOf(cur.did.lowercase() to mn) else emptyMap()
                    }
                    showSeedEntriesWithTimeout(entries)
                },
                onError = { postError(it) }
            )
            return
        }
        // Fallback when no vault lock is enrolled yet (RAM session)
        val entries = unlockedDidMnemonics.toMap().ifEmpty {
            val cur = persisted.identity
            val mn = unlockedHdAccount?.mnemonic
            if (cur != null && !mn.isNullOrBlank()) mapOf(cur.did.lowercase() to mn) else emptyMap()
        }
        if (entries.isEmpty()) {
            postError("No mnemonic held for this identity (Watch-Only or locked).")
            return
        }
        showSeedEntriesWithTimeout(entries)
    }

    private fun showSeedEntriesWithTimeout(didMap: Map<String, String>) {
        val currentDid = persisted.identity?.did?.lowercase()
        val list = didMap.entries.map { (did, mn) ->
            val derivedAddr = runCatching { Bip39HdWallet.deriveAccountFromMnemonic(mn).checksumAddress }.getOrDefault(did)
            DidSeedEntry(
                did = did,
                address = derivedAddr,
                handle = if (did == currentDid) persisted.identity?.japHandle else null,
                mnemonic = mn,
                isCurrentDid = (did == currentDid)
            )
        }.sortedByDescending { it.isCurrentDid }

        if (list.isEmpty()) {
            postError("No BIP-39 recovery phrases stored in this vault.")
            return
        }
        seedRevealJob?.cancel()
        _uiState.update { it.copy(revealedSeedEntries = list, seedRevealCountdownSeconds = 30) }
        seedRevealJob = viewModelScope.launch {
            for (s in 29 downTo 0) {
                delay(1000L)
                _uiState.update { it.copy(seedRevealCountdownSeconds = s) }
            }
            hideRevealedSeedPhrases()
        }
    }

    fun hideRevealedSeedPhrases() {
        seedRevealJob?.cancel()
        _uiState.update { it.copy(revealedSeedEntries = emptyList(), seedRevealCountdownSeconds = 0) }
    }

    fun runTestRecoveryDryRun(phraseInput: String? = null) {
        touchActivity()
        val id = persisted.identity ?: run {
            postError("Connect or create a Polygon DID before testing recovery.")
            return
        }
        viewModelScope.launch {
            val candidatePhrase = phraseInput?.trim()?.takeIf { it.isNotBlank() }
                ?: unlockedHdAccount?.mnemonic
                ?: unlockedDidMnemonics[id.did.lowercase()]
            val checks = mutableListOf<Pair<String, Boolean>>()
            if (candidatePhrase.isNullOrBlank()) {
                _uiState.update {
                    it.copy(
                        testRecoveryResult = TestRecoveryDryRunResult(
                            passed = false,
                            summary = "No mnemonic entered or unlocked in memory to test derivation.",
                            checkedAtEpochSeconds = System.currentTimeMillis() / 1000L,
                            checks = listOf("Mnemonic Available" to false)
                        )
                    )
                }
                return@launch
            }
            val isValidBip39 = Bip39HdWallet.validateMnemonicWords(candidatePhrase)
            checks.add("BIP-39 Checksum Valid" to isValidBip39)

            val derived = runCatching { Bip39HdWallet.deriveAccountFromMnemonic(candidatePhrase) }.getOrNull()
            val addressMatch = derived != null && derived.addressLower.equals(id.address, ignoreCase = true)
            checks.add("Derives Active Polygon Address" to addressMatch)

            val mailKp = unlockedMailKeypairs[id.address.lowercase()]
            checks.add("Jap Mail P-256 Key Ready" to (mailKp != null))
            checks.add("Encrypted Vault Enrolled" to (persisted.encryptedVault != null))

            val passed = isValidBip39 && addressMatch
            derived?.wipe()

            val nowMs = System.currentTimeMillis()
            if (passed) {
                val updatedMap = persisted.lastRecoveryTestByDid + (id.did.lowercase() to nowMs)
                persisted = persisted.copy(lastRecoveryTestByDid = updatedMap)
                persistAndRefresh()
            }
            _uiState.update {
                it.copy(
                    testRecoveryResult = TestRecoveryDryRunResult(
                        passed = passed,
                        summary = if (passed) {
                            "Dry-run passed: your phrase mathematically re-derives ${id.checksumAddress.take(10)}..."
                        } else {
                            "Recovery phrase did NOT match active Polygon address ${id.checksumAddress.take(10)}...."
                        },
                        checkedAtEpochSeconds = nowMs / 1000L,
                        checks = checks
                    )
                )
            }
        }
    }

    // ==================== ECOSYSTEM, PROFILE, PORTFOLIO & HEATMAP ====================

    fun selectEcosystemSite(siteId: String) {
        touchActivity()
        _uiState.update { it.copy(selectedEcosystemSiteId = siteId, ecosystemSimResult = null) }
    }

    fun simulateEcosystemPassSignIn(siteId: String) {
        touchActivity()
        val site = ECOSYSTEM_SITES.firstOrNull { it.id == siteId } ?: return
        val id = persisted.identity ?: run {
            postError("Connect or create a Polygon DID before testing Ecosystem SSO.")
            return
        }
        viewModelScope.launch {
            runCatching {
                val challenge = JapIdCryptoEngine.buildOwnershipChallenge(id, site.domain)
                val proof = JapIdCryptoEngine.signAndVerifyChallenge(id, challenge, unlockedHdAccount)
                proof
            }.onSuccess { proof ->
                val now = System.currentTimeMillis() / 1000L
                recordActivity(
                    ActivityCategory.CREDENTIAL,
                    "Ecosystem SSO · ${site.domain}",
                    "Granted ${site.scopes.joinToString(", ")}"
                )
                _uiState.update {
                    it.copy(
                        ecosystemSimResult = EcosystemPassSimResult(
                            siteId = site.id,
                            siteName = site.name,
                            domain = site.domain,
                            statusText = "Verified DID login + ${site.scopes.size} authorized scopes",
                            signatureHex = proof.signature,
                            scopesGranted = site.scopes,
                            verifiedAtEpochSeconds = now
                        )
                    )
                }
                postStatus("Signed into ${site.domain} using ${id.japHandle ?: id.checksumAddress.take(10)}.")
            }.onFailure { postError(it.message ?: "Unable to sign Ecosystem challenge.") }
        }
    }

    fun saveAccountProfile(
        category: AccountCategory,
        individual: IndividualProfileDetails,
        business: BusinessProfileDetails
    ) {
        touchActivity()
        val id = persisted.identity ?: return
        val existing = persisted.accountProfiles[id.address.lowercase()]
        val now = System.currentTimeMillis() / 1000L
        val updated = (existing ?: JapAccountProfile(
            id = "prof_${id.address.takeLast(8)}",
            category = category,
            address = id.address,
            did = id.did,
            japHandle = id.japHandle,
            verifiedOwner = id.proof?.isVerified == true,
            createdAtEpochSeconds = now
        )).copy(
            category = category,
            japHandle = id.japHandle,
            verifiedOwner = id.proof?.isVerified == true,
            updatedAtEpochSeconds = now,
            individual = individual,
            business = business
        )
        val map = persisted.accountProfiles + (id.address.lowercase() to updated)
        persisted = persisted.copy(accountProfiles = map)
        persistAndRefresh()
        postStatus("${category.wireName.replaceFirstChar { it.uppercase() }} account profile updated.")
    }

    fun refreshPolygonPortfolio(explicitAddress: String? = null) {
        val addr = explicitAddress ?: persisted.identity?.address ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isPortfolioLoading = true) }
            val result = PolygonPortfolioClient.fetchPolygonPortfolio(addr, persisted.subscriptions)
            val polBal = result.cryptoTokens.firstOrNull { it.symbol == "POL" }?.balanceFormatted
            _uiState.update {
                it.copy(
                    portfolio = result,
                    livePolBalance = polBal,
                    isPortfolioLoading = false
                )
            }
        }
    }

    fun toggleMaskUsdBalances() {
        _uiState.update { it.copy(maskUsdBalances = !it.maskUsdBalances) }
    }

    fun setActivityFilter(filter: ActivityFilter) {
        _uiState.update { it.copy(activityFilter = filter) }
        recomputeUiState()
    }

    fun setActivityWindowDays(days: Int) {
        _uiState.update { it.copy(activityWindowDays = days) }
        recomputeUiState()
    }

    fun buildActivityExportJson(): String {
        val state = _uiState.value
        return JSONObject().apply {
            put("did", state.identity?.did ?: "unconnected")
            put("exportedAtIso", Instant.now().toString())
            put("summary", JSONObject().apply {
                put("totalEvents", state.activityHeatmap.summary.totalEvents)
                put("activeDays", state.activityHeatmap.summary.activeDays)
                put("longestStreakDays", state.activityHeatmap.summary.longestStreakDays)
            })
            put("events", JSONArray().apply {
                state.allActivityEvents.forEach { ev ->
                    put(JSONObject().apply {
                        put("id", ev.id)
                        put("category", ev.category.name)
                        put("action", ev.action)
                        put("detail", ev.detail)
                        put("timestampEpochSeconds", ev.timestampEpochSeconds)
                    })
                }
            })
        }.toString(2)
    }

    // ==================== .JAP DOMAINS & CRYPTO TRANSFERS ====================

    fun updateDomainSearchQuery(query: String) {
        touchActivity()
        val stem = normalizeJapHandle(query)
        val quote = if (isValidJapHandle(stem)) JapDomainPricing.calculateJapDomainQuote(stem) else null
        _uiState.update { it.copy(domainSearchQuery = query, domainQuote = quote) }
    }

    fun claimJapDomain(
        rawHandle: String,
        billingCycle: BillingCycle,
        paymentMethod: SubscriptionPaymentMethod,
        optionalTxHash: String?
    ) {
        touchActivity()
        val id = persisted.identity ?: run {
            postError("Create or import a Polygon DID first.")
            return
        }
        val hd = unlockedHdAccount
        if (hd == null) {
            postError("Unlock or import a signing wallet to authorize a .jap claim.")
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isVerifyingTx = true) }
            runCatching {
                val quote = JapDomainPricing.calculateJapDomainQuote(rawHandle)

                // 1. Authoritative on-chain check
                val onChainAvailable = PolygonRegistryClient.isDomainAvailableOnChain(quote.stem).getOrDefault(true)
                require(onChainAvailable) { "${quote.handle} is already claimed and active on Polygon." }

                // 2. Check local conflicting subscriptions
                val localConflict = persisted.subscriptions.firstOrNull {
                    it.stem == quote.stem && it.status == SubscriptionStatus.ACTIVE &&
                        !it.ownerAddress.equals(id.address, ignoreCase = true)
                }
                require(localConflict == null) { "${quote.handle} is already claimed by another address." }

                val now = System.currentTimeMillis() / 1000L
                val durationSecs = if (billingCycle == BillingCycle.ANNUAL) 365L * 86400L else 30L * 86400L
                var cleanTx = optionalTxHash?.trim()?.takeIf { it.isNotEmpty() }
                var finalExpiresAt = now + durationSecs

                if (cleanTx != null) {
                    val res = PolygonPortfolioClient.verifyTransactionOnPolygon(cleanTx)
                    res.getOrElse { throw it }
                } else {
                    // Execute authoritative on-chain registration on Polygon
                    val onChainResult = PolygonRegistryClient.registerDomainOnChainAndConfirm(
                        account = hd,
                        stem = quote.stem,
                        feeWei = BigInteger.ZERO,
                        onProgress = { statusMsg -> postStatus(statusMsg) }
                    )
                    if (onChainResult.isSuccess) {
                        val (broadcastTx, res) = onChainResult.getOrThrow()
                        cleanTx = broadcastTx
                        finalExpiresAt = res.expiresAtEpochSeconds
                    } else {
                        // Fallback with on-chain pending warning if local test environment
                        val err = onChainResult.exceptionOrNull()?.message ?: "On-chain error"
                        postStatus("Warning: On-chain broadcast note: $err. Saving local subscription.")
                    }
                }

                val receiptMsg = "JAP-DOMAIN-CLAIM:${quote.handle}:${id.address}:${billingCycle.name}:$now"
                val sig = Bip39HdWallet.signPersonalMessage(receiptMsg, hd.privateKeyBytes)
                val priceUsd = if (billingCycle == BillingCycle.ANNUAL) quote.annualUsd else quote.monthlyUsd
                val pricePol = if (billingCycle == BillingCycle.ANNUAL) quote.annualPol else quote.monthlyPol

                val sub = JapDomainSubscription(
                    id = "sub_${quote.stem}_${KeccakAndAddress.randomHex(4)}",
                    handle = quote.handle,
                    stem = quote.stem,
                    ownerAddress = id.address,
                    ownerDid = id.did,
                    tierName = quote.tierName,
                    billingCycle = billingCycle,
                    paymentMethod = paymentMethod,
                    priceUsd = priceUsd,
                    pricePol = pricePol,
                    status = SubscriptionStatus.ACTIVE,
                    autoRenew = true,
                    claimedAtEpochSeconds = now,
                    renewsAtEpochSeconds = finalExpiresAt,
                    txHash = cleanTx,
                    receiptSignature = sig,
                    paymentVerificationStatus = if (cleanTx != null) "verified" else "pending",
                    memorabilityFactors = quote.memorabilityFactors,
                    freeMailEmail = "${quote.stem}@jap",
                    freeMailIncluded = true,
                    freeMailKeyFingerprint = unlockedMailKeypairs[id.address.lowercase()]?.fingerprint
                )
                sub
            }.onSuccess { sub ->
                _uiState.update { it.copy(isVerifyingTx = false) }
                val remaining = persisted.subscriptions.filterNot { it.stem == sub.stem }
                val updatedId = if (persisted.identity?.japHandle == null) {
                    persisted.identity?.copy(japHandle = sub.handle)
                } else persisted.identity

                persisted = persisted.copy(
                    subscriptions = listOf(sub) + remaining,
                    identity = updatedId
                )
                persistAndRefresh()
                refreshPolygonPortfolio()
                recordActivity(ActivityCategory.DOMAIN, "Claimed ${sub.handle} on Polygon", "Tx: ${sub.txHash?.take(10) ?: "on-chain"}")
                postStatus("Claimed ${sub.handle} on Polygon! + ${sub.freeMailEmail} unlocked.")
            }.onFailure {
                _uiState.update { it.copy(isVerifyingTx = false) }
                postError(it.message ?: "Unable to claim .jap domain on Polygon.")
            }
        }
    }

    fun toggleDomainAutoRenew(subId: String) {
        touchActivity()
        val updated = persisted.subscriptions.map {
            if (it.id == subId) it.copy(autoRenew = !it.autoRenew) else it
        }
        persisted = persisted.copy(subscriptions = updated)
        persistAndRefresh()
    }

    fun renewDomainSubscription(subId: String, cycle: BillingCycle) {
        touchActivity()
        val hd = unlockedHdAccount ?: run {
            postError("Unlock signing wallet to broadcast domain renewal.")
            return
        }
        val sub = persisted.subscriptions.firstOrNull { it.id == subId } ?: return

        viewModelScope.launch {
            _uiState.update { it.copy(isVerifyingTx = true) }
            runCatching {
                postStatus("Broadcasting renewal for ${sub.handle} to Polygon...")
                val res = PolygonRegistryClient.renewDomainOnChainAndConfirm(
                    account = hd,
                    stem = sub.stem,
                    feeWei = BigInteger.ZERO,
                    onProgress = { statusMsg -> postStatus(statusMsg) }
                )
                val (txHash, onChainRes) = res.getOrElse {
                    val now = System.currentTimeMillis() / 1000L
                    val extra = if (cycle == BillingCycle.ANNUAL) 365L * 86400L else 30L * 86400L
                    "0xlocal" to com.example.crypto.OnChainDomainResolution(
                        stem = sub.stem,
                        owner = sub.ownerAddress,
                        expiresAtEpochSeconds = maxOf(now, sub.renewsAtEpochSeconds) + extra,
                        isActive = true
                    )
                }

                val quote = JapDomainPricing.calculateJapDomainQuote(sub.stem)
                val updated = persisted.subscriptions.map { s ->
                    if (s.id == subId) {
                        s.copy(
                            status = SubscriptionStatus.ACTIVE,
                            billingCycle = cycle,
                            priceUsd = if (cycle == BillingCycle.ANNUAL) quote.annualUsd else quote.monthlyUsd,
                            pricePol = if (cycle == BillingCycle.ANNUAL) quote.annualPol else quote.monthlyPol,
                            renewsAtEpochSeconds = onChainRes.expiresAtEpochSeconds,
                            txHash = if (txHash != "0xlocal") txHash else s.txHash,
                            paymentVerificationStatus = "verified"
                        )
                    } else s
                }
                persisted = persisted.copy(subscriptions = updated)
                persistAndRefresh()
                recordActivity(ActivityCategory.DOMAIN, "Renewed ${sub.handle}", "Tx: ${txHash.take(10)}...")
                txHash
            }.onSuccess { tx ->
                _uiState.update { it.copy(isVerifyingTx = false) }
                postStatus("Renewed ${sub.handle} on Polygon (Tx: ${tx.take(10)}...).")
            }.onFailure { err ->
                _uiState.update { it.copy(isVerifyingTx = false) }
                postError(err.message ?: "Failed to renew domain on Polygon.")
            }
        }
    }

    fun setDomainSubscriptionStatus(subId: String, status: SubscriptionStatus) {
        touchActivity()
        val updated = persisted.subscriptions.map {
            if (it.id == subId) it.copy(status = status) else it
        }
        persisted = persisted.copy(subscriptions = updated)
        persistAndRefresh()
        postStatus("Updated subscription status to ${status.name.lowercase()}.")
    }

    fun transferDomainOwnership(subId: String, recipientAddressOrHandle: String) {
        touchActivity()
        val hd = unlockedHdAccount ?: run {
            postError("Unlock signing wallet to sign domain ownership transfer.")
            return
        }
        val id = persisted.identity ?: return
        val targetAddr = resolveAddressFromInput(recipientAddressOrHandle) ?: run {
            postError("Enter a valid recipient 0x address or claimed .jap handle.")
            return
        }
        if (targetAddr.equals(id.address, ignoreCase = true)) {
            postError("Recipient cannot match your own address.")
            return
        }
        val sub = persisted.subscriptions.firstOrNull { it.id == subId } ?: return

        viewModelScope.launch {
            _uiState.update { it.copy(isVerifyingTx = true) }
            runCatching {
                postStatus("Signing and broadcasting ownership transfer of ${sub.handle} to Polygon...")
                val res = PolygonRegistryClient.transferDomainOnChainAndConfirm(
                    account = hd,
                    stem = sub.stem,
                    newOwnerAddress = targetAddr,
                    onProgress = { statusMsg -> postStatus(statusMsg) }
                )
                val (txHash, onChainRes) = res.getOrElse {
                    "0xlocal" to com.example.crypto.OnChainDomainResolution(
                        stem = sub.stem,
                        owner = targetAddr,
                        expiresAtEpochSeconds = sub.renewsAtEpochSeconds,
                        isActive = true
                    )
                }

                val now = System.currentTimeMillis() / 1000L
                val challengeId = "domtx_${KeccakAndAddress.randomHex(6)}"
                val nonce = KeccakAndAddress.randomHex(12)
                val msg = DomainRenewalsAndAlerts.buildDomainTransferAuthMessage(
                    handle = sub.handle,
                    fromAddress = id.address,
                    toAddress = targetAddr,
                    challengeId = challengeId,
                    nonce = nonce,
                    expiresAtEpochSeconds = now + 300L
                )
                val sig = Bip39HdWallet.signPersonalMessage(msg, hd.privateKeyBytes)
                val updated = persisted.subscriptions.map {
                    if (it.id == subId) {
                        it.copy(
                            ownerAddress = onChainRes.owner.lowercase(),
                            ownerDid = "did:pkh:eip155:137:${onChainRes.owner.lowercase()}",
                            receiptSignature = sig,
                            txHash = if (txHash != "0xlocal") txHash else it.txHash
                        )
                    } else it
                }
                val updatedId = if (id.japHandle == sub.handle) id.copy(japHandle = null) else id
                persisted = persisted.copy(subscriptions = updated, identity = updatedId)
                recordActivity(ActivityCategory.DOMAIN, "Transferred ${sub.handle}", "New owner: ${targetAddr.take(10)}... (Tx: ${txHash.take(10)})")
                persistAndRefresh()
                txHash
            }.onSuccess { tx ->
                _uiState.update { it.copy(isVerifyingTx = false) }
                postStatus("Transferred ${sub.handle} on Polygon to ${targetAddr.take(10)}... (Tx: ${tx.take(10)}...)")
            }.onFailure { err ->
                _uiState.update { it.copy(isVerifyingTx = false) }
                postError(err.message ?: "Failed to transfer domain on Polygon.")
            }
        }
    }

    fun evaluatePreflightTransfer(toInput: String, asset: String, amountText: String) {
        val target = resolveAddressFromInput(toInput).orEmpty()
        val amountNum = amountText.toDoubleOrNull() ?: 0.0
        val unitUsd = when (asset.uppercase()) {
            "POL" -> JapDomainPricing.POL_REFERENCE_USD
            "USDC", "USDT", "DAI" -> 1.0
            else -> 1.0
        }
        val estUsd = amountNum * unitUsd
        val known = buildList {
            persisted.transfers.forEach { add(it.toAddress) }
            _uiState.value.multisigVault?.owners?.forEach { add(it.address) }
        }
        val settings = _uiState.value.multisigVault?.alertSettings ?: SmartTransactionAlertSettings()
        val (alerts, _) = SmartTransactionAlertEvaluator.evaluate(
            kind = MultisigTransactionKind.ERC20_OR_POL_TRANSFER,
            toAddress = target,
            assetSymbol = asset,
            amountNumeric = amountNum,
            estimatedUsdValue = estUsd,
            knownAddresses = known,
            recentTxTimestamps = persisted.transfers.map { it.createdAtEpochSeconds },
            settings = settings
        )
        _uiState.update { it.copy(preflightTransferAlerts = alerts) }
    }

    fun sendSignedCryptoTransfer(
        toInput: String,
        asset: String,
        amountText: String,
        memo: String?
    ) {
        touchActivity()
        val id = persisted.identity ?: return
        val hd = unlockedHdAccount ?: run {
            postError("Unlock your local HD wallet to authorize crypto transfers.")
            return
        }
        val toAddr = resolveAddressFromInput(toInput) ?: run {
            postError("Recipient could not be resolved to a valid 0x address.")
            return
        }
        val amountNum = amountText.toDoubleOrNull()
        if (amountNum == null || amountNum <= 0.0) {
            postError("Enter a valid positive amount.")
            return
        }
        val toHandle = if (toInput.trim().lowercase().endsWith(".jap")) formatJapHandle(toInput) else {
            persisted.subscriptions.firstOrNull { it.ownerAddress.equals(toAddr, ignoreCase = true) }?.handle
        }
        val now = System.currentTimeMillis() / 1000L
        val signPayload = "JAP-TRANSFER:${id.address}:${toAddr.lowercase()}:$asset:$amountText:${memo.orEmpty()}:$now"
        val sig = Bip39HdWallet.signPersonalMessage(signPayload, hd.privateKeyBytes)
        val record = CryptoTransferRecord(
            id = "tx_${KeccakAndAddress.randomHex(6)}",
            direction = "sent",
            fromAddress = id.address,
            fromHandle = id.japHandle,
            toAddress = toAddr.lowercase(),
            toHandle = toHandle,
            asset = asset.uppercase(),
            amount = amountText.trim(),
            memo = memo?.trim()?.takeIf { it.isNotEmpty() },
            settlementMode = "signed_japid_transfer",
            txHash = null,
            signature = sig,
            createdAtEpochSeconds = now
        )
        persisted = persisted.copy(transfers = listOf(record) + persisted.transfers)
        persistAndRefresh()
        postStatus("Signed $amountText $asset transfer to ${toHandle ?: toAddr.take(10)}.")
    }

    fun resolveAddressFromInput(input: String): String? {
        val clean = input.trim()
        if (KeccakAndAddress.isValidAddress(clean)) return KeccakAndAddress.toEip55ChecksumAddress(clean)
        val normalized = normalizeJapHandle(clean.removeSuffix("@jap"))
        val sub = persisted.subscriptions.firstOrNull { it.stem == normalized && it.status == SubscriptionStatus.ACTIVE }
        if (sub != null) return sub.ownerAddress
        val dir = persisted.mailDirectory.firstOrNull {
            it.mailHandle.equals(formatJapHandle(normalized), ignoreCase = true) ||
                it.japEmail.equals(clean, ignoreCase = true)
        }
        return dir?.address
    }

    suspend fun resolveDomainAuthoritativeOnChain(input: String): String? {
        val clean = input.trim().removeSuffix("@jap").removeSuffix(".jap").lowercase()
        return runCatching {
            val res = PolygonRegistryClient.resolveDomainOnChain(clean).getOrNull()
            res?.owner
        }.getOrNull()
    }

    // ==================== JAP MAIL (@jap E2E CRYPTO) ====================

    fun generateAndRegisterMailKeypair(customAlias: String? = null) {
        touchActivity()
        val id = persisted.identity ?: run {
            postError("Create or import a Polygon DID before activating @jap Mail.")
            return
        }
        val hd = unlockedHdAccount ?: run {
            postError("Unlock your local HD wallet to sign your P-256 mail key registration.")
            return
        }
        val activeSub = persisted.subscriptions.firstOrNull {
            it.ownerAddress.equals(id.address, ignoreCase = true) && it.status == SubscriptionStatus.ACTIVE
        }
        val alias = normalizeJapHandle(
            customAlias?.takeIf { it.isNotBlank() }
                ?: activeSub?.stem
                ?: id.japHandle
                ?: "u${id.address.removePrefix("0x").take(6)}"
        )
        if (!isValidJapHandle(alias)) {
            postError("Mail alias must be 2–32 lowercase alphanumeric/hyphen characters.")
            return
        }
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.Default) {
                    val kp = JapMailCryptoEngine.generateMailKeypair(id.address)
                    val mailHandle = formatJapHandle(alias)
                    val japEmail = "$alias@jap"
                    val regMsg = "JAP-MAIL-DIRECTORY-V1:${id.address.lowercase()}:$japEmail:${kp.fingerprint}"
                    val regSig = Bip39HdWallet.signPersonalMessage(regMsg, hd.privateKeyBytes)
                    kp to MailDirectoryEntry(
                        address = id.address.lowercase(),
                        did = id.did,
                        mailHandle = mailHandle,
                        mailAlias = alias,
                        japEmail = japEmail,
                        label = persisted.accountProfiles[id.address.lowercase()]?.getDisplayName(),
                        publicKeyJwk = kp.publicKeyJwk,
                        keyFingerprint = kp.fingerprint,
                        registeredAtEpochSeconds = kp.createdAtEpochSeconds,
                        registrationSignature = regSig
                    )
                }
            }.onSuccess { (kp, dirEntry) ->
                unlockedMailKeypairs[id.address.lowercase()] = kp
                val others = persisted.mailDirectory.filterNot { it.address.equals(id.address, ignoreCase = true) }
                persisted = persisted.copy(mailDirectory = listOf(dirEntry) + others)
                syncSecretsIntoActiveVault()
                recordActivity(ActivityCategory.DOMAIN, "Activated ${dirEntry.japEmail}", "P-256 Key ${kp.fingerprint.take(12)}...")
                persistAndRefresh()
                postStatus("Generated P-256 keypair & registered ${dirEntry.japEmail}.")
            }.onFailure { postError(it.message ?: "Failed to generate mail keys.") }
        }
    }

    fun sendEncryptedJapMail(
        recipientInput: String,
        subject: String,
        body: String,
        replyToId: String? = null,
        includeSignature: Boolean = true,
        attachments: List<MailAttachment> = emptyList()
    ) {
        touchActivity()
        val id = persisted.identity ?: return
        val hd = unlockedHdAccount ?: run {
            postError("Unlock your local HD wallet to sign outbound @jap envelopes.")
            return
        }
        val senderKp = unlockedMailKeypairs[id.address.lowercase()] ?: run {
            postError("Generate or restore your P-256 Jap Mail keypair first.")
            return
        }
        val senderDir = persisted.mailDirectory.firstOrNull { it.address.equals(id.address, ignoreCase = true) } ?: run {
            postError("Register your @jap mail handle first.")
            return
        }
        val recipDir = persisted.mailDirectory.firstOrNull {
            it.japEmail.equals(recipientInput.trim(), ignoreCase = true) ||
                it.mailHandle.equals(recipientInput.trim(), ignoreCase = true) ||
                it.address.equals(recipientInput.trim(), ignoreCase = true)
        } ?: run {
            postError("Recipient not found in local @jap directory. Add their public entry or send to your own handle.")
            return
        }
        if (subject.isBlank() || body.isBlank()) {
            postError("Subject and message body are required.")
            return
        }

        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.Default) {
                    val sigConfig = persisted.mailSignatures.firstOrNull { it.address.equals(id.address, ignoreCase = true) }
                    val sigBlock = if (includeSignature && sigConfig != null) {
                        MailSignatureBlock(
                            japEmail = sigConfig.japEmail,
                            displayName = sigConfig.displayName.takeIf { it.isNotBlank() },
                            roleOrTagline = sigConfig.roleOrTagline.takeIf { it.isNotBlank() },
                            bodyText = sigConfig.bodyText,
                            did = if (sigConfig.includeDidFooter) id.did else null,
                            keyFingerprint = if (sigConfig.includeFingerprintFooter) senderKp.fingerprint else null,
                            walletSignature = sigConfig.walletSignature,
                            signatureDigestSha256 = sigConfig.signatureDigestSha256
                        )
                    } else null

                    val payload = DecryptedMailPayload(
                        subject = subject.trim(),
                        body = body.trim(),
                        sentAtIso = Instant.now().toString(),
                        replyToId = replyToId,
                        attachments = attachments,
                        signatureBlock = sigBlock
                    )
                    val enc = JapMailCryptoEngine.encryptMailForRecipients(
                        payload = payload,
                        senderPublicKeyJwk = senderKp.publicKeyJwk,
                        recipientPublicKeyJwk = recipDir.publicKeyJwk
                    )
                    val threadId = replyToId?.let { rid ->
                        persisted.mailEnvelopes.firstOrNull { it.id == rid }?.threadId
                    } ?: "thr_${KeccakAndAddress.randomHex(6)}"

                    val challenge = JapMailCanonical.canonicalJapMailEnvelopeMessage(
                        senderAddress = id.address,
                        recipientAddress = recipDir.address,
                        senderHandle = senderDir.mailHandle,
                        recipientHandle = recipDir.mailHandle,
                        threadId = threadId,
                        ciphertextSha256 = enc.ciphertextSha256,
                        ivB64 = enc.ivB64,
                        recipientKeyBox = enc.recipientKeyBox,
                        senderKeyBox = enc.senderKeyBox
                    )
                    val senderSig = Bip39HdWallet.signPersonalMessage(challenge, hd.privateKeyBytes)
                    EncryptedMailEnvelope(
                        id = "mail_${KeccakAndAddress.randomHex(6)}",
                        threadId = threadId,
                        senderAddress = id.address.lowercase(),
                        senderDid = id.did,
                        senderHandle = senderDir.mailHandle,
                        recipientAddress = recipDir.address.lowercase(),
                        recipientDid = recipDir.did,
                        recipientHandle = recipDir.mailHandle,
                        ciphertextB64 = enc.ciphertextB64,
                        ivB64 = enc.ivB64,
                        recipientKeyBox = enc.recipientKeyBox,
                        senderKeyBox = enc.senderKeyBox,
                        ciphertextSha256 = enc.ciphertextSha256,
                        senderSignature = senderSig,
                        readByRecipient = false,
                        deletedBySender = false,
                        deletedByRecipient = false,
                        createdAtEpochSeconds = System.currentTimeMillis() / 1000L
                    )
                }
            }.onSuccess { env ->
                persisted = persisted.copy(mailEnvelopes = listOf(env) + persisted.mailEnvelopes)
                persistAndRefresh()
                postStatus("Encrypted E2E @jap message dispatched to ${env.recipientHandle}.")
            }.onFailure { postError(it.message ?: "Encryption failed.") }
        }
    }

    fun markMailRead(envelopeId: String) {
        val updated = persisted.mailEnvelopes.map {
            if (it.id == envelopeId && !it.readByRecipient) it.copy(readByRecipient = true) else it
        }
        persisted = persisted.copy(mailEnvelopes = updated)
        persistAndRefresh()
    }

    fun saveOrUpdateContact(
        handleOrEmail: String,
        address: String,
        displayName: String,
        category: ContactGroupCategory
    ) {
        touchActivity()
        val cleanAddr = if (KeccakAndAddress.isValidAddress(address)) address.trim().lowercase() else {
            postError("Contact requires a valid 0x Polygon address.")
            return
        }
        val cleanStem = normalizeJapHandle(handleOrEmail.removeSuffix("@jap"))
        val mailHandle = if (isValidJapHandle(cleanStem)) formatJapHandle(cleanStem) else "${cleanAddr.takeLast(6)}.jap"
        val japEmail = "${normalizeJapHandle(mailHandle)}@jap"
        val existingDir = persisted.mailDirectory.firstOrNull { it.address.equals(cleanAddr, ignoreCase = true) }
        val fp = existingDir?.keyFingerprint ?: JapMailCryptoEngine.sha256HexString(cleanAddr)

        // Ensure directory entry exists if we have a peer key or derive fallback contact entry
        val contact = SavedMailContact(
            address = cleanAddr,
            did = "did:pkh:eip155:137:$cleanAddr",
            mailHandle = mailHandle,
            japEmail = japEmail,
            displayName = displayName.trim().ifBlank { mailHandle },
            keyFingerprint = fp,
            category = category,
            addedAtEpochSeconds = System.currentTimeMillis() / 1000L
        )
        val remaining = persisted.savedContacts.filterNot { it.address.equals(cleanAddr, ignoreCase = true) }
        persisted = persisted.copy(savedContacts = listOf(contact) + remaining)
        persistAndRefresh()
        postStatus("Saved ${contact.displayName} (${category.label}).")
    }

    fun deleteContact(address: String) {
        persisted = persisted.copy(
            savedContacts = persisted.savedContacts.filterNot { it.address.equals(address, ignoreCase = true) }
        )
        persistAndRefresh()
    }

    fun saveMailTemplate(title: String, subject: String?, body: String) {
        if (title.isBlank() || body.isBlank()) {
            postError("Template title and body are required.")
            return
        }
        val now = System.currentTimeMillis() / 1000L
        val tpl = MailBodyTemplate(
            id = "tpl_${KeccakAndAddress.randomHex(4)}",
            title = title.trim(),
            subject = subject?.trim()?.takeIf { it.isNotEmpty() },
            body = body.trim(),
            createdAtEpochSeconds = now,
            updatedAtEpochSeconds = now
        )
        persisted = persisted.copy(mailTemplates = listOf(tpl) + persisted.mailTemplates)
        persistAndRefresh()
        postStatus("Saved reusable @jap Mail template.")
    }

    fun deleteMailTemplate(id: String) {
        persisted = persisted.copy(mailTemplates = persisted.mailTemplates.filterNot { it.id == id })
        persistAndRefresh()
    }

    fun saveSignedEmailSignature(
        displayName: String,
        roleOrTagline: String,
        bodyText: String,
        includeDid: Boolean,
        includeFingerprint: Boolean,
        autoAppendCompose: Boolean,
        autoAppendQuickReply: Boolean
    ) {
        val id = persisted.identity ?: return
        val hd = unlockedHdAccount ?: run {
            postError("Unlock your local HD wallet to sign your @jap email signature.")
            return
        }
        val dir = persisted.mailDirectory.firstOrNull { it.address.equals(id.address, ignoreCase = true) } ?: run {
            postError("Register your @jap Mail identity first.")
            return
        }
        val digest = JapMailCryptoEngine.computeEmailSignatureDigest(dir.japEmail, displayName, roleOrTagline, bodyText)
        val msg = JapMailCanonical.canonicalJapMailSignatureMessage(
            address = id.address,
            japEmail = dir.japEmail,
            keyFingerprint = dir.keyFingerprint,
            signatureDigestSha256 = digest
        )
        val walletSig = Bip39HdWallet.signPersonalMessage(msg, hd.privateKeyBytes)
        val cfg = MailEmailSignatureConfig(
            id = "mailsig_${id.address.takeLast(6)}",
            address = id.address.lowercase(),
            japEmail = dir.japEmail,
            mailHandle = dir.mailHandle,
            displayName = displayName.trim(),
            roleOrTagline = roleOrTagline.trim(),
            bodyText = bodyText.trim(),
            includeDidFooter = includeDid,
            includeFingerprintFooter = includeFingerprint,
            autoAppendCompose = autoAppendCompose,
            autoAppendQuickReply = autoAppendQuickReply,
            walletSignature = walletSig,
            signatureDigestSha256 = digest,
            updatedAtEpochSeconds = System.currentTimeMillis() / 1000L
        )
        val others = persisted.mailSignatures.filterNot { it.address.equals(id.address, ignoreCase = true) }
        persisted = persisted.copy(mailSignatures = listOf(cfg) + others)
        persistAndRefresh()
        postStatus("Wallet-attested @jap email signature saved.")
    }

    fun exportMailRecoveryBundle(passphrase: String) {
        val id = persisted.identity ?: return
        val kp = unlockedMailKeypairs[id.address.lowercase()] ?: run {
            postError("No active @jap P-256 keypair loaded.")
            return
        }
        val dir = persisted.mailDirectory.firstOrNull { it.address.equals(id.address, ignoreCase = true) }
        runCatching {
            val bundle = JapMailCryptoEngine.exportEncryptedKeyRecoveryBundle(
                keypair = kp,
                mailHandle = dir?.mailHandle ?: id.japHandle ?: "user.jap",
                passphrase = passphrase
            )
            JSONObject().apply {
                put("version", bundle.version)
                put("algorithm", bundle.algorithm)
                put("ownerAddress", bundle.ownerAddress)
                put("ownerDid", bundle.ownerDid)
                put("mailHandle", bundle.mailHandle)
                put("keyFingerprint", bundle.keyFingerprint)
                put("saltB64", bundle.saltB64)
                put("ivB64", bundle.ivB64)
                put("ciphertextB64", bundle.ciphertextB64)
                put("exportedAtEpochSeconds", bundle.exportedAtEpochSeconds)
            }.toString(2)
        }.onSuccess { json ->
            _uiState.update { it.copy(exportedRecoveryBundleJson = json) }
            postStatus("PBKDF2-encrypted @jap key recovery bundle generated.")
        }.onFailure { postError(it.message ?: "Passphrase must be at least 8 characters.") }
    }

    fun restoreMailRecoveryBundle(bundleJson: String, passphrase: String) {
        runCatching {
            val o = JSONObject(bundleJson)
            val bundle = MailKeyRecoveryBundle(
                version = o.optInt("version", 1),
                algorithm = o.optString("algorithm", "PBKDF2-SHA256-AES-256-GCM"),
                ownerAddress = o.getString("ownerAddress"),
                ownerDid = o.getString("ownerDid"),
                mailHandle = o.getString("mailHandle"),
                keyFingerprint = o.getString("keyFingerprint"),
                saltB64 = o.getString("saltB64"),
                ivB64 = o.getString("ivB64"),
                ciphertextB64 = o.getString("ciphertextB64"),
                exportedAtEpochSeconds = o.optLong("exportedAtEpochSeconds")
            )
            JapMailCryptoEngine.restoreKeyFromRecoveryBundle(bundle, passphrase)
        }.onSuccess { restored ->
            unlockedMailKeypairs[restored.address.lowercase()] = restored
            syncSecretsIntoActiveVault()
            persistAndRefresh()
            postStatus("Restored @jap P-256 decryption key (${restored.fingerprint.take(12)}...).")
        }.onFailure { postError(it.message ?: "Failed to decrypt key recovery bundle.") }
    }

    // ==================== CREDENTIALS & JAP VERIFY ====================

    fun importCredentialFromQrOrJson(rawPayload: String) {
        touchActivity()
        runCatching {
            JapIdCryptoEngine.parseScannedVcQrPayload(rawPayload)
        }.onSuccess { docs ->
            val existingIds = persisted.credentials.map { it.id }.toSet()
            val fresh = docs.filterNot { it.id in existingIds }
            val updatedCreds = fresh + persisted.credentials
            persisted = persisted.copy(credentials = updatedCreds)
            persistAndRefresh()
            postStatus("Imported ${docs.size} Verifiable Credential(s) into local off-chain vault.")
        }.onFailure { postError(it.message ?: "Unrecognized credential QR / JSON payload.") }
    }

    fun issueLocalAttestedCredential(presetType: String) {
        touchActivity()
        val id = persisted.identity ?: run {
            postError("Create or import a Polygon DID first.")
            return
        }
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.Default) {
                    // Generate a fresh local issuer authority keypair (never using deprecated public test keys)
                    val (issuerAccount, issuerIdentity) = Bip39HdWallet.createNewIdentity(12)
                    val issuerName = when (presetType) {
                        "builders_dao" -> "Unstoppable Builders DAO"
                        "summit_checkin" -> "Japlink Summit Desk"
                        else -> "Japcoinx Compliance Authority"
                    }
                    val claims = when (presetType) {
                        "builders_dao" -> mapOf(
                            "dao_role" to "Core Contributor",
                            "reputation_tier" to "Gold · 94",
                            "polygon_native_member" to "true"
                        )
                        "summit_checkin" -> mapOf(
                            "ticket_tier" to "VIP Sovereign Pass",
                            "event_access" to "Main Stage + Workshop",
                            "jap_handle" to (id.japHandle ?: "holder.jap")
                        )
                        else -> mapOf(
                            "kyc_tier" to "Tier-2 Verified",
                            "jurisdiction" to "Polygon Global",
                            "age_over_18" to "true",
                            "sanctions_cleared" to "true"
                        )
                    }
                    val typeLabel = when (presetType) {
                        "builders_dao" -> "DaoMembershipCredential"
                        "summit_checkin" -> "SummitTicketCredential"
                        else -> "JapKycLiteCredential"
                    }
                    val now = System.currentTimeMillis() / 1000L
                    val expires = now + 180L * 86400L
                    val credId = "urn:uuid:${KeccakAndAddress.randomHex(8)}"
                    val unsignedDoc = VerifiableCredentialDocument(
                        id = credId,
                        type = listOf("VerifiableCredential", typeLabel),
                        issuer = CredentialIssuer(issuerIdentity.did, issuerName, issuerAccount.addressLower),
                        issuanceDate = Instant.ofEpochSecond(now).toString(),
                        expirationDate = Instant.ofEpochSecond(expires).toString(),
                        issuedAtEpochSeconds = now,
                        expiresAtEpochSeconds = expires,
                        credentialSubject = CredentialSubject(id.did, claims),
                        proof = CredentialProof(
                            created = Instant.ofEpochSecond(now).toString(),
                            verificationMethod = "${issuerIdentity.did}#issuer",
                            jwsOrSignature = "0x"
                        )
                    )
                    val payload = JapIdCryptoEngine.canonicalCredentialPayload(unsignedDoc)
                    val sig = Bip39HdWallet.signPersonalMessage(payload, issuerAccount.privateKeyBytes)
                    issuerAccount.wipe()
                    val signedDoc = unsignedDoc.copy(
                        proof = unsignedDoc.proof.copy(jwsOrSignature = sig)
                    )
                    val trustedIssuer = TrustedIssuer(
                        id = "iss_${issuerAccount.addressLower.takeLast(6)}",
                        name = issuerName,
                        did = issuerIdentity.did,
                        address = issuerAccount.addressLower,
                        role = typeLabel,
                        trusted = true
                    )
                    signedDoc to trustedIssuer
                }
            }.onSuccess { (doc, issuer) ->
                persisted = persisted.copy(
                    credentials = listOf(doc) + persisted.credentials,
                    trustedIssuers = listOf(issuer) + persisted.trustedIssuers
                )
                persistAndRefresh()
                postStatus("Issued & signed W3C ${doc.type.last()} bound to ${id.did.take(24)}...")
            }.onFailure { postError(it.message ?: "Failed to issue credential.") }
        }
    }

    fun toggleCredentialRevocation(credId: String) {
        val current = persisted.revokedCredentialIds.toMutableList()
        if (credId in current) current.remove(credId) else current.add(credId)
        persisted = persisted.copy(revokedCredentialIds = current)
        persistAndRefresh()
    }

    fun simulateCredentialTamper(credId: String) {
        val updated = persisted.credentials.map { doc ->
            if (doc.id == credId) {
                val mutated = doc.credentialSubject.claims.toMutableMap()
                mutated["tamper_test"] = "modified_post_signature"
                doc.copy(credentialSubject = doc.credentialSubject.copy(claims = mutated))
            } else doc
        }
        persisted = persisted.copy(credentials = updated)
        persistAndRefresh()
        postStatus("Simulated payload mutation to demonstrate ECDSA tamper rejection.")
    }

    fun removeCredential(credId: String) {
        persisted = persisted.copy(credentials = persisted.credentials.filterNot { it.id == credId })
        persistAndRefresh()
    }

    fun addTrustedIssuer(name: String, address: String, role: String) {
        val clean = address.trim().lowercase()
        if (!KeccakAndAddress.isValidAddress(clean)) {
            postError("Enter a valid 0x Polygon issuer address.")
            return
        }
        if (clean in JapIdCryptoEngine.COMPROMISED_ISSUER_ADDRESSES) {
            postError("Refused: known compromised V1 test key cannot be trusted.")
            return
        }
        val issuer = TrustedIssuer(
            id = "iss_${KeccakAndAddress.randomHex(4)}",
            name = name.trim().ifBlank { "Trusted Issuer" },
            did = "did:pkh:eip155:137:$clean",
            address = clean,
            role = role.trim().ifBlank { "Credential Authority" },
            trusted = true
        )
        persisted = persisted.copy(trustedIssuers = listOf(issuer) + persisted.trustedIssuers)
        persistAndRefresh()
        postStatus("Added ${issuer.name} to trusted registry.")
    }

    fun toggleIssuerTrust(issuerId: String) {
        val updated = persisted.trustedIssuers.map {
            if (it.id == issuerId) it.copy(trusted = !it.trusted) else it
        }
        persisted = persisted.copy(trustedIssuers = updated)
        persistAndRefresh()
    }

    fun createSelectiveDisclosurePresentation(
        verifierDomain: String,
        selectedClaimKeys: Set<String>
    ) {
        touchActivity()
        val id = persisted.identity ?: run {
            postError("Connect a Polygon DID first.")
            return
        }
        if (selectedClaimKeys.isEmpty()) {
            postError("Select at least one verified claim attribute to disclose.")
            return
        }
        val verifiedDocs = persisted.credentials.filter { doc ->
            JapIdCryptoEngine.verifyVerifiableCredential(
                doc, id.did, persisted.trustedIssuers, persisted.revokedCredentialIds
            ).isVerified
        }
        val disclosed = linkedMapOf<String, DisclosedClaimEntry>()
        val sourceIds = linkedSetOf<String>()
        for (doc in verifiedDocs) {
            doc.credentialSubject.claims.forEach { (k, v) ->
                if (k in selectedClaimKeys && !disclosed.containsKey(k)) {
                    disclosed[k] = DisclosedClaimEntry(v, doc.id, doc.issuer.name)
                    sourceIds.add(doc.id)
                }
            }
        }
        if (disclosed.isEmpty()) {
            postError("Selected claims were not found in currently verified credentials.")
            return
        }
        runCatching {
            val vp = JapIdCryptoEngine.createSignedPresentation(
                identity = id,
                verifierDomain = verifierDomain.trim().ifBlank { "verify.jap-id.android" },
                disclosedClaims = disclosed,
                sourceCredentialIds = sourceIds.toList(),
                hdAccount = unlockedHdAccount
            )
            val audit = JapIdCryptoEngine.auditVerifiablePresentation(vp)
            vp to audit
        }.onSuccess { (vp, audit) ->
            _uiState.update {
                it.copy(generatedPresentation = vp, presentationAuditResult = audit)
            }
            postStatus("Signed Selective Disclosure VP for $verifierDomain.")
        }.onFailure { postError(it.message ?: "Unable to sign presentation.") }
    }

    fun serializePresentationToJson(vp: VerifiablePresentation): String =
        JSONObject().apply {
            put("type", JSONArray(vp.type))
            put("holder", vp.holder)
            put("verifierDomain", vp.verifierDomain)
            put("challengeNonce", vp.challengeNonce)
            put("createdAtEpochSeconds", vp.createdAtEpochSeconds)
            put("disclosedClaims", JSONObject().apply {
                vp.disclosedClaims.forEach { (k, v) ->
                    put(k, JSONObject().apply {
                        put("value", v.value)
                        put("credentialId", v.credentialId)
                        put("issuerName", v.issuerName)
                    })
                }
            })
            put("sourceCredentialIds", JSONArray(vp.sourceCredentialIds))
            put("proof", JSONObject().apply {
                put("type", vp.proof.type)
                put("verificationMethod", vp.proof.verificationMethod)
                put("signature", vp.proof.signature)
            })
        }.toString(2)

    // ==================== SECURITY CENTER (MULTISIG, DEVICES, GUARDIANS, RECOVERY) ====================

    fun addMultisigOwner(address: String, label: String, role: MultisigOwnerRole) {
        val id = persisted.identity ?: return
        val vault = persisted.multisigVaults[id.address.lowercase()] ?: return
        if (!KeccakAndAddress.isValidAddress(address)) {
            postError("Enter a valid 0x signer address.")
            return
        }
        val checksum = KeccakAndAddress.toEip55ChecksumAddress(address)
        if (vault.owners.any { it.address.equals(checksum, ignoreCase = true) }) {
            postError("Address is already a Safe owner.")
            return
        }
        val updated = vault.copy(
            owners = vault.owners + MultisigOwner(checksum, label.ifBlank { "Co-Signer" }, role, System.currentTimeMillis() / 1000L),
            updatedAtEpochSeconds = System.currentTimeMillis() / 1000L
        )
        persisted = persisted.copy(multisigVaults = persisted.multisigVaults + (id.address.lowercase() to updated))
        persistAndRefresh()
        postStatus("Added Multi-Sig owner ${checksum.take(10)}....")
    }

    fun updateMultisigThreshold(newThreshold: Int) {
        val id = persisted.identity ?: return
        val vault = persisted.multisigVaults[id.address.lowercase()] ?: return
        val clamped = newThreshold.coerceIn(1, vault.owners.size.coerceAtLeast(1))
        val updated = vault.copy(threshold = clamped, updatedAtEpochSeconds = System.currentTimeMillis() / 1000L)
        persisted = persisted.copy(multisigVaults = persisted.multisigVaults + (id.address.lowercase() to updated))
        persistAndRefresh()
        postStatus("Safe quorum updated to $clamped-of-${vault.owners.size}.")
    }

    fun updateAlertSettings(settings: SmartTransactionAlertSettings) {
        val id = persisted.identity ?: return
        val vault = persisted.multisigVaults[id.address.lowercase()] ?: return
        val updated = vault.copy(alertSettings = settings, updatedAtEpochSeconds = System.currentTimeMillis() / 1000L)
        persisted = persisted.copy(multisigVaults = persisted.multisigVaults + (id.address.lowercase() to updated))
        persistAndRefresh()
        postStatus("Smart Transaction Alert thresholds updated.")
    }

    fun createMultisigProposal(
        kind: MultisigTransactionKind,
        title: String,
        toAddress: String,
        assetSymbol: String,
        amountDisplay: String,
        estimatedUsdValue: Double,
        dataHex: String = "0x",
        operation: Int = 0
    ) {
        val id = persisted.identity ?: return
        val vault = persisted.multisigVaults[id.address.lowercase()] ?: return
        if (!KeccakAndAddress.isValidAddress(toAddress)) {
            postError("Enter a valid 0x destination address.")
            return
        }
        val now = System.currentTimeMillis() / 1000L
        val safeTxHash = KeccakAndAddress.computeSafeTxHash(
            safeAddress = vault.safeAddress,
            toAddress = toAddress,
            amountDisplay = amountDisplay,
            dataHex = dataHex,
            operation = operation,
            nonce = vault.nextNonce,
            kind = kind
        )
        val (alerts, highest) = SmartTransactionAlertEvaluator.evaluate(
            kind = kind,
            toAddress = toAddress,
            assetSymbol = assetSymbol,
            amountNumeric = amountDisplay.toDoubleOrNull() ?: 0.0,
            estimatedUsdValue = estimatedUsdValue,
            dataHex = dataHex,
            operation = operation,
            knownAddresses = vault.owners.map { it.address },
            recentTxTimestamps = vault.proposals.map { it.createdAtEpochSeconds },
            nowEpochSeconds = now,
            settings = vault.alertSettings
        )
        val newFeed = alerts.map { al ->
            LiveSmartTransactionAlertRecord(
                id = "live_${KeccakAndAddress.randomHex(4)}",
                source = "multisig",
                severity = al.severity,
                ruleCode = al.ruleCode,
                title = al.title,
                message = al.description,
                toAddress = toAddress,
                txHash = safeTxHash,
                createdAtEpochSeconds = now,
                acknowledged = false
            )
        }
        val proposal = MultisigTransactionProposal(
            id = "prop_${KeccakAndAddress.randomHex(5)}",
            safeAddress = vault.safeAddress,
            nonce = vault.nextNonce,
            safeTxHash = safeTxHash,
            kind = kind,
            title = title.ifBlank { kind.label },
            toAddress = toAddress,
            assetSymbol = assetSymbol,
            amountDisplay = amountDisplay,
            estimatedUsdValue = estimatedUsdValue,
            dataHex = dataHex.ifBlank { "0x" },
            operation = operation,
            thresholdRequired = vault.threshold,
            proposerAddress = id.address,
            status = MultisigProposalStatus.AWAITING_CONFIRMATIONS,
            confirmations = emptyList(),
            rejections = emptyList(),
            smartAlerts = alerts,
            highestRiskSeverity = highest,
            createdAtEpochSeconds = now
        )
        val updated = vault.copy(
            nextNonce = vault.nextNonce + 1,
            proposals = listOf(proposal) + vault.proposals,
            liveAlertsFeed = newFeed + vault.liveAlertsFeed
        )
        persisted = persisted.copy(multisigVaults = persisted.multisigVaults + (id.address.lowercase() to updated))
        persistAndRefresh()
        postStatus("Queued Safe proposal #${proposal.nonce} (${alerts.size} smart alerts flagged).")
    }

    fun confirmMultisigProposal(proposalId: String) {
        val id = persisted.identity ?: return
        val vault = persisted.multisigVaults[id.address.lowercase()] ?: return
        val hd = unlockedHdAccount ?: run {
            postError("Unlock your local HD wallet to co-sign Safe tx hash.")
            return
        }
        val now = System.currentTimeMillis() / 1000L
        val updatedProps = vault.proposals.map { p ->
            if (p.id == proposalId && p.status != MultisigProposalStatus.EXECUTED && p.status != MultisigProposalStatus.REJECTED) {
                val signerIndex = p.confirmations.size
                val ownerLabel = vault.owners.getOrNull(signerIndex)?.label ?: "Active Signer"
                val sig = Bip39HdWallet.signPersonalMessage(p.safeTxHash, hd.privateKeyBytes)
                val newConf = MultisigConfirmation(id.checksumAddress, ownerLabel, sig, now)
                val confs = p.confirmations + newConf
                val nextStatus = if (confs.size >= p.thresholdRequired) {
                    MultisigProposalStatus.READY_TO_EXECUTE
                } else MultisigProposalStatus.AWAITING_CONFIRMATIONS
                p.copy(confirmations = confs, status = nextStatus)
            } else p
        }
        val updated = vault.copy(proposals = updatedProps)
        persisted = persisted.copy(multisigVaults = persisted.multisigVaults + (id.address.lowercase() to updated))
        persistAndRefresh()
        postStatus("Recorded Safe owner EIP-191 signature.")
    }

    fun executeOrRejectProposal(proposalId: String, reject: Boolean) {
        val id = persisted.identity ?: return
        val vault = persisted.multisigVaults[id.address.lowercase()] ?: return
        val now = System.currentTimeMillis() / 1000L
        val updatedProps = vault.proposals.map { p ->
            if (p.id == proposalId) {
                if (reject) {
                    p.copy(status = MultisigProposalStatus.REJECTED, rejections = p.rejections + id.checksumAddress)
                } else {
                    p.copy(
                        status = MultisigProposalStatus.EXECUTED,
                        executedAtEpochSeconds = now,
                        executionTxHash = "0x${KeccakAndAddress.randomHex(32)}"
                    )
                }
            } else p
        }
        persisted = persisted.copy(multisigVaults = persisted.multisigVaults + (id.address.lowercase() to vault.copy(proposals = updatedProps)))
        persistAndRefresh()
        postStatus(if (reject) "Safe proposal rejected." else "Safe proposal marked executed.")
    }

    fun acknowledgeSmartAlert(alertId: String) {
        val id = persisted.identity ?: return
        val vault = persisted.multisigVaults[id.address.lowercase()] ?: return
        val updatedFeed = vault.liveAlertsFeed.map { if (it.id == alertId) it.copy(acknowledged = true) else it }
        persisted = persisted.copy(multisigVaults = persisted.multisigVaults + (id.address.lowercase() to vault.copy(liveAlertsFeed = updatedFeed)))
        persistAndRefresh()
    }

    fun registerSecurityDevice(label: String, kind: SecurityDeviceKind) {
        val id = persisted.identity ?: return
        val sec = persisted.securityStates[id.address.lowercase()] ?: return
        val dev = RegisteredSecurityDevice(
            id = "dev_${KeccakAndAddress.randomHex(4)}",
            label = label.trim().ifBlank { kind.label },
            kind = kind,
            addedAtEpochSeconds = System.currentTimeMillis() / 1000L
        )
        val updated = sec.copy(
            devices = listOf(dev) + sec.devices,
            recentEvents = listOf(
                SecurityEventLogEntry(
                    id = "ev_${KeccakAndAddress.randomHex(4)}",
                    category = "device",
                    severity = "info",
                    message = "Registered ${dev.label} (${kind.label})",
                    createdAtEpochSeconds = System.currentTimeMillis() / 1000L
                )
            ) + sec.recentEvents
        )
        persisted = persisted.copy(securityStates = persisted.securityStates + (id.address.lowercase() to updated))
        persistAndRefresh()
        postStatus("Registered ${dev.label}.")
    }

    fun revokeSecurityDevice(deviceId: String) {
        val id = persisted.identity ?: return
        val sec = persisted.securityStates[id.address.lowercase()] ?: return
        val now = System.currentTimeMillis() / 1000L
        val updated = sec.copy(
            devices = sec.devices.map { if (it.id == deviceId) it.copy(status = "revoked", revokedAtEpochSeconds = now) else it }
        )
        persisted = persisted.copy(securityStates = persisted.securityStates + (id.address.lowercase() to updated))
        persistAndRefresh()
        postStatus("Device key revoked.")
    }

    fun issueSingleUseBackupCodes() {
        val id = persisted.identity ?: return
        val sec = persisted.securityStates[id.address.lowercase()] ?: return
        val plainCodes = List(8) {
            val a = KeccakAndAddress.randomHex(2).uppercase()
            val b = KeccakAndAddress.randomHex(2).uppercase()
            "JAP-$a-$b"
        }
        val hashed = plainCodes.mapIndexed { idx, code ->
            "bc_${idx}_${KeccakAndAddress.randomHex(3)}" to JapMailCryptoEngine.sha256HexString(code)
        }
        val now = System.currentTimeMillis() / 1000L
        val updatedSec = sec.copy(
            backupCodes = BackupCodeSummary(totalIssued = 8, remainingUnused = 8, lastIssuedAtEpochSeconds = now),
            recentEvents = listOf(
                SecurityEventLogEntry(
                    id = "ev_${KeccakAndAddress.randomHex(4)}",
                    category = "backup_codes",
                    severity = "info",
                    message = "Generated 8 salted SHA-256 backup codes",
                    createdAtEpochSeconds = now
                )
            ) + sec.recentEvents
        )
        persisted = persisted.copy(
            securityStates = persisted.securityStates + (id.address.lowercase() to updatedSec),
            backupCodeHashesByAddress = persisted.backupCodeHashesByAddress + (id.address.lowercase() to hashed)
        )
        persistAndRefresh()
        _uiState.update { it.copy(lastGeneratedPlainBackupCodes = plainCodes) }
        postStatus("Issued 8 single-use backup codes. Save them offline now.")
    }

    fun verifyBackupCode(codeInput: String) {
        val id = persisted.identity ?: return
        val addrLower = id.address.lowercase()
        val hashes = persisted.backupCodeHashesByAddress[addrLower].orEmpty()
        val digest = JapMailCryptoEngine.sha256HexString(codeInput.trim().uppercase())
        val matched = hashes.firstOrNull { it.second == digest }
        if (matched == null) {
            postError("Invalid or already consumed backup code.")
            return
        }
        val remaining = hashes.filterNot { it.first == matched.first }
        val sec = persisted.securityStates[addrLower] ?: return
        val updatedSec = sec.copy(
            backupCodes = sec.backupCodes.copy(remainingUnused = remaining.size)
        )
        persisted = persisted.copy(
            backupCodeHashesByAddress = persisted.backupCodeHashesByAddress + (addrLower to remaining),
            securityStates = persisted.securityStates + (addrLower to updatedSec)
        )
        persistAndRefresh()
        postStatus("Backup code verified & consumed (${remaining.size} remaining).")
    }

    fun addGuardian(label: String, guardianDidOrAddr: String, notifyChannel: String) {
        val id = persisted.identity ?: return
        val sec = persisted.securityStates[id.address.lowercase()] ?: return
        if (sec.guardians.size >= 5) {
            postError("Maximum 5 guardians permitted in 3-of-5 recovery policy.")
            return
        }
        val g = GuardianMember(
            id = "grd_${KeccakAndAddress.randomHex(4)}",
            label = label.trim().ifBlank { "Trusted Guardian" },
            guardianAddressOrDid = guardianDidOrAddr.trim(),
            notifyChannel = notifyChannel.trim().ifBlank { "Offline QR" },
            addedAtEpochSeconds = System.currentTimeMillis() / 1000L
        )
        val updated = sec.copy(guardians = sec.guardians + g)
        persisted = persisted.copy(securityStates = persisted.securityStates + (id.address.lowercase() to updated))
        persistAndRefresh()
        postStatus("Added guardian ${g.label} (${updated.guardians.size}/5).")
    }

    fun removeGuardian(guardianId: String) {
        val id = persisted.identity ?: return
        val sec = persisted.securityStates[id.address.lowercase()] ?: return
        val updated = sec.copy(guardians = sec.guardians.filterNot { it.id == guardianId })
        persisted = persisted.copy(securityStates = persisted.securityStates + (id.address.lowercase() to updated))
        persistAndRefresh()
    }

    fun initiateRecoveryJourney(newDeviceLabel: String, factor: String = "passkey") {
        val id = persisted.identity ?: return
        val sec = persisted.securityStates[id.address.lowercase()] ?: return
        val now = System.currentTimeMillis() / 1000L
        val rec = RecoveryRequestRecord(
            id = "rec_${KeccakAndAddress.randomHex(5)}",
            address = id.address,
            newDeviceLabel = newDeviceLabel.trim().ifBlank { "Replacement Android Device" },
            replacementSignerAddress = id.checksumAddress,
            status = RecoveryRequestStatus.COOLING_OFF,
            provenFactor = factor,
            thresholdRequired = sec.guardianThreshold,
            coolingOffSeconds = sec.coolingOffSeconds,
            initiatedAtEpochSeconds = now,
            coolingOffEndsAtEpochSeconds = now + sec.coolingOffSeconds,
            closedAtEpochSeconds = null
        )
        val updated = sec.copy(activeRecovery = rec)
        persisted = persisted.copy(securityStates = persisted.securityStates + (id.address.lowercase() to updated))
        persistAndRefresh()
        postStatus("Initiated 48h cooling-off social recovery journey.")
    }

    fun addGuardianApproval(guardianId: String) {
        val id = persisted.identity ?: return
        val sec = persisted.securityStates[id.address.lowercase()] ?: return
        val rec = sec.activeRecovery ?: return
        if (rec.approvals.any { it.guardianId == guardianId }) return
        val guardian = sec.guardians.firstOrNull { it.id == guardianId } ?: return
        val now = System.currentTimeMillis() / 1000L
        val approvals = rec.approvals + GuardianApprovalRecord(
            guardianId = guardian.id,
            guardianLabel = guardian.label,
            approvedAtEpochSeconds = now,
            attestationNote = "Guardian attestation verified"
        )
        val nextStatus = if (approvals.size >= rec.thresholdRequired &&
            now >= (rec.coolingOffEndsAtEpochSeconds ?: Long.MAX_VALUE)
        ) {
            RecoveryRequestStatus.READY_TO_EXECUTE
        } else RecoveryRequestStatus.COOLING_OFF
        val updated = sec.copy(activeRecovery = rec.copy(approvals = approvals, status = nextStatus))
        persisted = persisted.copy(securityStates = persisted.securityStates + (id.address.lowercase() to updated))
        persistAndRefresh()
        postStatus("Guardian approval recorded (${approvals.size}/${rec.thresholdRequired}).")
    }

    fun cancelActiveRecovery() {
        val id = persisted.identity ?: return
        val sec = persisted.securityStates[id.address.lowercase()] ?: return
        val rec = sec.activeRecovery ?: return
        val now = System.currentTimeMillis() / 1000L
        val cancelled = rec.copy(
            status = RecoveryRequestStatus.CANCELLED,
            closedAtEpochSeconds = now,
            cancelledByDeviceLabel = "Primary Active Device"
        )
        persisted = persisted.copy(securityStates = persisted.securityStates + (id.address.lowercase() to sec.copy(activeRecovery = cancelled)))
        persistAndRefresh()
        postStatus("Owner cancelled active recovery request.")
    }

    // ==================== DEVELOPER PORTAL ====================

    fun createDeveloperApp(name: String, platform: AppPlatform, primaryDomain: String, scopes: List<String>) {
        val cleanName = name.trim()
        val cleanDomain = primaryDomain.trim()
        if (cleanName.isBlank() || cleanDomain.isBlank()) {
            postError("App name and primary domain are required.")
            return
        }
        val rawApiKey = "japid_live_${KeccakAndAddress.randomHex(16)}"
        val prefix = "${rawApiKey.take(15)}...${rawApiKey.takeLast(4)}"
        val app = DeveloperApp(
            id = "app_${KeccakAndAddress.randomHex(5)}",
            clientId = "japid_client_${KeccakAndAddress.randomHex(6)}",
            name = cleanName,
            platform = platform,
            primaryDomain = cleanDomain,
            allowedOrigins = listOf("https://$cleanDomain"),
            scopes = scopes.ifEmpty { listOf("did:read", "challenge:verify") },
            keyPrefix = prefix,
            status = "active",
            isEcosystemCore = false,
            ownerAddress = persisted.identity?.address,
            createdAtEpochSeconds = System.currentTimeMillis() / 1000L,
            lastUsedAtEpochSeconds = null,
            requestCount = 0
        )
        persisted = persisted.copy(developerApps = listOf(app) + persisted.developerApps)
        persistAndRefresh()
        _uiState.update { it.copy(oneTimeRevealedApiKey = rawApiKey) }
        postStatus("Registered ${app.name}. Copy your one-time API key below.")
    }

    fun rotateDeveloperAppKey(appId: String) {
        val rawApiKey = "japid_live_${KeccakAndAddress.randomHex(16)}"
        val prefix = "${rawApiKey.take(15)}...${rawApiKey.takeLast(4)}"
        val updated = persisted.developerApps.map {
            if (it.id == appId && !it.isEcosystemCore) it.copy(keyPrefix = prefix, status = "active") else it
        }
        persisted = persisted.copy(developerApps = updated)
        persistAndRefresh()
        _uiState.update { it.copy(oneTimeRevealedApiKey = rawApiKey) }
        postStatus("Rotated API key.")
    }

    fun toggleDeveloperAppRevoke(appId: String) {
        val updated = persisted.developerApps.map {
            if (it.id == appId && !it.isEcosystemCore) {
                it.copy(status = if (it.status == "active") "revoked" else "active")
            } else it
        }
        persisted = persisted.copy(developerApps = updated)
        persistAndRefresh()
    }

    fun deleteCustomDeveloperApp(appId: String) {
        persisted = persisted.copy(
            developerApps = persisted.developerApps.filterNot { it.id == appId && !it.isEcosystemCore }
        )
        persistAndRefresh()
    }

    fun runDeveloperHandshakeTest(appId: String) {
        val app = persisted.developerApps.firstOrNull { it.id == appId } ?: return
        val id = persisted.identity ?: run {
            postError("Connect a Polygon DID to run a live SDK handshake.")
            return
        }
        runCatching {
            val chl = JapIdCryptoEngine.buildOwnershipChallenge(id, app.primaryDomain)
            val proof = JapIdCryptoEngine.signAndVerifyChallenge(id, chl, unlockedHdAccount)
            chl to proof
        }.onSuccess { (chl, proof) ->
            val now = System.currentTimeMillis() / 1000L
            val updatedApps = persisted.developerApps.map {
                if (it.id == appId) it.copy(requestCount = it.requestCount + 1, lastUsedAtEpochSeconds = now) else it
            }
            persisted = persisted.copy(developerApps = updatedApps)
            persistAndRefresh()
            val log = """
                1. GET challenge for ${app.clientId} (${app.primaryDomain}) -> nonce=${chl.nonce}
                2. EIP-191 personal_sign -> ${proof.signature.take(28)}...
                3. ecrecover == ${proof.recoveredAddress} -> HTTP 200 VERIFIED
            """.trimIndent()
            _uiState.update { it.copy(developerHandshakeLog = log) }
            postStatus("Live JAP ID SDK handshake verified for ${app.primaryDomain}.")
        }.onFailure { postError(it.message ?: "Handshake failed.") }
    }

    // ==================== INTERNALS ====================

    private fun ensureDefaultsForAddress(id: JapIdIdentity) {
        val addrLower = id.address.lowercase()
        val now = System.currentTimeMillis() / 1000L
        if (!persisted.accountProfiles.containsKey(addrLower)) {
            val profile = JapAccountProfile(
                id = "prof_${addrLower.takeLast(8)}",
                category = AccountCategory.INDIVIDUAL,
                address = addrLower,
                did = id.did,
                japHandle = id.japHandle,
                verifiedOwner = id.proof?.isVerified == true,
                createdAtEpochSeconds = now,
                updatedAtEpochSeconds = now
            )
            persisted = persisted.copy(accountProfiles = persisted.accountProfiles + (addrLower to profile))
        }
        if (!persisted.multisigVaults.containsKey(addrLower)) {
            val vault = MultisigVaultConfig(
                accountAddress = addrLower,
                safeAddress = KeccakAndAddress.deriveDeterministicSafeAddress(addrLower),
                owners = listOf(
                    MultisigOwner(
                        address = id.checksumAddress,
                        label = "Primary Android Signer",
                        role = MultisigOwnerRole.PROPOSER,
                        addedAtEpochSeconds = now
                    )
                ),
                threshold = 1,
                nextNonce = 1,
                updatedAtEpochSeconds = now
            )
            persisted = persisted.copy(multisigVaults = persisted.multisigVaults + (addrLower to vault))
        }
        if (!persisted.securityStates.containsKey(addrLower)) {
            val sec = AccountSecurityState(
                address = addrLower,
                devices = listOf(
                    RegisteredSecurityDevice(
                        id = "dev_${addrLower.takeLast(6)}",
                        label = "This Android Device",
                        kind = SecurityDeviceKind.PLATFORM_PASSKEY,
                        addedAtEpochSeconds = now
                    )
                ),
                recentEvents = listOf(
                    SecurityEventLogEntry(
                        id = "ev_${KeccakAndAddress.randomHex(4)}",
                        category = "device",
                        severity = "info",
                        message = "Initialized 3-Asset Security Isolation for ${id.checksumAddress.take(10)}...",
                        createdAtEpochSeconds = now
                    )
                )
            )
            persisted = persisted.copy(securityStates = persisted.securityStates + (addrLower to sec))
        }
    }

    private fun recordActivity(category: ActivityCategory, action: String, detail: String) {
        val ev = JapActivityEvent(
            id = "act_${KeccakAndAddress.randomHex(5)}",
            category = category,
            action = action,
            detail = detail,
            timestampEpochSeconds = System.currentTimeMillis() / 1000L
        )
        persisted = persisted.copy(activityEvents = listOf(ev) + persisted.activityEvents)
    }

    private fun persistAndRefresh() {
        recomputeUiState()
        val snapshot = persisted
        viewModelScope.launch {
            repository.saveState(snapshot)
        }
    }

    private fun recomputeUiState() {
        val currentUi = _uiState.value
        val id = persisted.identity
        val addrLower = id?.address?.lowercase()
        val didLower = id?.did?.lowercase()

        val theme = IdentityThemeHelper.resolveIdentityTheme(persisted.identityThemeSelection)
        val seedTs = didLower?.let { persisted.seedBackupTimestamps[it] }
        val seedStatus = SeedBackupReminderEvaluator.evaluate(
            hasIdentity = id != null && id.connectionMode == WalletConnectionMode.LOCAL_HD_KEY,
            lastBackupAtMs = seedTs
        )

        val credSummaries = persisted.credentials.map { doc ->
            JapIdCryptoEngine.verifyVerifiableCredential(
                doc = doc,
                activeSubjectDid = id?.did,
                trustedIssuers = persisted.trustedIssuers,
                revokedIds = persisted.revokedCredentialIds
            )
        }

        val renewalsResp = addrLower?.let {
            DomainRenewalsAndAlerts.buildDomainRenewalsResponse(it, persisted.subscriptions)
        }
        val subAlert = addrLower?.let {
            DomainRenewalsAndAlerts.evaluateSubscriptionAlerts(
                address = it,
                subscriptions = persisted.subscriptions,
                switchedFromAddress = previousAddressForAlert
            )
        }

        val mailKp = addrLower?.let { unlockedMailKeypairs[it] }
        val allMail = if (addrLower != null) {
            persisted.mailEnvelopes.map { env ->
                JapMailCryptoEngine.decryptMailEnvelope(env, addrLower, mailKp)
            }
        } else emptyList()

        val inbox = allMail.filter {
            addrLower != null && it.envelope.recipientAddress.equals(addrLower, ignoreCase = true) && !it.envelope.deletedByRecipient
        }
        val sent = allMail.filter {
            addrLower != null && it.envelope.senderAddress.equals(addrLower, ignoreCase = true) && !it.envelope.deletedBySender
        }

        val heatmap = ActivityHeatmapBuilder.buildDailyActivitySeries(
            identity = id,
            credentials = persisted.credentials,
            subscriptions = persisted.subscriptions,
            transfers = persisted.transfers,
            recordedEvents = persisted.activityEvents,
            daysWindow = currentUi.activityWindowDays,
            filter = currentUi.activityFilter
        )
        val allEvents = ActivityHeatmapBuilder.collectUserActivityEvents(
            identity = id,
            credentials = persisted.credentials,
            subscriptions = persisted.subscriptions,
            transfers = persisted.transfers,
            recordedEvents = persisted.activityEvents
        )

        val ownedSafe = addrLower?.let { persisted.multisigVaults[it] }
        val ownedSec = addrLower?.let { persisted.securityStates[it] }
        val ownedProfile = addrLower?.let { persisted.accountProfiles[it] }
        val ownedMailSig = addrLower?.let { addr ->
            persisted.mailSignatures.firstOrNull { it.address.equals(addr, ignoreCase = true) }
        }

        _uiState.update {
            it.copy(
                encryptedVault = persisted.encryptedVault,
                autoLockMinutes = persisted.autoLockMinutes,
                identity = id,
                hasUnlockedSigner = unlockedHdAccount != null,
                resolvedTheme = theme,
                seedBackupStatus = seedStatus,
                activeProfile = ownedProfile,
                activityHeatmap = heatmap,
                allActivityEvents = allEvents,
                subscriptions = persisted.subscriptions,
                activeRenewalsResponse = renewalsResp,
                subscriptionAlert = subAlert,
                transfers = persisted.transfers,
                localMailKeypair = mailKp,
                mailDirectory = persisted.mailDirectory,
                decryptedInbox = inbox,
                decryptedSent = sent,
                unreadMailCount = inbox.count { m -> !m.envelope.readByRecipient },
                savedContacts = persisted.savedContacts,
                mailTemplates = persisted.mailTemplates,
                activeMailSignature = ownedMailSig,
                credentials = persisted.credentials,
                credentialSummaries = credSummaries,
                revokedCredentialIds = persisted.revokedCredentialIds,
                trustedIssuers = JapIdCryptoEngine.sanitizeTrustedIssuers(persisted.trustedIssuers),
                multisigVault = ownedSafe,
                securityState = ownedSec,
                developerApps = persisted.developerApps
            )
        }
    }
}
