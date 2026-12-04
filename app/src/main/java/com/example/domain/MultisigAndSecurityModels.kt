package com.example.domain

import java.util.Locale

enum class MultisigOwnerRole(val label: String) {
    PROPOSER("Proposer"),
    CO_SIGNER("Co-Signer"),
    GUARDIAN_SIGNER("Guardian Signer")
}

data class MultisigOwner(
    val address: String,
    val label: String,
    val role: MultisigOwnerRole,
    val addedAtEpochSeconds: Long
)

enum class MultisigTransactionKind(val label: String) {
    ERC20_OR_POL_TRANSFER("Token / POL Transfer"),
    DOMAIN_TRANSFER(".jap Domain Transfer"),
    VAULT_POLICY_CHANGE("Vault Policy Change"),
    CONTRACT_INTERACTION("Contract Interaction")
}

enum class MultisigProposalStatus {
    AWAITING_CONFIRMATIONS,
    READY_TO_EXECUTE,
    EXECUTED,
    REJECTED
}

enum class SmartTransactionAlertSeverity(val rank: Int, val label: String) {
    LOW(0, "Low"),
    MEDIUM(1, "Medium"),
    HIGH(2, "High"),
    CRITICAL(3, "Critical")
}

enum class SmartTransactionAlertRule {
    DELEGATECALL_DETECTED,
    UNLIMITED_TOKEN_APPROVAL,
    SENSITIVE_POLICY_CHANGE,
    LARGE_VALUE_TRANSFER,
    NEW_RECIPIENT_ADDRESS,
    CONTRACT_CALLDATA_INTERACTION,
    RAPID_TX_BURST
}

data class SmartTransactionAlertItem(
    val id: String,
    val ruleCode: SmartTransactionAlertRule,
    val severity: SmartTransactionAlertSeverity,
    val title: String,
    val description: String,
    val recommendation: String
)

data class SmartTransactionAlertSettings(
    val enabled: Boolean = true,
    val largeTransferUsdThreshold: Double = 250.0,
    val largeTransferPolThreshold: Double = 500.0,
    val alertOnNewRecipient: Boolean = true,
    val alertOnOwnerOrThresholdChange: Boolean = true,
    val alertOnUnlimitedApprovalOrCalldata: Boolean = true,
    val alertOnRapidBurst: Boolean = true
)

data class MultisigConfirmation(
    val ownerAddress: String,
    val ownerLabel: String,
    val signature: String,
    val signedAtEpochSeconds: Long
)

data class MultisigTransactionProposal(
    val id: String,
    val safeAddress: String,
    val nonce: Int,
    val safeTxHash: String,
    val kind: MultisigTransactionKind,
    val title: String,
    val toAddress: String,
    val assetSymbol: String,
    val amountDisplay: String,
    val estimatedUsdValue: Double,
    val dataHex: String,
    val operation: Int = 0, // 0=Call, 1=DelegateCall
    val thresholdRequired: Int,
    val proposerAddress: String,
    val status: MultisigProposalStatus,
    val confirmations: List<MultisigConfirmation>,
    val rejections: List<String>,
    val smartAlerts: List<SmartTransactionAlertItem>,
    val highestRiskSeverity: SmartTransactionAlertSeverity,
    val createdAtEpochSeconds: Long,
    val executedAtEpochSeconds: Long? = null,
    val executionTxHash: String? = null
)

data class LiveSmartTransactionAlertRecord(
    val id: String,
    val source: String, // "multisig" | "crypto_transfer" | "domain_transfer"
    val severity: SmartTransactionAlertSeverity,
    val ruleCode: SmartTransactionAlertRule,
    val title: String,
    val message: String,
    val toAddress: String,
    val txHash: String?,
    val createdAtEpochSeconds: Long,
    val acknowledged: Boolean
)

data class MultisigVaultConfig(
    val accountAddress: String,
    val safeAddress: String,
    val chainId: Int = JapIdPolygon.CHAIN_ID,
    val vaultName: String = "JAP ID Multi-Sig Safe",
    val owners: List<MultisigOwner>,
    val threshold: Int,
    val nextNonce: Int,
    val alertSettings: SmartTransactionAlertSettings = SmartTransactionAlertSettings(),
    val proposals: List<MultisigTransactionProposal> = emptyList(),
    val liveAlertsFeed: List<LiveSmartTransactionAlertRecord> = emptyList(),
    val updatedAtEpochSeconds: Long = System.currentTimeMillis() / 1000L
)

object SmartTransactionAlertEvaluator {
    private const val MAX_UINT256_SUFFIX =
        "ffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff"
    private val EVM_ADDR = Regex("^0x[0-9a-fA-F]{40}$")

