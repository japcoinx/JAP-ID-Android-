package com.example.domain

object JapIdPolygon {
    const val CHAIN_ID: Int = 137
    const val AMOY_CHAIN_ID: Int = 80002
    const val CHAIN_HEX: String = "0x89"
    const val CAIP2: String = "eip155:137"
    const val NETWORK_NAME: String = "Polygon"
    const val EXPLORER_BASE_URL: String = "https://polygonscan.com/"
    const val AMOY_EXPLORER_BASE_URL: String = "https://amoy.polygonscan.com/"
    const val ETHERSCAN_V2_BASE_URL: String = "https://api.etherscan.io/v2/api"
    const val OFFICIAL_AMOY_TEST_WALLET: String = "0xaD219C62746EFfde793D5571520C5badee5B6eC2"
    const val DEFAULT_TREASURY_ADDRESS: String = "0xaD219C62746EFfde793D5571520C5badee5B6eC2"
    const val POLYGON_USDC_ADDRESS: String = "0x3c499c542cef5e3811e1192ce70d8cc03d5c3359"
    const val DEFAULT_IDENTITY_REGISTRY_ADDRESS: String = "0xb9E5278990d3e15f54076615740628D9E2389c54"
    const val DEFAULT_RECOVERY_MANAGER_ADDRESS: String = "0x3238f1eFEbb0CEfC046107fE857bfA84f46b84CD"
    const val DEFAULT_GUARDIAN_REGISTRY_ADDRESS: String = "0x8c503fa86D2333DbBE8a3eF9Eb8EAC3A56d4D429"
    const val DEFAULT_SMART_WALLET_ADDRESS: String = "0x32A02959a80BA2Cf4fcb0b2036041587E2eeb4b9"
}

enum class WalletConnectionMode {
    LOCAL_HD_KEY,
    WATCH_ONLY,
    EXTERNAL_EIP1193
}

data class OwnershipChallenge(
    val challengeId: String,
    val domain: String,
    val chainId: Int,
    val did: String,
    val address: String,
    val nonce: String,
    val issuedAtEpochSeconds: Long,
    val expiresAtEpochSeconds: Long,
    val message: String
)

data class OwnershipProof(
    val challengeId: String,
    val nonce: String,
    val message: String,
    val signature: String,
    val recoveredAddress: String,
    val verifiedAtEpochSeconds: Long,
    val expiresAtEpochSeconds: Long,
    val isVerified: Boolean
)

data class JapIdIdentity(
    val chainId: Int = JapIdPolygon.CHAIN_ID,
    val address: String,
    val checksumAddress: String,
    val did: String,
    val japHandle: String? = null,
    val walletName: String? = null,
    val connectionMode: WalletConnectionMode,
    val proof: OwnershipProof? = null,
    val connectedAtEpochSeconds: Long = System.currentTimeMillis() / 1000L
) {
    companion object {
        private val EVM_ADDRESS_REGEX = Regex("^0x[0-9a-fA-F]{40}$")

        fun fromPolygonAddress(
            validatedAddress: String,
            checksumAddress: String,
            connectionMode: WalletConnectionMode,
            proof: OwnershipProof? = null,
            japHandle: String? = null,
            walletName: String? = null,
            connectedAtEpochSeconds: Long = System.currentTimeMillis() / 1000L
        ): JapIdIdentity {
            require(EVM_ADDRESS_REGEX.matches(validatedAddress.trim())) {
                "A valid 20-byte EVM address is required"
            }
            val canonicalAddress = validatedAddress.trim().lowercase()
            return JapIdIdentity(
                chainId = JapIdPolygon.CHAIN_ID,
                address = canonicalAddress,
                checksumAddress = checksumAddress,
                did = "did:pkh:${JapIdPolygon.CAIP2}:$canonicalAddress",
                japHandle = japHandle,
                walletName = walletName,
                connectionMode = connectionMode,
                proof = proof,
                connectedAtEpochSeconds = connectedAtEpochSeconds
            )
        }
    }
}

private val JAP_HANDLE_REGEX = Regex("^[a-z0-9](?:[a-z0-9-]{0,30}[a-z0-9])?$")