    fun maxAlertSeverity(alerts: List<SmartTransactionAlertItem>): SmartTransactionAlertSeverity =
        alerts.maxByOrNull { it.severity.rank }?.severity ?: SmartTransactionAlertSeverity.LOW

    fun evaluate(
        kind: MultisigTransactionKind,
        toAddress: String,
        assetSymbol: String,
        amountNumeric: Double = 0.0,
        estimatedUsdValue: Double,
        dataHex: String = "0x",
        operation: Int = 0,
        knownAddresses: List<String> = emptyList(),
        recentTxTimestamps: List<Long> = emptyList(),
        nowEpochSeconds: Long = System.currentTimeMillis() / 1000L,
        settings: SmartTransactionAlertSettings = SmartTransactionAlertSettings()
    ): Pair<List<SmartTransactionAlertItem>, SmartTransactionAlertSeverity> {
        if (!settings.enabled) return emptyList<SmartTransactionAlertItem>() to SmartTransactionAlertSeverity.LOW

        val alerts = mutableListOf<SmartTransactionAlertItem>()
        val cleanData = dataHex.trim().lowercase()
        val toLower = toAddress.trim().lowercase()

        if (settings.alertOnUnlimitedApprovalOrCalldata && operation == 1) {
            alerts.add(
                SmartTransactionAlertItem(
                    id = "alert_delegate_$nowEpochSeconds",
                    ruleCode = SmartTransactionAlertRule.DELEGATECALL_DETECTED,
                    severity = SmartTransactionAlertSeverity.CRITICAL,
                    title = "DelegateCall Execution Detected",
                    description = "Operation type 1 (DelegateCall) executes external contract logic directly inside Safe storage.",
                    recommendation = "Only co-sign DelegateCall transactions targeting audited Polygon Safe library modules."
                )
            )
        }

        if (settings.alertOnUnlimitedApprovalOrCalldata &&
            cleanData.startsWith("0x095ea7b3") &&
            cleanData.contains(MAX_UINT256_SUFFIX)
        ) {
            alerts.add(
                SmartTransactionAlertItem(
                    id = "alert_unlimited_approve_$nowEpochSeconds",
                    ruleCode = SmartTransactionAlertRule.UNLIMITED_TOKEN_APPROVAL,
                    severity = SmartTransactionAlertSeverity.CRITICAL,
                    title = "Unlimited ERC-20 Token Allowance Requested",
                    description = "Calldata encodes an infinite max-uint256 approval (0x095ea7b3...ffff).",
                    recommendation = "Limit the approval amount strictly to the exact settlement value."
                )
            )
        }

        if (settings.alertOnOwnerOrThresholdChange && kind == MultisigTransactionKind.VAULT_POLICY_CHANGE) {
            alerts.add(
                SmartTransactionAlertItem(
                    id = "alert_policy_$nowEpochSeconds",
                    ruleCode = SmartTransactionAlertRule.SENSITIVE_POLICY_CHANGE,
                    severity = SmartTransactionAlertSeverity.HIGH,
                    title = "Vault Ownership or Threshold Modification",
                    description = "This transaction alters multi-sig owner addresses or changes the M-of-N approval quorum.",
                    recommendation = "Verify every added or removed owner address out-of-band before signing."
                )
            )
        }

        val exceedsUsd = estimatedUsdValue >= settings.largeTransferUsdThreshold
        val exceedsPol = assetSymbol.equals("POL", ignoreCase = true) &&
            amountNumeric >= settings.largeTransferPolThreshold
        if (exceedsUsd || exceedsPol) {
            alerts.add(
                SmartTransactionAlertItem(
                    id = "alert_large_val_$nowEpochSeconds",
                    ruleCode = SmartTransactionAlertRule.LARGE_VALUE_TRANSFER,
                    severity = SmartTransactionAlertSeverity.HIGH,
                    title = "High-Value Outbound Transaction",
                    description = String.format(
                        Locale.US,
                        "Estimated transfer (~$%.2f / %.2f %s) exceeds your $%.0f smart alert threshold.",
                        estimatedUsdValue,
                        amountNumeric,
                        assetSymbol,
                        settings.largeTransferUsdThreshold
                    ),
                    recommendation = "Double-check the destination checksum address and confirm quorum with co-signers."
                )
            )
        }

        if (settings.alertOnNewRecipient &&
            kind != MultisigTransactionKind.VAULT_POLICY_CHANGE &&
            EVM_ADDR.matches(toLower)
        ) {
            val knownSet = knownAddresses.map { it.trim().lowercase() }.toSet()
            if (toLower !in knownSet) {
                alerts.add(
                    SmartTransactionAlertItem(
                        id = "alert_new_recip_$nowEpochSeconds",
                        ruleCode = SmartTransactionAlertRule.NEW_RECIPIENT_ADDRESS,
                        severity = SmartTransactionAlertSeverity.MEDIUM,
                        title = "First-Time Recipient Address",
                        description = "Target $toAddress is not in your known owners or prior recipient history.",
                        recommendation = "Verify the first and last 6 hex characters or send a small test transfer first."
                    )
                )
            }
        }

        if (settings.alertOnUnlimitedApprovalOrCalldata &&
            kind == MultisigTransactionKind.CONTRACT_INTERACTION &&
            cleanData.length > 2 &&
            !cleanData.startsWith("0x095ea7b3")
        ) {
            alerts.add(
                SmartTransactionAlertItem(
                    id = "alert_calldata_$nowEpochSeconds",
                    ruleCode = SmartTransactionAlertRule.CONTRACT_CALLDATA_INTERACTION,
                    severity = SmartTransactionAlertSeverity.MEDIUM,
                    title = "Custom Smart Contract Calldata",
                    description = "Transaction carries ${(cleanData.length - 2) / 2} bytes of executable calldata (${cleanData.take(10)}).",
                    recommendation = "Inspect the target contract selector and decoded function arguments."
                )
            )
        }

        if (settings.alertOnRapidBurst) {
            val cutoff = nowEpochSeconds - 15 * 60
            val recentCount = recentTxTimestamps.count { it >= cutoff }
            if (recentCount >= 2) {
                alerts.add(
                    SmartTransactionAlertItem(
                        id = "alert_burst_$nowEpochSeconds",
                        ruleCode = SmartTransactionAlertRule.RAPID_TX_BURST,
                        severity = SmartTransactionAlertSeverity.MEDIUM,
                        title = "Unusual Transaction Velocity",
                        description = "${recentCount + 1} outbound actions initiated within the last 15 minutes.",
                        recommendation = "Confirm no automated script or compromised session is queuing duplicate transactions."
                    )
                )
            }
        }

        return alerts to maxAlertSeverity(alerts)
    }
}

// Security Blueprint & 3-Asset Isolation
data class AssetSeparationSpec(
    val id: String,
    val title: String,
    val controls: String,
    val securityRule: String
)

val SECURITY_ASSET_SEPARATION = listOf(
    AssetSeparationSpec(
        id = "jap_id_identity",
        title = "JAP ID Identity",
        controls = "Login, biometrics, identity credentials, and device registration.",
        securityRule = "Use device-specific keys. Replacing a phone creates a new credential; it does not copy the old private key."
    ),
    AssetSeparationSpec(
        id = "jap_wallet",
        title = "JAP Wallet",
        controls = "Blockchain accounts, transaction signing, and wallet permissions.",
        securityRule = "Keep wallet signing authority separate from login authentication. Identity recovery must not automatically enable spending."
    ),
    AssetSeparationSpec(
        id = "jap_vault",
        title = "JAP Vault",
        controls = "Encrypted files, JAP Mail, documents, and private data.",
        securityRule = "Use client-side envelope encryption (DEK + KEK) and a separate recoverable vault key. Servers never hold plaintext vault keys."
    )
)

enum class SecurityDeviceKind(val label: String) {
    PLATFORM_PASSKEY("Platform Biometric Key"),
    HARDWARE_SECURITY_KEY("Hardware Security Key"),
    RECOVERY_PASSKEY("Recovery Device")
}

data class RegisteredSecurityDevice(
    val id: String,
    val label: String,
    val kind: SecurityDeviceKind,
    val status: String = "active", // "active" | "revoked"
    val addedAtEpochSeconds: Long,
    val revokedAtEpochSeconds: Long? = null,
    val lastUsedAtEpochSeconds: Long? = null
)

data class GuardianMember(
    val id: String,
    val label: String,
    val guardianAddressOrDid: String,
    val notifyChannel: String,
    val status: String = "active",
    val addedAtEpochSeconds: Long
)

data class GuardianApprovalRecord(
    val guardianId: String,
    val guardianLabel: String,
    val approvedAtEpochSeconds: Long,
    val attestationNote: String
)

enum class RecoveryRequestStatus(val label: String) {
    PENDING_FACTORS("Pending Factors"),
    COOLING_OFF("48h Cooling-Off"),
    READY_TO_EXECUTE("Ready to Execute"),
    EXECUTED("Executed"),
    CANCELLED("Cancelled")
}