fun normalizeJapHandle(raw: String): String =
    raw.trim().lowercase().replace(Regex("\\.jap$", RegexOption.IGNORE_CASE), "")

fun isValidJapHandle(raw: String): Boolean {
    val stem = normalizeJapHandle(raw)
    return JAP_HANDLE_REGEX.matches(stem)
}

fun formatJapHandle(raw: String): String {
    val stem = normalizeJapHandle(raw)
    return if (stem.isNotEmpty()) "$stem.jap" else ""
}

enum class BillingCycle {
    MONTHLY,
    ANNUAL
}

enum class SubscriptionPaymentMethod {
    POL_WALLET,
    USDC_SIGNED,
    ECOSYSTEM_PASS
}

enum class SubscriptionStatus {
    ACTIVE,
    CANCELLED,
    EXPIRED
}

data class JapDomainQuote(
    val handle: String,
    val stem: String,
    val length: Int,
    val tierName: String,
    val memorabilityScore: Int,
    val memorabilityFactors: List<String>,
    val annualUsd: Double,
    val monthlyUsd: Double,
    val annualPol: Double,
    val monthlyPol: Double,
    val polReferenceUsd: Double
)

data class JapDomainSubscription(
    val id: String,
    val handle: String,
    val stem: String,
    val ownerAddress: String,
    val ownerDid: String,
    val tierName: String,
    val billingCycle: BillingCycle,
    val paymentMethod: SubscriptionPaymentMethod,
    val priceUsd: Double,
    val pricePol: Double,
    val status: SubscriptionStatus,
    val autoRenew: Boolean,
    val claimedAtEpochSeconds: Long,
    val renewsAtEpochSeconds: Long,
    val txHash: String?,
    val receiptSignature: String,
    val paymentVerificationStatus: String = "verified", // "verified" | "legacy_unverified"
    val memorabilityFactors: List<String>,
    val freeMailEmail: String,
    val freeMailIncluded: Boolean = true,
    val freeMailKeyFingerprint: String? = null
)

data class CryptoTransferRecord(
    val id: String,
    val direction: String, // "sent" | "received"
    val fromAddress: String,
    val fromHandle: String?,
    val toAddress: String,
    val toHandle: String?,
    val asset: String, // "POL" | "USDC" | "USDT" | "JAP"
    val amount: String,
    val memo: String?,
    val settlementMode: String, // "signed_japid_transfer" | "eip1193_onchain"
    val txHash: String?,
    val signature: String,
    val createdAtEpochSeconds: Long
)

data class CredentialVerificationCheck(
    val check: String, // "signature" | "issuer_trust" | "subject_binding" | "expiry" | "revocation"
    val label: String,
    val passed: Boolean,
    val reason: String
)

data class JapIdCredentialSummary(
    val id: String,
    val credentialType: String,
    val issuerName: String,
    val issuerDid: String,
    val issuerAddress: String,
    val subjectDid: String,
    val issuedAtEpochSeconds: Long,
    val expiresAtEpochSeconds: Long?,
    val isVerified: Boolean,
    val verificationDetails: List<CredentialVerificationCheck>
)

data class CredentialIssuer(
    val id: String,
    val name: String,
    val address: String
)

data class CredentialSubject(
    val id: String,
    val claims: Map<String, String>
)

data class CredentialProof(
    val type: String = "Eip191PersonalSign2024",
    val created: String,
    val verificationMethod: String,
    val proofPurpose: String = "assertionMethod",
    val jwsOrSignature: String
)

data class VerifiableCredentialDocument(
    val context: List<String> = listOf("https://www.w3.org/2018/credentials/v1"),
    val id: String,
    val type: List<String>,
    val issuer: CredentialIssuer,
    val issuanceDate: String,
    val expirationDate: String?,
    val issuedAtEpochSeconds: Long,
    val expiresAtEpochSeconds: Long?,
    val credentialSubject: CredentialSubject,
    val proof: CredentialProof
)

data class TrustedIssuer(
    val id: String,
    val name: String,
    val did: String,
    val address: String,
    val role: String,
    val trusted: Boolean = true
)