data class RecoveryRequestRecord(
    val id: String,
    val address: String,
    val newDeviceLabel: String,
    val replacementSignerAddress: String?,
    val status: RecoveryRequestStatus,
    val provenFactor: String?, // "passkey" | "hardware_security_key" | "backup_code"
    val thresholdRequired: Int,
    val coolingOffSeconds: Long,
    val initiatedAtEpochSeconds: Long,
    val coolingOffEndsAtEpochSeconds: Long?,
    val closedAtEpochSeconds: Long?,
    val approvals: List<GuardianApprovalRecord> = emptyList(),
    val cancelledByDeviceLabel: String? = null
)

data class BackupCodeSummary(
    val totalIssued: Int = 0,
    val remainingUnused: Int = 0,
    val lastIssuedAtEpochSeconds: Long? = null
)

data class SecurityEventLogEntry(
    val id: String,
    val category: String,
    val severity: String, // "info" | "warning" | "critical"
    val message: String,
    val createdAtEpochSeconds: Long
)

data class AccountSecurityState(
    val address: String,
    val guardianThreshold: Int = 3,
    val coolingOffSeconds: Long = 48L * 3600L,
    val devices: List<RegisteredSecurityDevice> = emptyList(),
    val guardians: List<GuardianMember> = emptyList(),
    val backupCodes: BackupCodeSummary = BackupCodeSummary(),
    val generatedPlainBackupCodes: List<String> = emptyList(),
    val activeRecovery: RecoveryRequestRecord? = null,
    val recentEvents: List<SecurityEventLogEntry> = emptyList()
)

data class PolygonContractSpec(
    val name: String,
    val filePath: String,
    val responsibility: String,
    val networkStage: String
)

val POLYGON_AMOY_CONTRACTS_BLUEPRINT = listOf(
    PolygonContractSpec(
        name = "JAPIdentityRegistry.sol",
        filePath = "contracts/JAPIdentityRegistry.sol",
        responsibility = "Minimal identity-to-wallet association and status; avoids storing personal or secret data on-chain.",
        networkStage = "Polygon Amoy Testnet (Chain 80002) -> Audit -> Mainnet"
    ),
    PolygonContractSpec(
        name = "JAPGuardianRegistry.sol",
        filePath = "contracts/JAPGuardianRegistry.sol",
        responsibility = "Guardian registration, replacement, and 3-of-5 threshold configuration.",
        networkStage = "Polygon Amoy Testnet (Chain 80002) -> Audit -> Mainnet"
    ),
    PolygonContractSpec(
        name = "JAPRecoveryManager.sol",
        filePath = "contracts/JAPRecoveryManager.sol",
        responsibility = "Recovery requests, guardian approvals, 48h cooling-off time locks, cancellation, and execution.",
        networkStage = "Polygon Amoy Testnet (Chain 80002) -> Audit -> Mainnet"
    ),
    PolygonContractSpec(
        name = "JAPSmartWallet.sol",
        filePath = "contracts/JAPSmartWallet.sol",
        responsibility = "Secure signer rotation and transaction authorization without exposing arbitrary spending permissions.",
        networkStage = "Polygon Amoy Testnet (Chain 80002) -> Audit -> Mainnet"
    )
)

fun formatCoolingOffRemaining(
    endsAtEpochSeconds: Long?,
    nowEpochSeconds: Long = System.currentTimeMillis() / 1000L
): String {
    if (endsAtEpochSeconds == null) return "Pending cooling-off start"
    val remaining = (endsAtEpochSeconds - nowEpochSeconds).coerceAtLeast(0L)
    if (remaining == 0L) return "Cooling-off complete · Ready to execute"
    val hours = remaining / 3600L
    val mins = (remaining % 3600L) / 60L
    return "${hours}h ${mins}m remaining"
}

// Developer Portal Models
enum class AppPlatform(val wireName: String, val label: String) {
    WEBSITE("website", "Website"),
    WEB_APP("web_app", "Web App"),
    ANDROID_APP("android_app", "Android App"),
    IOS_APP("ios_app", "iOS App"),
    BACKEND_SERVICE("backend_service", "Backend Service")
}

data class DeveloperApp(
    val id: String,
    val clientId: String,
    val name: String,
    val platform: AppPlatform,
    val primaryDomain: String,
    val allowedOrigins: List<String>,
    val scopes: List<String>,
    val keyPrefix: String,
    val status: String, // "active" | "revoked"
    val isEcosystemCore: Boolean,
    val ownerAddress: String?,
    val createdAtEpochSeconds: Long,
    val lastUsedAtEpochSeconds: Long?,
    val requestCount: Int
)