data class VerifierRequestPreset(
    val id: String,
    val verifierName: String,
    val verifierDomain: String,
    val purpose: String,
    val requestedClaims: List<String>
)

data class DisclosedClaimEntry(
    val value: String,
    val credentialId: String,
    val issuerName: String
)

data class PresentationProof(
    val type: String = "Eip191PresentationProof2024",
    val verificationMethod: String,
    val signature: String
)

data class VerifiablePresentation(
    val context: List<String> = listOf("https://www.w3.org/2018/credentials/v1"),
    val type: List<String> = listOf("VerifiablePresentation", "JapVerifySelectiveDisclosure"),
    val holder: String,
    val verifierDomain: String,
    val challengeNonce: String,
    val createdAtEpochSeconds: Long,
    val disclosedClaims: Map<String, DisclosedClaimEntry>,
    val sourceCredentialIds: List<String>,
    val proof: PresentationProof
)

data class PresentationAuditCheck(
    val label: String,
    val passed: Boolean,
    val detail: String
)

data class PresentationAuditResult(
    val isValid: Boolean,
    val holderDid: String,
    val recoveredAddress: String,
    val checks: List<PresentationAuditCheck>
)

data class EcosystemSiteSpec(
    val id: String,
    val name: String,
    val domain: String,
    val category: String,
    val scopes: List<String>,
    val actionTitle: String,
    val description: String
)

val ECOSYSTEM_SITES = listOf(
    EcosystemSiteSpec(
        id = "japcoinx",
        name = "Japcoinx Exchange",
        domain = "Japcoinx.com",
        category = "Spot & Perpetuals Exchange",
        scopes = listOf("did:read", "challenge:verify", "vc:verify", "jap:resolve"),
        actionTitle = "Authorize KYC-Lite & Trading Session",
        description = "Instant Polygon DID login & selective compliance verification without sharing passport scans."
    ),
    EcosystemSiteSpec(
        id = "japcoinpay",
        name = "JapcoinPay Checkout",
        domain = "JapcoinPay.com",
        category = "Merchant & Crypto Settlement",
        scopes = listOf("did:read", "challenge:verify", "jap:resolve"),
        actionTitle = "Approve .jap Merchant Pay",
        description = "Resolve .jap pay handles and verify wallet ownership in one signed challenge."
    ),
    EcosystemSiteSpec(
        id = "japlink",
        name = "Japlink Identity Router",
        domain = "Japlink.com",
        category = "Universal Profile & Linktree",
        scopes = listOf("did:read", "jap:resolve"),
        actionTitle = "Publish Public .jap Profile Card",
        description = "Link verified social badges, Polygon DID, and `@jap` encrypted mail contact."
    ),
    EcosystemSiteSpec(
        id = "japx",
        name = "japX Web3 Suite",
        domain = "japX.app",
        category = "DAO Governance & Token Gate",
        scopes = listOf("did:read", "challenge:verify", "vc:verify", "jap:resolve"),
        actionTitle = "Unlock DAO Vote & Builder Pass",
        description = "Authenticate governance votes and gated rooms using selective disclosure proofs."
    )
)

val VERIFIER_PRESETS = listOf(
    VerifierRequestPreset(
        id = "polygon_defi",
        verifierName = "Polygon DeFi Compliance Gate",
        verifierDomain = "defi.japcoinx.com",
        purpose = "Prove jurisdiction & KYC tier without exposing raw identity documents.",
        requestedClaims = listOf("kyc_tier", "jurisdiction", "age_over_18", "sanctions_cleared")
    ),
    VerifierRequestPreset(
        id = "builders_dao",
        verifierName = "Unstoppable Builders DAO",
        verifierDomain = "dao.japx.app",
        purpose = "Verify Polygon holder membership & builder reputation score.",
        requestedClaims = listOf("dao_role", "reputation_tier", "polygon_native_member")
    ),
    VerifierRequestPreset(
        id = "summit_checkin",
        verifierName = "Builders Summit Check-In",
        verifierDomain = "checkin.japlink.com",
        purpose = "Selective check-in pass with ticket tier & handle binding.",
        requestedClaims = listOf("ticket_tier", "event_access", "jap_handle")
    )
)
